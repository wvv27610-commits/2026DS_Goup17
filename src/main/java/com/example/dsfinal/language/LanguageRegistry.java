package com.example.dsfinal.language;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.example.dsfinal.util.Json;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 讀取 languages.json，提供所有支援的語言與查詢語言偵測。
 */
@Component
public class LanguageRegistry {

    private static final String FILE = "languages.json";

    /** 對應 languages.json 的結構，讓 Jackson 自動解析 */
    private record LanguagesFile(@JsonProperty("default") String defaultLang, List<LanguageEntry> languages) {}

    private record LanguageEntry(String code, String label, String googleHl, String googleGl,
                                 String braveLang, String braveCountry, Boolean ui, List<String> dogWords) {
        Language toLanguage() {
            List<String> words = dogWords == null ? List.of()
                    : dogWords.stream().filter(w -> w != null && !w.isBlank()).map(String::trim).toList();
            return new Language(clean(code), clean(label), clean(googleHl), clean(googleGl),
                    clean(braveLang), clean(braveCountry), !Boolean.FALSE.equals(ui), words);
        }

        private static String clean(String s) {
            return s == null ? "" : s.trim();
        }
    }

    private final Map<String, Language> languages = new LinkedHashMap<>();
    private final String defaultCode;

    public LanguageRegistry() throws IOException {
        LanguagesFile file = Json.readResource(FILE, LanguagesFile.class);
        if (file.languages() != null) {
            for (LanguageEntry entry : file.languages()) {
                Language language = entry.toLanguage();
                languages.put(language.code(), language);
            }
        }
        if (languages.isEmpty()) {
            throw new IllegalStateException(FILE + " 裡至少要有一種語言");
        }
        String configured = file.defaultLang() == null ? "" : file.defaultLang().trim();
        this.defaultCode = languages.containsKey(configured)
                ? configured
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

    /** 預設語言（profiles.json 本身用的語言） */
    public Language defaultLanguage() {
        return languages.get(defaultCode);
    }

    /** 用代碼找語言（完全相同，不分大小寫）；沒有就回傳 null */
    public Language find(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String wanted = code.trim();
        return languages.values().stream()
                .filter(l -> l.code().equalsIgnoreCase(wanted))
                .findFirst().orElse(null);
    }

    /** 用代碼找語言，支援主語言（例如 en-US → en）；找不到就用預設語言 */
    public Language get(String code) {
        Language exact = find(code);
        if (exact != null) {
            return exact;
        }
        if (code != null && !code.isBlank()) {
            String primary = code.trim().toLowerCase(Locale.ROOT).split("[-_]")[0];
            for (Language language : languages.values()) {
                if (language.code().toLowerCase(Locale.ROOT).split("[-_]")[0].equals(primary)) {
                    return language;
                }
            }
        }
        return defaultLanguage();
    }

    /**
     * 偵測查詢語言：偵測不到用介面語言；languages.json 沒有的退回英文（再沒有用介面語言）。
     */
    public Language detectQueryLanguage(String query, Language uiLanguage) {
        String code = QueryLanguageDetector.detect(query);
        if (code == null) {
            return uiLanguage;
        }
        if (QueryLanguageDetector.isLatinGuess(code)) {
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

    /** 拉丁字母語言（如西文 perro）字形分不出來時，靠各語言的狗字辨識 */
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
}
