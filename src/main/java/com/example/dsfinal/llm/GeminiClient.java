package com.example.dsfinal.llm;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.dsfinal.util.Parallel;

/**
 * 呼叫 Google Gemini API（generateContent）。
 *
 * 免費方案：到 https://aistudio.google.com 用 Google 帳號建立 API key，不用綁卡，放進 .env 的 GEMINI_API_KEY。
 * key 放在 header（x-goog-api-key），不放在網址，錯誤訊息裡不會出現 key。
 * 模型在 application.properties 的 gemini.model（預設 gemini-3.8-flash，免費方案可用）。
 */
@Component
public class GeminiClient implements LlmClient {

    private static final String URL = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";

    private final RestClient http = RestClient.create();
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;

    public GeminiClient(@Value("${gemini.key:}") String apiKey,
                        @Value("${gemini.model:gemini-3.8-flash}") String model,
                        @Value("${gemini.timeout-seconds:90}") int timeoutSeconds) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model.trim();
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public String name() {
        return "Gemini (" + model + ")";
    }

    @Override
    public boolean isEnabled() {
        return !apiKey.isBlank();
    }

    @Override
    public String ask(String prompt) {
        Map<String, Object> body = Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
        try {
            // LLM 有時候會想很久：超過 gemini.timeout-seconds 秒就放棄
            Map<String, Object> response = CompletableFuture.supplyAsync(() -> http.post()
                            .uri(URL, model)
                            .header("x-goog-api-key", apiKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve()
                            .body(new ParameterizedTypeReference<Map<String, Object>>() {}), Parallel.EXECUTOR)
                    .orTimeout(timeoutSeconds, TimeUnit.SECONDS)
                    .join();
            return parseText(response);
        } catch (CompletionException e) {
            if (e.getCause() instanceof TimeoutException) {
                throw new IllegalStateException("Gemini 超過 " + timeoutSeconds + " 秒沒有回答");
            }
            throw e.getCause() instanceof RuntimeException runtime ? runtime : e;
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
