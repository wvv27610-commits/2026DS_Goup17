package com.example.dsfinal.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Gemini generateContent 回傳格式 → 文字 */
class GeminiClientTest {

    @Test
    void joinsTextParts() {
        Map<String, Object> response = Map.of("candidates", List.of(Map.of("content", Map.of(
                "role", "model",
                "parts", List.of(Map.of("text", "1. A https://a.com\n"), Map.of("text", "2. B https://b.com"))))));
        assertEquals("1. A https://a.com\n2. B https://b.com", GeminiClient.parseText(response));
    }

    @Test
    void skipsThoughtParts() {
        Map<String, Object> response = Map.of("candidates", List.of(Map.of("content", Map.of(
                "parts", List.of(Map.of("text", "內部思考", "thought", true), Map.of("text", "答案"))))));
        assertEquals("答案", GeminiClient.parseText(response));
    }

    @Test
    void blockedOrEmptyAnswersAreErrors() {
        IllegalStateException blocked = assertThrows(IllegalStateException.class,
                () -> GeminiClient.parseText(Map.of("promptFeedback", Map.of("blockReason", "SAFETY"))));
        assertTrue(blocked.getMessage().contains("SAFETY"));
        assertThrows(IllegalStateException.class, () -> GeminiClient.parseText(Map.of("candidates", List.of())));
        assertThrows(IllegalStateException.class, () -> GeminiClient.parseText(null));
    }

    @Test
    void enabledOnlyWithKey() {
        assertFalse(new GeminiClient("", "gemini-3.8-flash", 90).isEnabled());
        assertTrue(new GeminiClient("abc", "gemini-3.8-flash", 90).isEnabled());
        assertEquals("Gemini (gemini-3.8-flash)", new GeminiClient("abc", " gemini-3.8-flash ", 90).name());
    }

    // ===== 太忙時自動重試、改用備用模型 =====

    /** 不連網路：照 script 的順序回應（"ok" = 成功，其他 = 丟出這個錯誤訊息），記錄每次用的模型 */
    private static class ScriptedGemini extends GeminiClient {
        final List<String> script;
        final List<String> calledModels = new ArrayList<>();

        ScriptedGemini(String... script) {
            super("key", "main-model", "backup-1,backup-2", 90, 0);
            this.script = new ArrayList<>(List.of(script));
        }

        @Override
        protected Map<String, Object> call(String apiKey, String modelName, Map<String, Object> body) {
            calledModels.add(modelName);
            String next = script.isEmpty() ? "ok" : script.remove(0);
            if (next.equals("timeout")) {
                throw new LlmErrors.TimeoutFailure("Gemini 超過 45 秒沒有回答，請稍後再試");
            }
            if (!next.equals("ok")) {
                throw new IllegalStateException(next);
            }
            return Map.of("candidates", List.of(Map.of("content", Map.of(
                    "parts", List.of(Map.of("text", "回答 from " + modelName))))));
        }
    }

    private static final String BUSY = "503 Service Unavailable: \"{ \"error\": { \"code\": 503, "
            + "\"message\": \"This model is currently experiencing high demand.\", \"status\": \"UNAVAILABLE\" } }\"";

    @Test
    void busyModelIsRetriedOnce() {
        ScriptedGemini gemini = new ScriptedGemini(BUSY, "ok");
        LlmAnswer answer = gemini.ask("p");
        assertEquals(List.of("main-model", "main-model"), gemini.calledModels);
        assertEquals("Gemini (main-model)", answer.label());
    }

    @Test
    void stillBusyFallsBackToNextModel() {
        ScriptedGemini gemini = new ScriptedGemini(BUSY, BUSY, "ok");
        LlmAnswer answer = gemini.ask("p");
        assertEquals(List.of("main-model", "main-model", "backup-1"), gemini.calledModels);
        assertEquals("回答 from backup-1", answer.text());
        assertEquals("Gemini (backup-1)", answer.label());   // 標明實際用的模型
    }

    @Test
    void allBusyGivesFriendlyMessage() {
        ScriptedGemini gemini = new ScriptedGemini(BUSY, BUSY, BUSY, BUSY, BUSY, BUSY);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> gemini.ask("p"));
        assertEquals(6, gemini.calledModels.size());
        assertTrue(e.getMessage().startsWith("Gemini 目前使用的人太多或暫時故障（503）"), e.getMessage());
        assertTrue(e.getMessage().contains("main-model、backup-1、backup-2"));
        assertFalse(e.getMessage().contains("{"));             // 不再顯示一大串 JSON
    }

    @Test
    void badKeyIsNotRetried() {
        ScriptedGemini gemini = new ScriptedGemini("403 Forbidden: \"{ \"error\": { \"code\": 403 } }\"");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> gemini.ask("p"));
        assertEquals(List.of("main-model"), gemini.calledModels);
        assertTrue(e.getMessage().contains("GEMINI_API_KEY"));
    }

    @Test
    void missingModelSkipsStraightToNextModel() {
        ScriptedGemini gemini = new ScriptedGemini("404 Not Found: \"models/main-model is not found\"", "ok");
        assertEquals("Gemini (backup-1)", gemini.ask("p").label());
        assertEquals(List.of("main-model", "backup-1"), gemini.calledModels);
    }

    @Test
    void tooManyRequestsMessage() {
        LlmErrors.Failure f = GeminiClient.classify(new IllegalStateException("429 Too Many Requests: \"...\""));
        assertTrue(f.retrySameModel() && f.tryOtherModel());
        assertTrue(f.message().contains("429"));
    }

    @Test
    void slowModelSwitchesToNextModelWithoutWaitingAgain() {
        ScriptedGemini gemini = new ScriptedGemini("timeout", "ok");
        LlmAnswer answer = gemini.ask("p");
        assertEquals(List.of("main-model", "backup-1"), gemini.calledModels);   // 不再等同一個慢模型
        assertEquals("Gemini (backup-1)", answer.label());
    }

    @Test
    void allSlowGivesTimeoutMessage() {
        ScriptedGemini gemini = new ScriptedGemini("timeout", "timeout", "timeout");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> gemini.ask("p"));
        assertEquals(List.of("main-model", "backup-1", "backup-2"), gemini.calledModels);
        assertTrue(e.getMessage().startsWith("Gemini 超過 45 秒沒有回答"), e.getMessage());
    }
}
