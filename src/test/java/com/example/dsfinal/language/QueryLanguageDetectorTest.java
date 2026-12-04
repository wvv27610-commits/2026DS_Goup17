package com.example.dsfinal.language;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 老師要求：輸入中文、英文、泰文、俄文等都要能搜尋 → 先判斷查詢是哪個語言 */
class QueryLanguageDetectorTest {

    @Test
    void detectsByWritingSystem() {
        assertEquals("zh-TW", QueryLanguageDetector.detect("柴犬 飼料"));
        assertEquals("en", QueryLanguageDetector.detect("shiba inu food"));
        assertEquals("th", QueryLanguageDetector.detect("อาหารสุนัข"));
        assertEquals("ru", QueryLanguageDetector.detect("корм для собак"));
        assertEquals("ja", QueryLanguageDetector.detect("柴犬のしつけ"));      // 有假名 → 日文
        assertEquals("ko", QueryLanguageDetector.detect("강아지 사료"));
        assertEquals("ar", QueryLanguageDetector.detect("طعام الكلاب"));
        assertEquals("hi", QueryLanguageDetector.detect("कुत्ते का खाना"));
    }

    @Test
    void englishInsideOtherLanguagesDoesNotWin() {
        assertEquals("zh-TW", QueryLanguageDetector.detect("柴犬 DIY 玩具"));
        assertEquals("th", QueryLanguageDetector.detect("ร้านอาหาร pet friendly"));
    }

    @Test
    void latinLanguagesBySpecialLetters() {
        assertEquals("vi", QueryLanguageDetector.detect("thức ăn cho chó"));
        assertEquals("de", QueryLanguageDetector.detect("Hundefutter für Welpen"));
        assertEquals("es", QueryLanguageDetector.detect("¿qué come un perro?"));
        assertEquals("fr", QueryLanguageDetector.detect("nourriture pour chiot âgé"));
    }

    @Test
    void noLettersGivesNull() {
        assertNull(QueryLanguageDetector.detect("2024 !!"));
        assertNull(QueryLanguageDetector.detect(null));
    }

    // ===== 搭配 languages.json =====

    @Test
    void registryUsesDogWordsForPlainLatinQueries() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        Language ui = languages.get("zh-TW");
        assertEquals("es", languages.detectQueryLanguage("comida para perro", ui).code());   // 沒有特殊字母，但有 perro
        assertEquals("fr", languages.detectQueryLanguage("nourriture chien", ui).code());
        assertEquals("en", languages.detectQueryLanguage("dog food", ui).code());
        assertEquals("th", languages.detectQueryLanguage("อาหารสุนัข", ui).code());
        assertEquals("ru", languages.detectQueryLanguage("корм для собак", ui).code());
    }

    @Test
    void unknownScriptFallsBackToEnglishAndNoLettersToUiLanguage() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        Language ui = languages.get("zh-TW");
        assertEquals("en", languages.detectQueryLanguage("σκύλος", ui).code());   // 希臘文：languages.json 沒有
        assertEquals("zh-TW", languages.detectQueryLanguage("2024", ui).code());
    }

    @Test
    void onlyUiLanguagesAreInTheMenu() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        assertEquals(List.of("zh-TW", "en"), languages.uiLanguages().stream().map(Language::code).toList());
        assertEquals("th", languages.find("th").code());
    }
}
