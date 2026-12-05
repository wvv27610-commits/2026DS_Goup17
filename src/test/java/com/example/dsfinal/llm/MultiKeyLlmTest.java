package com.example.dsfinal.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 組員的 key 合起來用：輪流、額度用完換下一把、無效的跳過 */
class MultiKeyLlmTest {

    private static final String QUOTA = "429 Too Many Requests: \"{ \"error\": { \"code\": 429, \"message\": "
            + "\"Quota exceeded for metric: GenerateRequestsPerDayPerProjectPerModel-FreeTier\" } }\"";
    private static final String BAD = "403 Forbidden: \"{ \"error\": { \"code\": 403 } }\"";

    /** 每把 key + 模型要回什麼（沒寫的 = 成功），記錄呼叫順序 */
    private static class Team extends GeminiClient {
        final Map<String, String> replies = new HashMap<>();
        final List<String> calls = new ArrayList<>();

        Team(String keys) {
            super(keys, "flash", "flash-lite", 90, 0);
        }

        @Override
        protected Map<String, Object> call(String apiKey, String modelName, Map<String, Object> body) {
            calls.add(apiKey + "/" + modelName);
            String reply = replies.getOrDefault(apiKey + "/" + modelName, "ok");
            if (!reply.equals("ok")) {
                throw new IllegalStateException(reply);
            }
            return Map.of("candidates", List.of(Map.of("content", Map.of(
                    "parts", List.of(Map.of("text", apiKey + " 回答"))))));
        }
    }

    @Test
    void requestsTakeTurnsAcrossKeys() {
        Team team = new Team("amy,ben,cat");
        assertTrue(team.isEnabled());
        assertEquals(3, team.keyCount());
        team.ask("p");
        team.ask("p");
        team.ask("p");
        team.ask("p");
        assertEquals(List.of("amy/flash", "ben/flash", "cat/flash", "amy/flash"), team.calls);
    }

    @Test
    void usedUpKeyIsSkippedAndNextKeyAnswersWithTheSameModel() {
        Team team = new Team("amy,ben");
        team.replies.put("amy/flash", QUOTA);
        LlmAnswer answer = team.ask("p");
        assertEquals("ben 回答", answer.text());
        assertEquals("Gemini (flash)", answer.label());      // 不用降級到 flash-lite
        assertEquals(List.of("amy/flash", "ben/flash"), team.calls);

        team.calls.clear();
        team.ask("p");                                       // 輪到 amy 開頭，但 amy 的 flash 暫停中
        assertEquals(List.of("ben/flash"), team.calls);
    }

    @Test
    void everyoneUsedUpFallsBackToTheLiteModel() {
        Team team = new Team("amy,ben");
        team.replies.put("amy/flash", QUOTA);
        team.replies.put("ben/flash", QUOTA);
        LlmAnswer answer = team.ask("p");
        assertEquals("Gemini (flash-lite)", answer.label());
        assertEquals(List.of("amy/flash", "ben/flash", "amy/flash-lite"), team.calls);
    }

    @Test
    void invalidKeyIsSkippedWhenOthersWork() {
        Team team = new Team("bad,good");
        team.replies.put("bad/flash", BAD);
        assertEquals("good 回答", team.ask("p").text());
        team.calls.clear();
        team.ask("p");
        team.ask("p");
        assertFalse(team.calls.contains("bad/flash"));        // 無效的 key 暫停，不再浪費時間
    }

    @Test
    void allKeysInvalidPointsToTheSetting() {
        Team team = new Team("bad1,bad2");
        team.replies.put("bad1/flash", BAD);
        team.replies.put("bad2/flash", BAD);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> team.ask("p"));
        assertTrue(e.getMessage().contains("GEMINI_API_KEY"), e.getMessage());
    }
}
