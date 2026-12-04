package com.example.dsfinal.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.dsfinal.util.Parallel;
import com.example.dsfinal.util.Secrets;

/**
 * 呼叫 Google Gemini API（generateContent）。
 *
 * 免費方案：到 https://aistudio.google.com 用 Google 帳號建立 API key，不用綁卡，放進 .env 的 GEMINI_API_KEY。
 * key 放在 header（x-goog-api-key），不放在網址，錯誤訊息裡不會出現 key。
 *
 * 模型太忙時自動處理：
 *   - 503（太多人用）、5xx、429（太頻繁）：等 gemini.retry-delay-ms 毫秒，同一個模型再試一次
 *   - 還是不行、或模型不存在（404）：改用 gemini.fallback-models 的下一個模型
 *   - 401、403（key 不對）、400（請求有問題）：不重試，直接告訴使用者原因
 * 回答會標明實際用的是哪個模型（LlmAnswer.label）。
 */
@Component
public class GeminiClient implements LlmClient {

    private static final String URL = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";
    private static final String DEFAULT_FALLBACKS = "gemini-3.5-flash,gemini-3.1-flash-lite";
    /** 錯誤訊息開頭的 HTTP 狀態碼，例如 "503 Service Unavailable: ..." */
    private static final Pattern STATUS = Pattern.compile("^\\s*(\\d{3})\\b");
    /** Google 錯誤 JSON 裡的說明："message": "This model is currently experiencing high demand..." */
    private static final Pattern GOOGLE_MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"([^\"]*)\"");

    private final RestClient http = RestClient.create();
    private final String apiKey;
    private final String model;
    private final List<String> models;   // 主要模型 + 備用模型
    private final int timeoutSeconds;
    private final long retryDelayMs;

    /** 測試用：預設的備用模型、重試前等 2 秒 */
    public GeminiClient(String apiKey, String model, int timeoutSeconds) {
        this(apiKey, model, DEFAULT_FALLBACKS, timeoutSeconds, 2000);
    }

    @Autowired
    public GeminiClient(@Value("${gemini.key:}") String apiKey,
                        @Value("${gemini.model:gemini-3.8-flash}") String model,
                        @Value("${gemini.fallback-models:" + DEFAULT_FALLBACKS + "}") String fallbackModels,
                        @Value("${gemini.timeout-seconds:90}") int timeoutSeconds,
                        @Value("${gemini.retry-delay-ms:2000}") long retryDelayMs) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model.trim();
        this.timeoutSeconds = timeoutSeconds;
        this.retryDelayMs = retryDelayMs;
        this.models = new ArrayList<>();
        models.add(this.model);
        for (String fallback : fallbackModels.split(",")) {
            String m = fallback.trim();
            if (!m.isEmpty() && !models.contains(m)) {
                models.add(m);
            }
        }
    }

    @Override
    public String name() {
        return label(model);
    }

    @Override
    public boolean isEnabled() {
        return !apiKey.isBlank();
    }

    @Override
    public LlmAnswer ask(String prompt) {
        Map<String, Object> body = Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
        Failure last = null;
        for (String m : models) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    return new LlmAnswer(parseText(call(m, body)), label(m));
                } catch (RuntimeException e) {
                    last = classify(e);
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
        throw new IllegalStateException(last.message() + "（已自動重試，並試過備用模型：" + String.join("、", models) + "）");
    }

    /** 實際送出一次請求（測試時覆寫，模擬 503 等狀況） */
    protected Map<String, Object> call(String modelName, Map<String, Object> body) {
        try {
            // LLM 有時候會想很久：超過 gemini.timeout-seconds 秒就放棄
            return CompletableFuture.supplyAsync(() -> http.post()
                            .uri(URL, modelName)
                            .header("x-goog-api-key", apiKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve()
                            .body(new ParameterizedTypeReference<Map<String, Object>>() {}), Parallel.EXECUTOR)
                    .orTimeout(timeoutSeconds, TimeUnit.SECONDS)
                    .join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof TimeoutException) {
                throw new GeminiTimeoutException("Gemini 超過 " + timeoutSeconds + " 秒沒有回答，請稍後再試");
            }
            throw e.getCause() instanceof RuntimeException runtime ? runtime : e;
        }
    }

    /** 逾時：已經等很久了，不再重試 */
    static class GeminiTimeoutException extends IllegalStateException {
        GeminiTimeoutException(String message) {
            super(message);
        }
    }

    /**
     * 一次失敗的原因。
     *
     * @param retrySameModel 同一個模型等一下再試可能會成功（太忙、太頻繁）
     * @param tryOtherModel  換別的模型可能會成功
     */
    record Failure(String message, boolean retrySameModel, boolean tryOtherModel) {
    }

    /** 把錯誤分類，並換成看得懂的中文 */
    static Failure classify(RuntimeException e) {
        if (e instanceof GeminiTimeoutException) {
            return new Failure(e.getMessage(), false, false);
        }
        String raw = String.valueOf(e.getMessage());
        Matcher status = STATUS.matcher(raw);
        int code = status.find() ? Integer.parseInt(status.group(1)) : -1;
        Matcher google = GOOGLE_MESSAGE.matcher(raw);
        String detail = google.find() ? google.group(1) : "";

        if (code == 429) {
            return new Failure("Gemini 免費額度短時間內用太多次（429），請等一分鐘再試", true, true);
        }
        if (code >= 500) {
            return new Failure("Gemini 目前使用的人太多或暫時故障（" + code + "），請稍後再試", true, true);
        }
        if (code == 404) {
            return new Failure("找不到這個 Gemini 模型（404），請檢查 application.properties 的 gemini.model", false, true);
        }
        if (code == 401 || code == 403) {
            return new Failure("Gemini API key 無效或沒有權限（" + code + "），請檢查 .env 的 GEMINI_API_KEY", false, false);
        }
        if (code == 400) {
            return new Failure("Gemini 拒絕這個請求（400）" + (detail.isEmpty() ? "" : "：" + detail), false, false);
        }
        // 沒有狀態碼（例如被安全機制擋下、網路斷線）：照原本的訊息，但遮掉 key
        return new Failure(Secrets.mask(raw), false, false);
    }

    private static String label(String modelName) {
        return "Gemini (" + modelName + ")";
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

    /**
     * 從回傳的 JSON 取出文字：candidates[0].content.parts[*].text。
     * 沒有 candidates（例如被安全機制擋下）就丟例外，訊息裡寫原因。
     */
    static String parseText(Map<String, Object> response) {
        if (response == null) {
            throw new IllegalStateException("Gemini 沒有回傳內容");
        }
        if (response.get("candidates") instanceof List<?> candidates && !candidates.isEmpty()
                && candidates.get(0) instanceof Map<?, ?> first
                && first.get("content") instanceof Map<?, ?> content
                && content.get("parts") instanceof List<?> parts) {
            StringBuilder text = new StringBuilder();
            for (Object part : parts) {
                if (part instanceof Map<?, ?> p && p.get("text") instanceof String s && !Boolean.TRUE.equals(p.get("thought"))) {
                    text.append(s);
                }
            }
            if (!text.isEmpty()) {
                return text.toString();
            }
        }
        if (response.get("promptFeedback") instanceof Map<?, ?> feedback && feedback.get("blockReason") != null) {
            throw new IllegalStateException("Gemini 拒絕回答（" + feedback.get("blockReason") + "）");
        }
        throw new IllegalStateException("Gemini 沒有回傳文字");
    }
}
