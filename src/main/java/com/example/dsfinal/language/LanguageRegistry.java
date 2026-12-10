package com.example.dsfinal.language;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.boot.json.JsonParserFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 讀取 languages.json，提供所有支援的語言。
 *
 * 要新增一種語言（例如日文 ja）：
 *   1. 在 languages.json 的 languages 陣列加一筆
 *   2. 新增 src/main/resources/profiles.ja.json（各身份的日文名稱和關鍵字，可以只翻譯一部分）
 *   3. 新增 src/main/resources/static/i18n/ja.json（網頁上的文字）
 * 只要「輸入這個語言能搜尋」、不需要介面翻譯的話，第 1 步加 "ui": false 和 "dogWords" 就夠了，
 * 第 2、3 步可以省略（沒有身份翻譯時，用英文翻譯的關鍵字 + 這個語言的狗字，見 ProfileRegistry）。
 */
@Component
public class LanguageRegistry {

    private static final String FILE = "languages.json";

    private final Map<String, Language> languages = new LinkedHashMap<>();
    private final String defaultCode;

    public LanguageRegistry() throws IOException {
        Map<String, Object> root = JsonParserFactory.getJsonParser().parseMap(readFile());
        for (Object item : (List<?>) root.get("languages")) {
            Map<?, ?> json = (Map<?, ?>) item;
            Language language = new Language(
                    text(json.get("code")),
                    text(json.get("label")),
                    text(json.get("googleHl")),
                    text(json.get("googleGl")),
                    text(json.get("braveLang")),
                    text(json.get("braveCountry")),
                    !Boolean.FALSE.equals(json.get("ui")),
                    words(json.get("dogWords")));
            languages.put(language.code(), language);
        }
        if (languages.isEmpty()) {
            throw new IllegalStateException(FILE + " 裡至少要有一種語言");
        }
        String configuredDefault = text(root.get("default"));
        this.defaultCode = languages.containsKey(configuredDefault)
                ? configuredDefault
                : languages.keySet().iterator().next();
    }

    /** 所有語言（照 languages.json 的順序） */
    public List<Language> all() {
        return List.copyOf(languages.values());
    }

    /** 出現在網頁語言選單的語言（ui 不是 false 的） */
    public List<Language> uiLanguages() {
        return languages.values().stream().filter(Language::ui).toList();
    }

    /** 用代碼找語言（完全相同，不分大小寫）；沒有就回傳 null，不會退回預設語言 */
    public Language find(String code) {
        if (code == null) {
            return null;
        }
        for (Language language : languages.values()) {
            if (language.code().equalsIgnoreCase(code.trim())) {
                return language;
            }
        }
        return null;
    }

    /**
     * 查詢是用哪個語言寫的（見 QueryLanguageDetector）。
     *   - 偵測不出來（只有數字、符號）→ 介面語言
     *   - 偵測到但 languages.json 沒有這個語言 → 英文（沒有英文就用介面語言）
     */
    public Language detectQueryLanguage(String query, Language uiLanguage) {
        String code = QueryLanguageDetector.detect(query);
        if (code == null) {
            return uiLanguage;
        }
        if (QueryLanguageDetector.isLatinGuess(code)) {
            // 只有拉丁字母時特殊字母不一定有（例如西班牙文 perro），查詢裡有某個語言的「狗」就用那個語言
            Language byDogWord = byLatinDogWord(query);
            if (byDogWord != null) {
                return byDogWord;
            }
        }
        Language found = find(code);
        if (found != null) {
            return found;
        }
        Language english = find("en");
        return english != null ? english : uiLanguage;
    }

    /** 查詢裡有哪個語言的狗字（整個單字，不分大小寫）；只看拉丁字母的語言，沒有就回傳 null */
    private Language byLatinDogWord(String query) {
        List<String> tokens = List.of(query.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"));
        for (Language language : languages.values()) {
            for (String word : language.dogWords()) {
                String w = word.toLowerCase(Locale.ROOT);
                if (QueryLanguageDetector.isLatinWord(w) && tokens.contains(w)) {
                    return language;
                }
            }
        }
        return null;
    }

    /** 預設語言（profiles.json 本身用的語言） */
    public Language defaultLanguage() {
        return languages.get(defaultCode);
    }

    /**
     * 用代碼找語言，不分大小寫；只給主要語言也可以（例如 en-US → en）。
     * 找不到或沒給就用預設語言。
     */
    public Language get(String code) {
        if (code == null || code.isBlank()) {
            return defaultLanguage();
        }
        String wanted = code.trim().toLowerCase(Locale.ROOT);
        for (Language language : languages.values()) {
            if (language.code().toLowerCase(Locale.ROOT).equals(wanted)) {
                return language;
            }
        }
        String primary = wanted.split("[-_]")[0];
        for (Language language : languages.values()) {
            if (language.code().toLowerCase(Locale.ROOT).split("[-_]")[0].equals(primary)) {
                return language;
            }
        }
        return defaultLanguage();
    }

    private static String readFile() throws IOException {
        try (InputStream in = new ClassPathResource(FILE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<String> words(Object value) {
        List<String> list = new ArrayList<>();
        if (value instanceof List<?> items) {
            for (Object item : items) {
                String word = text(item);
                if (!word.isEmpty()) {
                    list.add(word);
                }
            }
        }
        return List.copyOf(list);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
