package com.example.dsfinal.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.example.dsfinal.util.Parallel;

/**
 * 各家 LLM 共用的「太忙時自動處理」流程（template method：子類別只要寫「怎麼送一次請求」）。
 *
 *   - 503（太多人用）、5xx、429（太頻繁）：等 retryDelayMs 毫秒，同一個模型再試一次
 *   - 還是不行、或模型不存在（404）：改用下一個備用模型
 *   - 逾時（模型想太久）：不再等同一個模型，直接改用下一個備用模型
 *   - 401、403（key 不對）、400（請求有問題）：不重試，直接告訴使用者原因
 * 回答會標明實際用的是哪個模型（LlmAnswer.label）。
 */
public abstract class RetryingLlmClient implements LlmClient {

    protected final String model;
    protected final List<String> models;   // 主要模型 + 備用模型
    protected final int timeoutSeconds;
    protected final long retryDelayMs;

    protected RetryingLlmClient(String model, String fallbackModels, int timeoutSeconds, long retryDelayMs) {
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

    /** 備用模型（逗號分隔），建立使用者 key 版本的 client 時沿用 */
    protected String fallbackModels() {
        return String.join(",", models.subList(1, models.size()));
    }

    /** 用指定的模型送一次請求，回傳回答文字；失敗就丟例外（Spring 的 HTTP 錯誤訊息開頭是狀態碼） */
    protected abstract String request(String modelName, String prompt);

    /** 錯誤訊息要用的名稱和設定名稱 */
    protected abstract LlmErrors errors();

    /** 顯示用：名稱 + 模型，例如 "Gemini (gemini-3.5-flash)" */
    protected abstract String label(String modelName);

    @Override
    public String name() {
        return label(model);
    }

    @Override
    public LlmAnswer ask(String prompt) {
        LlmErrors.Failure last = null;
        for (String m : models) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    return new LlmAnswer(request(m, prompt), label(m));
                } catch (RuntimeException e) {
                    last = errors().classify(e);
                    if (!last.tryOtherModel()) {
                        throw new IllegalStateException(last.message());   // key 不對等：重試也沒用
                    }
                    if (!last.retrySameModel()) {
                        break;                                               // 例如模型不存在：直接換下一個
                    }
                    if (attempt == 1) {
                        sleep(retryDelayMs);
                    }
                }
            }
        }
        String tried = models.size() > 1 ? "（已自動重試，並試過備用模型：" + String.join("、", models) + "）" : "（已自動重試）";
        throw new IllegalStateException(last.message() + tried);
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
