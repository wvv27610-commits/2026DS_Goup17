package com.example.dsfinal.profile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.util.Json;

/**
 * 讀取 profiles.json（預設語言）和 profiles.<語言>.json（翻譯），提供所有身份與分組。
 * 沒有翻譯的語言會借用英文翻譯的關鍵字 + 該語言的狗字（權重 2），搜尋附加字只用該語言第一個狗字。
 */
@Component
public class ProfileRegistry {

    private static final String FILE = "profiles.json";
    private static final String FALLBACK_LANGUAGE = "en";
    private static final double DOG_WORD_WEIGHT = 2.0;

    private record ProfilesFile(List<ProfileGroup> groups, List<ProfileEntry> profiles) {}

    private record ProfileEntry(String id, String name, String description,
                                Map<String, Double> keywords, List<String> stopwords,
                                String queryPrefix, String querySuffix, String group) {
        Profile toProfile(String defaultCode) {
            return new Profile(clean(id), clean(name), clean(description),
                    keywords == null ? Map.of() : new LinkedHashMap<>(keywords),
                    stopwords == null ? List.of() : List.copyOf(stopwords),
                    clean(queryPrefix), clean(querySuffix), clean(group), defaultCode, true);
        }

        private static String clean(String s) {
            return s == null ? "" : s.trim();
        }
    }

    private final Map<String, Profile> profiles = new LinkedHashMap<>();
    private final List<ProfileGroup> groups = new ArrayList<>();
    private final Map<String, Map<?, ?>> translations = new LinkedHashMap<>();
    private final LanguageRegistry languages;

    public ProfileRegistry(LanguageRegistry languages) throws IOException {
        this.languages = languages;
        String defaultCode = languages.defaultLanguage().code();

        ProfilesFile root = Json.readResource(FILE, ProfilesFile.class);
        if (root.groups() != null) {
            groups.addAll(root.groups());
        }
        if (root.profiles() != null) {
            for (ProfileEntry entry : root.profiles()) {
                Profile profile = entry.toProfile(defaultCode);
                profiles.put(profile.id(), profile);
            }
        }
        if (profiles.isEmpty()) {
            throw new IllegalStateException(FILE + " 裡至少要有一個身份");
        }

        for (Language language : languages.all()) {
            if (language.code().equals(defaultCode)) {
                continue;
            }
            String file = "profiles." + language.code() + ".json";
            if (new ClassPathResource(file).exists()) {
                translations.put(language.code(), Json.readResource(file, Map.class));
            }
        }
    }

    /** 所有身份（預設語言，照 profiles.json 的順序） */
    public List<Profile> all() {
        return List.copyOf(profiles.values());
    }

    /** 所有身份，換成指定語言 */
    public List<Profile> all(String languageCode) {
        return profiles.values().stream().map(p -> localize(p, languageCode)).toList();
    }

    /** 所有分組，組名換成指定語言（沒翻譯的沿用預設語言） */
    public List<ProfileGroup> groups(String languageCode) {
        Map<?, ?> byId = translations.get(languages.get(languageCode).code());
        Object translatedGroups = byId == null ? null : byId.get("groups");
        return groups.stream().map(group -> {
            String name = group.name();
            if (translatedGroups instanceof Map<?, ?> map && map.get(group.id()) instanceof Map<?, ?> block) {
                String translated = ProfileLocalizer.text(block.get("name"));
                if (!translated.isEmpty()) {
                    name = translated;
                }
            }
            return new ProfileGroup(group.id(), name);
        }).toList();
    }

    /** 用 id 找身份；找不到或沒給就用第一個（預設語言） */
    public Profile get(String id) {
        return get(id, null);
    }

    /** 用 id 找身份並換成指定語言；id 找不到就用第一個 */
    public Profile get(String id, String languageCode) {
        Profile base = (id != null && profiles.containsKey(id))
                ? profiles.get(id)
                : profiles.values().iterator().next();
        return localize(base, languageCode);
    }

    private Profile localize(Profile base, String languageCode) {
        Language language = languages.get(languageCode);
        if (language.code().equals(languages.defaultLanguage().code())) {
            return base;
        }
        Map<?, ?> block = translation(language.code(), base.id());
        return block != null
                ? ProfileLocalizer.localize(base, block, language.code())
                : untranslated(base, language);
    }

    /** 沒有這個語言的翻譯：英文翻譯的關鍵字 + 這個語言的狗字，搜尋附加字只用這個語言的狗字 */
    private Profile untranslated(Profile base, Language language) {
        Profile borrowed = ProfileLocalizer.localize(base, translation(FALLBACK_LANGUAGE, base.id()), language.code());
        Map<String, Double> keywords = new LinkedHashMap<>(borrowed.keywords());
        for (String word : language.dogWords()) {
            keywords.putIfAbsent(word, DOG_WORD_WEIGHT);
        }
        String suffix = language.dogWords().isEmpty() ? "" : language.dogWords().get(0);
        return new Profile(base.id(), borrowed.name(), borrowed.description(), keywords, borrowed.stopwords(),
                "", suffix, base.group(), language.code(), false);
    }

    /** profiles.<語言>.json 裡這個身份的區塊；沒有就回傳 null */
    private Map<?, ?> translation(String languageCode, String profileId) {
        Map<?, ?> byId = translations.get(languageCode);
        Object block = byId == null ? null : byId.get(profileId);
        return block instanceof Map<?, ?> map ? map : null;
    }
}
