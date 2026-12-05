package com.example.dsfinal.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.example.dsfinal.util.KeyPool;
import com.example.dsfinal.util.Parallel;

/**
 * 各家 LLM 共用的「太忙時自動處理」流程（template method：子類別只要寫「怎麼送一次請求」）。
 *
 *   - 503（太多人用）、5xx、429（太頻繁）：等 retryDelayMs 毫秒，同一個模型再試一次
 *   - 還是不行、或模型不存在（404）：改用下一個備用模型
 *   - 逾時（模型想太久）：不再等同一個模型，直接改用下一個備用模型
 *   - 401、403（key 不對）、400（請求有問題）：不重試，直接告訴使用者原因
 * 回答會標明實際用的是哪個模型（LlmAnswer.label）。
 *
 * 好幾把 key（組員的額度合起來用，KeyPool）：
 *   - 輪流用，用量平均分給每一把
 *   - 某一把 429（額度用完）：這把的這個模型先暫停，馬上換下一把 key 試同一個模型
 *     （Gemini 的額度是每個專案、每個模型分開算，所以只暫停這個模型）
 *   - 某一把 401／403（無效）：這把整個暫停，換下一把
 *   - 所有 key 的這個模型都用完了，才換備用模型
 */
public abstract class RetryingLlmClient implements LlmClient {

    protected final String model;
    protected final List<String> models;   // 主要模型 + 備用模型
    protected final int timeoutSeconds;
    protected final KeyPool keys;
    private final long retryDelayMs;

    /** 429 時這把 key 的這個模型暫停多久：每分鐘上限等一分鐘；每日上限（訊息有 PerDay）等一小時再看 */
    static final long PER_MINUTE_COOLDOWN_MS = 60_000;
    static final long PER_DAY_COOLDOWN_MS = 60 * 60_000;
    /** key 無效時暫停多久 */
    static final long BAD_KEY_COOLDOWN_MS = 60 * 60_000;

    protected RetryingLlmClient(String apiKeys, String model, String fallbackModels, int timeoutSeconds, long retryDelayMs) {
        this.keys = new KeyPool(apiKeys);
        this.model = model.trim();
        this.timeoutSeconds = timeoutSeconds;
        this.retryDelayMs = retryDelayMs;
        this.models = new ArrayList<>();
        models.add(this.model);
        for (String fallback : (fallbackModels == null ? "" : fallbackModels).split(",")) {
            String m = fallback.trim();
            if (!m.isEmpty() && !models.contains(m)) {
                models.add(m);
            }
        }
    }

    /** 用指定的 key 和模型送一次請求，回傳回答文字；失敗就丟例外（錯誤訊息開頭是 HTTP 狀態碼） */
    protected abstract String request(String apiKey, String modelName, String prompt);

    /** 錯誤訊息要用的名稱和設定名稱 */
    protected abstract LlmErrors errors();

    /** 顯示用：名稱 + 模型，例如 "Gemini (gemini-3.5-flash)" */
    protected abstract String label(String modelName);

    @Override
    public String name() {
        return label(model);
    }

    @Override
    public boolean isEnabled() {
        return !keys.isEmpty();
    }

    /** 設定了幾把 key */
    public int keyCount() {
        return keys.size();
    }

    @Override
    public LlmAnswer ask(String prompt) {
        LlmErrors.Failure last = null;
        boolean multipleKeys = keys.size() > 1;
        for (String m : models) {
            for (int round = 1; round <= 2; round++) {
                List<String> available = keys.order(m);
                if (available.isEmpty()) {
                    break;                                   // 每把 key 的這個模型都暫停中：換下一個模型
                }
                Attempt attempt = tryKeys(available, m, prompt, multipleKeys);
                if (attempt.answer() != null) {
                    return attempt.answer();
                }
                LlmErrors.Failure failure = attempt.failure();
                last = failure;
                if (failure.reason() == LlmErrors.Reason.BAD_KEY && !multipleKeys) {
                    throw new IllegalStateException(failure.message());   // 只有一把而且無效：重試也沒用
                }
                if (!failure.retrySameModel()) {
                    break;                                   // 模型不存在、逾時：直接換下一個模型
                }
                if (round == 1) {
                    sleep(retryDelayMs);                     // 太忙、太頻繁：等一下，同一個模型再試一輪
                }
            }
        }
        if (last == null) {
            throw new IllegalStateException(errors().name() + " 的 " + keys.size() + " 把 key 都暫停中（額度用完或無效），請晚一點再試");
        }
        if (last.reason() == LlmErrors.Reason.BAD_KEY) {
            throw new IllegalStateException(last.message());
        }
        String keyNote = multipleKeys ? "，輪流試過 " + keys.size() + " 把 key" : "";
        String tried = models.size() > 1
                ? "（已自動重試" + keyNote + "，並試過備用模型：" + String.join("、", models) + "）"
                : "（已自動重試" + keyNote + "）";
        throw new IllegalStateException(last.message() + tried);
    }

    /** 用同一個模型試一輪 key 的結果：成功有 answer，失敗有 failure */
    private record Attempt(LlmAnswer answer, LlmErrors.Failure failure) {
    }

    /** 同一個模型，依序試這些 key；成功就停 */
    private Attempt tryKeys(List<String> available, String m, String prompt, boolean multipleKeys) {
        LlmErrors.Failure failure = null;
        for (String key : available) {
            try {
                return new Attempt(new LlmAnswer(request(key, m, prompt), label(m)), null);
            } catch (RuntimeException e) {
                failure = errors().classify(e);
                switch (failure.reason()) {
                    case QUOTA -> {
                        if (multipleKeys) {                    // 換下一把 key；這把的這個模型先暫停
                            String raw = String.valueOf(e.getMessage());
                            keys.block(key, m, raw.contains("PerDay") ? PER_DAY_COOLDOWN_MS : PER_MINUTE_COOLDOWN_MS);
                        }
                    }
                    case BAD_KEY -> {
                        if (multipleKeys) {
                            keys.block(key, KeyPool.ALL, BAD_KEY_COOLDOWN_MS);
                        }
                    }
                    case BUSY, NOT_FOUND, TIMEOUT -> {
                        return new Attempt(null, failure);     // 和 key 無關：換 key 也沒用
                    }
                    default -> throw new IllegalStateException(failure.message());
                }
            }
        }
        return new Attempt(null, failure);
    }

    /** 最多等 timeoutSeconds 秒；LLM 有時候會想很久 */
    protected <T> T withTimeout(Callable<T> call) {
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return call.call();
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }, Parallel.EXECUTOR).orTimeout(timeoutSeconds, TimeUnit.SECONDS).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof TimeoutException) {
                throw new LlmErrors.TimeoutFailure(errors().name() + " 超過 " + timeoutSeconds + " 秒沒有回答，請稍後再試");
            }
            throw e.getCause() instanceof RuntimeException runtime ? runtime : e;
        }
    }

    private static void sleep(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
