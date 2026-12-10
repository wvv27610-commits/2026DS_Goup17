package com.example.dsfinal.llm;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.dsfinal.util.ApiKeys;

/**
 * 呼叫 Google Gemini API（generateContent）。
 *
 * 免費方案：到 https://aistudio.google.com 用 Google 帳號建立 API key，不用綁卡，放進 .env 的 GEMINI_API_KEY。
 * key 放在 header（x-goog-api-key），不放在網址，錯誤訊息裡不會出現 key。
 * 太忙時自動重試、改用 gemini.fallback-models 的備用模型（見 RetryingLlmClient）。
 */
@Component
public class GeminiClient extends RetryingLlmClient {

    private static final String URL = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";
    /** 備用模型：速度快的 Flash-Lite（主要模型太忙或想太久時用） */
    private static final String DEFAULT_FALLBACKS = "gemini-3.5-flash-lite,gemini-3.1-flash-lite";
    private static final LlmErrors ERRORS = new LlmErrors("Gemini", ".env 的 GEMINI_API_KEY", "application.properties 的 gemini.model");
    /** 使用者在網頁上輸入的 key 出錯時，告訴他檢查網頁上的設定 */
    private static final LlmErrors USER_KEY_ERRORS =
            new LlmErrors("Gemini", "網頁上「API 金鑰」裡的 Gemini key", "application.properties 的 gemini.model");

    private final RestClient http = RestClient.create();
    private final String apiKey;
    private LlmErrors errors = ERRORS;

    /** 測試用：預設的備用模型、重試前等 2 秒 */
    public GeminiClient(String apiKey, String model, int timeoutSeconds) {
        this(apiKey, model, DEFAULT_FALLBACKS, timeoutSeconds, 2000);
    }

    @Autowired
    public GeminiClient(@Value("${gemini.key:}") String apiKey,
                        @Value("${gemini.model:gemini-3.8-flash}") String model,
                        @Value("${gemini.fallback-models:" + DEFAULT_FALLBACKS + "}") String fallbackModels,
                        @Value("${gemini.timeout-seconds:45}") int timeoutSeconds,
                        @Value("${gemini.retry-delay-ms:2000}") long retryDelayMs) {
        super(model, fallbackModels, timeoutSeconds, retryDelayMs);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    @Override
    public String id() {
        return "gemini";
    }

    /** 使用者在網頁上輸入了 Gemini key：模型、備用模型、逾時都沿用伺服器的設定 */
    @Override
    public LlmClient withKeys(ApiKeys keys) {
        if (keys == null || !keys.has(ApiKeys.GEMINI)) {
            return this;
        }
        GeminiClient client = new GeminiClient(keys.get(ApiKeys.GEMINI), model, fallbackModels(), timeoutSeconds, retryDelayMs);
        client.errors = USER_KEY_ERRORS;
        return client;
    }

    @Override
    public String shortName() {
        return "Gemini";
    }

    @Override
    public boolean isEnabled() {
        return !apiKey.isBlank();
    }

    @Override
    protected LlmErrors errors() {
        return errors;
    }

    @Override
    protected String label(String modelName) {
        return "Gemini (" + modelName + ")";
    }

    @Override
    protected String request(String modelName, String prompt) {
        Map<String, Object> body = Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
        return parseText(call(modelName, body));
    }

    /** 實際送出一次請求（測試時覆寫，模擬 503 等狀況） */
    protected Map<String, Object> call(String modelName, Map<String, Object> body) {
        return withTimeout(() -> http.post()
                .uri(URL, modelName)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {}));
    }

    /** 測試用：Gemini 的錯誤分類 */
    static LlmErrors.Failure classify(RuntimeException e) {
        return ERRORS.classify(e);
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
