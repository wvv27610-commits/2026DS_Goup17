package com.example.dsfinal.llm;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.util.Json;
import com.example.dsfinal.util.Secrets;

/**
 * 「OpenAI 相容」的 LLM API（POST {base-url}/chat/completions）。
 *
 * 很多服務都用和 OpenAI 一樣的格式，所以同一份程式換三個設定就能接：base URL、key、模型名稱。
 * 例如 OpenRouter、Groq（有免費方案），或真的 OpenAI（要先儲值）。GitHub Models 已在 2026/7/30 停止服務。
 * 四個設定都放在 .env（每個人可以接不同的服務，不用改 application.properties）：
 *   OPENAI_COMPAT_API_KEY   key（沒設定就不顯示這個按鈕）
 *   OPENAI_COMPAT_BASE_URL  例如 https://openrouter.ai/api/v1
 *   OPENAI_COMPAT_MODEL     例如 OpenRouter 模型列表裡結尾是 :free 的模型
 *   OPENAI_COMPAT_NAME      按鈕上的名稱，例如 OpenRouter
 * key 放在 Authorization header，不放在網址。太忙時自動重試（見 RetryingLlmClient）。
 */
@Component
public class OpenAiCompatibleClient extends RetryingLlmClient {

    /** 不自動轉址：自己處理（見 post），才不會把 POST 變成 GET */
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final String apiKey;
    private final String baseUrl;
    private final String displayName;
    private LlmErrors errors;
    /** 使用者給的網址不安全（不是 https、或是內部網路）時的原因；空字串代表沒問題 */
    private String blockedReason = "";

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
        this.errors = new LlmErrors(this.displayName, ".env 的 OPENAI_COMPAT_API_KEY",".env 的 OPENAI_COMPAT_MODEL");
    }

    @Override
    public String id() {
        return "openai-compatible";
    }

    /**
     * 使用者在網頁上輸入了 key（可以一起給網址、模型、名稱；沒給的沿用伺服器的設定）。
     * 使用者給的網址只接受 https 的公開網址，不然伺服器可能被拿來連內部服務。
     */
    @Override
    public LlmClient withKeys(ApiKeys keys) {
        if (keys == null || !keys.has(ApiKeys.LLM_KEY)) {
            return this;
        }
        String url = keys.or(ApiKeys.LLM_BASE_URL, baseUrl);
        boolean customModel = keys.has(ApiKeys.LLM_MODEL);
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(
                keys.get(ApiKeys.LLM_KEY), url, keys.or(ApiKeys.LLM_MODEL, model),
                customModel ? "" : fallbackModels(), keys.or(ApiKeys.LLM_NAME, displayName),
                timeoutSeconds, retryDelayMs);
        client.errors = new LlmErrors(client.displayName, "網頁上「API 金鑰」裡的 LLM key", "網頁上「API 金鑰」裡的模型名稱");
        if (keys.has(ApiKeys.LLM_BASE_URL) && !ApiKeys.isSafeBaseUrl(url)) {
            client.blockedReason = "LLM 網址只接受 https 的公開網址（不能是 localhost 或內部網路）：" + Secrets.mask(url);
        }
        return client;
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

    /**
     * 實際送出一次請求（測試時覆寫）。
     *
     * 用 Java 內建的 HttpClient，自己處理三件事：
     *   - 回傳先當成文字收下來再自己解析 JSON：有些服務的 Content-Type 是 text/plain
     *   - 轉址（3xx）：同一個網站就照新網址再 POST 一次（不會像一般轉址那樣變成 GET）；換網站就停下來，顯示新網址
     *   - 4xx/5xx：錯誤訊息開頭是狀態碼（和 Spring 一樣），RetryingLlmClient 才知道要不要重試
     */
    protected Map<String, Object> call(Map<String, Object> body) {
        if (!blockedReason.isEmpty()) {
            throw new IllegalStateException(blockedReason);   // 開頭沒有狀態碼：不重試，直接顯示原因
        }
        String json = Json.write(body);
        HttpResponse<String> response = withTimeout(() -> post(URI.create(baseUrl + "/chat/completions"), json, 0));
        if (isRetiredGitHubModels(baseUrl, response.body())) {
            throw new IllegalStateException("GitHub Models 已經在 2026/7/30 停止服務（現在不管送什麼都只回「OK」），"
                    + "請改用 OpenRouter 等其他服務：修改 .env 的 OPENAI_COMPAT_* 設定，見 README 第 19 節");
        }
        return toMap(response.body(), displayName, response.statusCode());
    }

    private HttpResponse<String> post(URI uri, String json, int redirects) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        int code = response.statusCode();
        if (code >= 300 && code < 400) {
            String location = response.headers().firstValue("location").orElse("");
            URI next = location.isEmpty() ? null : uri.resolve(location);
            if (next != null && redirects < 3 && "https".equalsIgnoreCase(next.getScheme())
                    && uri.getHost().equalsIgnoreCase(next.getHost())) {
                return post(next, json, redirects + 1);
            }
            throw new IllegalStateException(displayName + " 回傳轉址（" + code + "）到 "
                    + (location.isEmpty() ? "（沒有寫新網址）" : Secrets.mask(location))
                    + "，請把 .env 的 OPENAI_COMPAT_BASE_URL 改成新的網址");
        }
        if (code >= 400) {
            // 和 Spring 的錯誤訊息一樣：開頭是狀態碼，後面是回傳內容（LlmErrors 會從裡面找 "message"）
            throw new IllegalStateException(code + " " + Secrets.mask(shorten(response.body(), 500)));
        }
        return response;
    }

    /** GitHub Models 在 2026/7/30 停止服務，網域還在，但任何請求都只回純文字「OK」 */
    static boolean isRetiredGitHubModels(String baseUrl, String body) {
        return baseUrl.toLowerCase(java.util.Locale.ROOT).contains("models.github.ai")
                && body != null && body.strip().equalsIgnoreCase("OK");
    }

    /** 回傳的文字 → JSON 物件（測試用：狀態碼當成 200） */
    static Map<String, Object> toMap(String raw, String name) {
        return toMap(raw, name, 200);
    }

    /** 回傳的文字 → JSON 物件；不是 JSON 就把狀態碼和開頭一小段放進錯誤訊息（遮掉 key），方便看出原因 */
    static Map<String, Object> toMap(String raw, String name, int status) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException(name + " 沒有回傳內容（HTTP " + status + "），請檢查 .env 的 OPENAI_COMPAT_BASE_URL");
        }
        try {
            return Json.parseObject(raw.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + " 回傳的不是 JSON（HTTP " + status + "），請檢查 .env 的 OPENAI_COMPAT_BASE_URL："
                    + Secrets.mask(shorten(raw, 200)));
        }
    }

    private static String shorten(String text, int max) {
        String s = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        return s.length() > max ? s.substring(0, max) + "…" : s;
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
