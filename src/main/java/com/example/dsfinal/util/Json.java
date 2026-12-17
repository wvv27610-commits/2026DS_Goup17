package com.example.dsfinal.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON 工具：直接使用 Spring Boot 內建的 Jackson（JsonMapper），
 * 讓外部 API 回傳 Content-Type: text/plain 時也能正常解析，也方便讀取 resources 裡的 JSON 設定檔。
 */
public final class Json {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_LONG_FOR_INTS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private Json() {
    }

    /** 解析 JSON；格式不對就丟 IllegalArgumentException */
    public static Object parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("沒有內容");
        }
        try {
            return MAPPER.readValue(text, Object.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("JSON 格式錯誤：" + e.getOriginalMessage(), e);
        }
    }

    /** 解析最外層是 { } 的 JSON */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        if (parse(text) instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("最外層不是 JSON 物件");
    }

    /** 任意物件（Map、List、record…）→ JSON 文字 */
    public static String write(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("無法轉成 JSON：" + e.getOriginalMessage(), e);
        }
    }

    /** 直接把 src/main/resources 裡的 JSON 檔讀成指定的 Java 類別（例如 record 或 Map） */
    public static <T> T readResource(String path, Class<T> type) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return MAPPER.readValue(in, type);
        }
    }
}
