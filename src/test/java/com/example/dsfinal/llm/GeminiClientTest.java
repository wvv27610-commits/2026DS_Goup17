package com.example.dsfinal.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
