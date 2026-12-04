package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.scoring.ResultScorer;

/**
 * 用真正的 languages.json、profiles*.json：輸入什麼語言，就用那個語言搜尋、補那個語言的「狗」。
 * 不會連網路（沒有搜尋來源），只測組查詢字串。
 */
class MultilingualQueryTest {

    private final LanguageRegistry languages;
    private final ProfileRegistry profiles;
    private final SearchService service;

    MultilingualQueryTest() throws Exception {
        languages = new LanguageRegistry();
        profiles = new ProfileRegistry(languages);
        ResultScorer none = (ctx, r) -> 0;
        service = new SearchService(List.of(), Map.of("none", none), profiles, languages, null, null,
                "none", "", "", "狗,狗狗,犬,dog,dogs", "pet-owner", 5, 2, 8, true, 200, 30);
    }

    /** 介面是中文，使用者輸入 query，選「寵物主人」：回傳 [偵測到的語言, 實際送出的查詢] */
    private String[] searched(String query) {
        return searched(query, "pet-owner");
    }

    private String[] searched(String query, String profileId) {
        Language language = service.queryLanguage(query, languages.get("zh-TW"));
        Profile profile = profiles.get(profileId, language.code());
        return new String[] {language.code(), service.buildSearchedQuery(query, profile, language)};
    }

    @Test
    void chineseAndEnglishStillWork() {
        assertEquals(List.of("zh-TW", "柴犬 飼養"), List.of(searched("柴犬")));
        assertEquals(List.of("en", "shiba inu care"), List.of(searched("shiba inu")));
    }

    @Test
    void thaiUsesThaiSuffix() {
        // 查詢裡已經有狗 → 不補「สุนัข」，只補身份的主題詞
        assertEquals(List.of("th", "สุนัข อาหาร การเลี้ยง"), List.of(searched("สุนัข อาหาร")));
        // 沒有狗 → 加引號，補更精確的主題詞「อาหารสุนัข」（狗糧）
        assertEquals(List.of("th", "\"อาหาร\" อาหารสุนัข การเลี้ยง"), List.of(searched("อาหาร")));
        assertEquals(List.of("th", "\"ท้องเสีย\" สุนัข อาการ"), List.of(searched("ท้องเสีย", "dog-health")));
    }

    @Test
    void russianUsesRussianSuffix() {
        // 「собаки」是「собака」的變化，算已經有狗
        assertEquals(List.of("ru", "корм для собаки уход"), List.of(searched("корм для собаки")));
        assertEquals(List.of("ru", "\"рвота\" собака симптомы"), List.of(searched("рвота", "dog-health")));
    }

    @Test
    void languagesWithoutProfileTranslationUseTheirOwnDogWord() {
        assertEquals(List.of("ja", "\"しつけ\" 犬"), List.of(searched("しつけ")));
        assertEquals(List.of("ko", "\"사료\" 강아지"), List.of(searched("사료")));
        assertEquals(List.of("es", "comida para perro"), List.of(searched("comida para perro")));
        assertEquals(List.of("vi", "\"thức\" \"ăn\" chó"), List.of(searched("thức ăn")));
    }

    @Test
    void neverAddsChineseToOtherLanguages() {
        for (String q : List.of("อาหาร", "корм", "しつけ", "사료", "comida", "nourriture", "Futter für Welpen")) {
            String sent = searched(q)[1];
            assertFalse(sent.matches(".*[狗飼養].*"), q + " → " + sent);
        }
    }

    @Test
    void untranslatedProfileBorrowsEnglishKeywordsPlusDogWords() {
        Profile korean = profiles.get("pet-owner", "ko");
        assertFalse(korean.translated());
        assertEquals("", korean.queryPrefix());
        assertEquals("강아지", korean.querySuffix());
        assertEquals(2.0, korean.keywords().get("강아지"));
        assertTrue(korean.keywords().containsKey("corgi"));     // 借用英文翻譯
    }

    @Test
    void thaiAndRussianHaveEveryProfile() {
        for (String code : List.of("th", "ru")) {
            for (Profile p : profiles.all(code)) {
                assertTrue(p.translated(), p.id() + " 還沒有 " + code + " 翻譯");
                assertFalse(p.querySuffix().matches(".*\\p{IsHan}.*"), p.id() + " 的 " + code + " querySuffix 不該有中文");
            }
        }
    }
}
