package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** 錯誤訊息顯示在網頁前，要先把 API key 遮掉 */
class SecretsTest {

    @Test
    void masksKeyInUrl() {
        String message = "I/O error on GET request for \"https://serpapi.com/search.json?engine=google&q=%E7%8B%97"
                + "&api_key=abc123SECRET&num=10\": Read timed out";
        String masked = Secrets.mask(message);
        assertFalse(masked.contains("abc123SECRET"));
        assertEquals("I/O error on GET request for \"https://serpapi.com/search.json?engine=google&q=%E7%8B%97"
                + "&api_key=***&num=10\": Read timed out", masked);
    }

    @Test
    void masksKeyInJsonAndOtherParamNames() {
        assertEquals("{\"api_key\": \"***\", \"query\": \"dog\"}",
                Secrets.mask("{\"api_key\": \"tvly-SECRET\", \"query\": \"dog\"}"));
        assertEquals("https://x.com/?token=*** and key=***", Secrets.mask("https://x.com/?token=t0k and key=k3y"));
    }

    @Test
    void leavesNormalTextAlone() {
        assertEquals("monkey=banana 柴犬 搜尋失敗", Secrets.mask("monkey=banana 柴犬 搜尋失敗"));
        assertNull(Secrets.mask(null));
    }
}
