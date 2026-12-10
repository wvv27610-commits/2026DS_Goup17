package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

class ApiKeysTest {

    @Test
    void readsHeadersAndFallsBackToServerKey() {
        Map<String, String> headers = Map.of("X-Key-Serpapi", "  user-serp  ", "X-Key-Brave", "");
        ApiKeys keys = ApiKeys.fromHeaders(headers::get);

        assertEquals("user-serp", keys.get(ApiKeys.SERPAPI));
        assertEquals("server", keys.or(ApiKeys.BRAVE, "server"));   // 空的 = 沒給
        assertTrue(keys.hasSearchKey());
        assertFalse(keys.hasLlmKey());
    }

    @Test
    void ignoresValuesWithNewlines() {
        ApiKeys keys = ApiKeys.of(Map.of(ApiKeys.GEMINI, "abc\r\nX-Evil: 1"));
        assertFalse(keys.has(ApiKeys.GEMINI));
    }

    @Test
    void baseUrlMustBePublicHttps() {
        assertTrue(ApiKeys.isSafeBaseUrl("https://8.8.8.8/v1"));
        assertFalse(ApiKeys.isSafeBaseUrl("http://8.8.8.8/v1"));          // 不是 https
        assertFalse(ApiKeys.isSafeBaseUrl("https://localhost:8080/v1"));
        assertFalse(ApiKeys.isSafeBaseUrl("https://127.0.0.1/v1"));
        assertFalse(ApiKeys.isSafeBaseUrl("https://10.0.0.5/v1"));         // 內部網路
        assertFalse(ApiKeys.isSafeBaseUrl("https://169.254.169.254/"));    // 雲端主機的 metadata
        assertFalse(ApiKeys.isSafeBaseUrl("not a url"));
    }
}
