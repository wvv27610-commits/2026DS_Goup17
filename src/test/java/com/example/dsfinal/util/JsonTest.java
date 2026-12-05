package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void parsesChatCompletionResponse() {
        Map<String, Object> r = Json.parseObject("""
                {"id":"x","choices":[{"index":0,"message":{"role":"assistant","content":"1. A | https://a.com/ | \\"好\\"\\n2. B"}}],
                 "usage":{"total_tokens":123,"cost":0.5},"done":true,"extra":null}""");
        Map<?, ?> message = (Map<?, ?>) ((Map<?, ?>) ((List<?>) r.get("choices")).get(0)).get("message");
        assertEquals("1. A | https://a.com/ | \"好\"\n2. B", message.get("content"));
        assertEquals(123L, ((Map<?, ?>) r.get("usage")).get("total_tokens"));
        assertEquals(0.5, ((Map<?, ?>) r.get("usage")).get("cost"));
        assertEquals(Boolean.TRUE, r.get("done"));
        assertNull(r.get("extra"));
    }

    @Test
    void decodesUnicodeEscapes() {
        assertEquals("柴犬 🐕", Json.parse("\"\\u67f4\\u72ac \\ud83d\\udc15\""));
        assertEquals(List.of(), Json.parse(" [ ] "));
        assertEquals(Map.of(), Json.parse("{}"));
        assertEquals(-1.5e3, Json.parse("-1.5e3"));
    }

    @Test
    void rejectsNonJson() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("Unauthorized"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} x"));
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("[1,2]"));
    }

    @Test
    void writesRequestBodyThatParsesBack() {
        Map<String, Object> body = Map.of("model", "openai/gpt-4.1",
                "messages", List.of(Map.of("role", "user", "content", "查詢：柴犬\n\"引號\" \\ 結束")));
        assertEquals(body, Json.parse(Json.write(body)));
        assertEquals("[1,true,null,\"a\"]", Json.write(java.util.Arrays.asList(1, true, null, "a")));
    }
}
