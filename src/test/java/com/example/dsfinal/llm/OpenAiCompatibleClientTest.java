package com.example.dsfinal.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** OpenAI 相容 API（Groq、GitHub Models、OpenRouter、OpenAI…）的 chat/completions 回傳格式和錯誤處理 */
class OpenAiCompatibleClientTest {

    @Test
    void parsesStringContent() {
        Map<String, Object> response = Map.of("choices", List.of(Map.of("message", Map.of(
                "role", "assistant", "content", "1. A | https://a.com | x"))));
        assertEquals("1. A | https://a.com | x", OpenAiCompatibleClient.parseText(response, "Groq"));
    }

    @Test
    void parsesListContent() {
        Map<String, Object> response = Map.of("choices", List.of(Map.of("message", Map.of(
                "content", List.of(Map.of("type", "text", "text", "第一段"), Map.of("type", "text", "text", "第二段"))))));
        assertEquals("第一段第二段", OpenAiCompatibleClient.parseText(response, "Groq"));
    }

    @Test
    void refusalOrEmptyIsAnError() {
        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> OpenAiCompatibleClient.parseText(
                Map.of("choices", List.of(Map.of("message", Map.of("refusal", "不能回答")))), "Groq"));
        assertTrue(refusal.getMessage().contains("不能回答"));
        assertThrows(IllegalStateException.class,
                () -> OpenAiCompatibleClient.parseText(Map.of("choices", List.of()), "Groq"));
    }

    @Test
    void namesAndKey() {
        OpenAiCompatibleClient off = new OpenAiCompatibleClient("", "https://api.groq.com/openai/v1/", "m", "Groq");
        assertFalse(off.isEnabled());
        OpenAiCompatibleClient on = new OpenAiCompatibleClient("k", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b", "Groq");
        assertTrue(on.isEnabled());
        assertEquals("openai-compatible", on.id());
        assertEquals("Groq", on.shortName());
        assertEquals("Groq (openai/gpt-oss-120b)", on.name());
        assertEquals("OpenAI 相容 (m)", new OpenAiCompatibleClient("k", "u", "m", " ").name());
    }

    /** 不連網路：照 script 回應，記錄送出的 body */
    private static class Scripted extends OpenAiCompatibleClient {
        final List<String> script;
        final List<Map<String, Object>> bodies = new ArrayList<>();

        Scripted(String... script) {
            super("k", "https://example.com/v1", "model-x", "Groq");
            this.script = new ArrayList<>(List.of(script));
        }

        @Override
        protected Map<String, Object> call(String apiKey, Map<String, Object> body) {
            bodies.add(body);
            String next = script.isEmpty() ? "ok" : script.remove(0);
            if (!next.equals("ok")) {
                throw new IllegalStateException(next);
            }
            return Map.of("choices", List.of(Map.of("message", Map.of("content", "回答"))));
        }
    }

    @Test
    void sendsModelAndPromptAsChatMessage() {
        Scripted client = new Scripted();
        LlmAnswer answer = client.ask("問題");
        assertEquals("回答", answer.text());
        assertEquals("Groq (model-x)", answer.label());
        assertEquals("model-x", client.bodies.get(0).get("model"));
        assertEquals(List.of(Map.of("role", "user", "content", "問題")), client.bodies.get(0).get("messages"));
    }

    @Test
    void rateLimitIsRetriedThenExplained() {
        Scripted once = new Scripted("429 Too Many Requests: \"{\\\"error\\\":{\\\"message\\\":\\\"Rate limit reached\\\"}}\"");
        assertEquals("回答", once.ask("p").text());
        assertEquals(2, once.bodies.size());

        Scripted always = new Scripted("429 Too Many Requests", "429 Too Many Requests");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> always.ask("p"));
        assertTrue(e.getMessage().startsWith("Groq 免費額度短時間內用太多次（429）"), e.getMessage());
    }

    @Test
    void badKeyPointsToTheRightSetting() {
        Scripted client = new Scripted("401 Unauthorized: \"{\\\"error\\\":{\\\"message\\\":\\\"Invalid API Key\\\"}}\"");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> client.ask("p"));
        assertTrue(e.getMessage().contains("OPENAI_COMPAT_API_KEY"), e.getMessage());
        assertEquals(1, client.bodies.size());
    }

    @Test
    void readsJsonEvenWhenLabelledAsPlainText() {
        // GitHub Models 有時候 Content-Type 寫 text/plain：先收文字再自己解析
        String raw = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"1. A | https://a.com | x\"}}]}";
        assertEquals("1. A | https://a.com | x",
                OpenAiCompatibleClient.parseText(OpenAiCompatibleClient.toMap(raw, "GPT-4.1"), "GPT-4.1"));
    }

    @Test
    void nonJsonAnswerShowsWhatCameBackWithoutTheKey() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> OpenAiCompatibleClient.toMap("<html>Moved: https://x.com/?token=secret123</html>", "GPT-4.1"));
        assertTrue(e.getMessage().contains("OPENAI_COMPAT_BASE_URL"), e.getMessage());
        assertTrue(e.getMessage().contains("<html>Moved"), e.getMessage());
        assertFalse(e.getMessage().contains("secret123"), e.getMessage());
        assertThrows(IllegalStateException.class, () -> OpenAiCompatibleClient.toMap("  ", "GPT-4.1"));
    }

    @Test
    void recognisesRetiredGitHubModels() {
        assertTrue(OpenAiCompatibleClient.isRetiredGitHubModels("https://models.github.ai/inference", "OK"));
        assertFalse(OpenAiCompatibleClient.isRetiredGitHubModels("https://openrouter.ai/api/v1", "OK"));
        assertFalse(OpenAiCompatibleClient.isRetiredGitHubModels("https://models.github.ai/inference", "{\"choices\":[]}"));
    }
}
