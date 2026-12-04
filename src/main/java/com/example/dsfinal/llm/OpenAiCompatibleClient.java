package com.example.dsfinal.llm;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 「OpenAI 相容」的 LLM API（POST {base-url}/chat/completions）。
 *
 * 很多服務都用和 OpenAI 一樣的格式，所以同一份程式換三個設定就能接：base URL、key、模型名稱。
 * 例如 Groq、GitHub Models、OpenRouter（有免費方案），或真的 OpenAI（要先儲值）。
 * 四個設定都放在 .env（每個人可以接不同的服務，不用改 application.properties）：
 *   OPENAI_COMPAT_API_KEY   key（沒設定就不顯示這個按鈕）
 *   OPENAI_COMPAT_BASE_URL  例如 https://api.groq.com/openai/v1
 *   OPENAI_COMPAT_MODEL     例如 openai/gpt-oss-120b
 *   OPENAI_COMPAT_NAME      按鈕上的名稱，例如 Groq
 * key 放在 Authorization header，不放在網址。太忙時自動重試（見 RetryingLlmClient）。
 */
@Component
public class OpenAiCompatibleClient extends RetryingLlmClient {

    private final RestClient http = RestClient.create();
    private final String apiKey;
    private final String baseUrl;
    private final String displayName;
    private final LlmErrors errors;

    /** 測試用：沒有備用模型、重試前不等 */
    public OpenAiCompatibleClient(String apiKey, String baseUrl, String model, String displayName) {
        this(apiKey, baseUrl, model, "", displayName, 90, 0);
    }

    @Autowired
    public OpenAiCompatibleClient(@Value("${openai-compat.key:}") String apiKey,
                                  @Value("${openai-compat.base-url:https://api.groq.com/openai/v1}") String baseUrl,
                                  @Value("${openai-compat.model:openai/gpt-oss-120b}") String model,
                                  @Value("${openai-compat.fallback-models:}") String fallbackModels,
                                  @Value("${openai-compat.name:Groq}") String displayName,
                                  @Value("${openai-compat.timeout-seconds:45}") int timeoutSeconds,
                                  @Value("${openai-compat.retry-delay-ms:2000}") long retryDelayMs) {
        super(model, fallbackModels, timeoutSeconds, retryDelayMs);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.displayName = displayName.isBlank() ? "OpenAI 相容" : displayName.trim();
        this.errors = new LlmErrors(this.displayName, "OPENAI_COMPAT_API_KEY", ".env 的 OPENAI_COMPAT_MODEL");
    }

    @Override
    public String id() {
        return "openai-compatible";
    }

    @Override
    public String shortName() {
        return displayName;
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
        return displayName + " (" + modelName + ")";
    }

    @Override
    protected String request(String modelName, String prompt) {
        Map<String, Object> body = Map.of(
                "model", modelName,
                "messages", List.of(Map.of("role", "user", "content", prompt)));
        return parseText(call(body), displayName);
    }

    /** 實際送出一次請求（測試時覆寫） */
    protected Map<String, Object> call(Map<String, Object> body) {
        return withTimeout(() -> http.post()
                .uri(baseUrl + "/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {}));
    }

    /**
     * 從回傳的 JSON 取出文字：choices[0].message.content。
     * content 通常是字串；有些服務回傳 [{"type": "text", "text": "..."}]，也接受。
     */
    static String parseText(Map<String, Object> response, String name) {
        if (response == null) {
            throw new IllegalStateException(name + " 沒有回傳內容");
        }
        if (response.get("choices") instanceof List<?> choices && !choices.isEmpty()
                && choices.get(0) instanceof Map<?, ?> first
                && first.get("message") instanceof Map<?, ?> message) {
            Object content = message.get("content");
            if (content instanceof String s && !s.isBlank()) {
                return s;
            }
            if (content instanceof List<?> parts) {
                StringBuilder text = new StringBuilder();
                for (Object part : parts) {
                    if (part instanceof Map<?, ?> p && p.get("text") instanceof String s) {
                        text.append(s);
                    }
                }
                if (!text.isEmpty()) {
                    return text.toString();
                }
            }
            if (message.get("refusal") instanceof String refusal && !refusal.isBlank()) {
                throw new IllegalStateException(name + " 拒絕回答（" + refusal + "）");
            }
        }
        throw new IllegalStateException(name + " 沒有回傳文字");
    }
}
