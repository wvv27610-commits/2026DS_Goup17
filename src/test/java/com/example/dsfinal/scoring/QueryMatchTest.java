package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 查詢詞「有沒有出現」的判斷：中文／泰文整句、同義詞（避免誤刪） */
class QueryMatchTest {

    private static final Synonyms SYNONYMS = Synonyms.parse("""
            # 測試用
            掉毛, 換毛, 脫毛
            柯基, 柯基犬, corgi
            shedding, molting
            """);

    private static boolean in(String word, String text) {
        return SearchQuery.groupIn(List.of(word), text, SYNONYMS);
    }

    // ===== 中文整句打在一起 =====

    @Test
    void chineseSentenceWithoutSpacesMatchesPagesUsingTheSameWords() {
        // 以前要一字不差出現「柴犬怎麼洗澡」，所以 0 筆；現在柴、犬、洗、澡都有就算
        assertTrue(in("柴犬怎麼洗澡", "幫柴犬洗澡的五個步驟"));
        assertTrue(in("柴犬掉毛", "柴犬掉毛很嚴重怎麼辦"));
        assertTrue(in("柴犬掉毛", "柴犬一年換兩次毛，掉毛季要多梳"));
    }

    @Test
    void chineseSentenceStillRejectsUnrelatedPages() {
        assertFalse(in("柴犬怎麼洗澡", "柴犬的個性和歷史"));          // 只有柴犬：2／6
        assertFalse(in("柴犬掉毛", "柴犬的個性和歷史"));              // 只有柴犬：2／4
        assertFalse(in("柴犬洗澡", "黃金獵犬的飼養"));
    }

    @Test
    void twoCharacterWordsMustAppearWhole() {
        assertTrue(in("柴犬", "柴犬很可愛"));
        assertFalse(in("柴犬", "柴火和獵犬"));                        // 「柴」「犬」分開不算
    }

    @Test
    void coverageCountsCharactersCoveredByBigrams() {
        assertEquals(4.0 / 6, SearchQuery.coverage("柴犬怎麼洗澡", "幫柴犬洗澡"), 1e-9);
        assertEquals(1.0, SearchQuery.coverage("柴犬怎麼洗澡", "柴犬怎麼洗澡才不會怕水"), 1e-9);
        assertEquals(0.0, SearchQuery.coverage("柴犬怎麼洗澡", "貓咪的日常"), 1e-9);
    }

    // ===== 泰文 =====

    @Test
    void thaiSentenceIsSplitIntoWords() {
        // วิธี|เลี้ยง|สุนัข（怎麼｜養｜狗）：網頁有「養狗」兩個詞就算
        assertTrue(in("วิธีเลี้ยงสุนัข", "เลี้ยงสุนัขอย่างไรให้มีความสุข"));
        assertFalse(in("วิธีเลี้ยงสุนัข", "ข่าววันนี้"));
    }

    // ===== 同義詞 =====

    @Test
    void synonymsCountAsTheSameWord() {
        assertTrue(in("掉毛", "柴犬換毛期要注意什麼"));
        assertTrue(in("柴犬掉毛", "柴犬換毛期要注意什麼"));            // 變成「柴犬換毛」
        assertTrue(in("柯基", "Corgi 是英國的牧羊犬"));
        assertTrue(in("shedding", "Seasonal molting in dogs"));
        assertFalse(in("掉毛", "柴犬的個性"));
    }

    @Test
    void longestSynonymIsReplacedFirst() {
        List<String> variants = SYNONYMS.variants("柯基犬洗澡");
        assertTrue(variants.contains("柯基洗澡"), variants.toString());
        assertTrue(variants.contains("corgi洗澡"), variants.toString());
        assertFalse(variants.contains("corgi犬洗澡"), variants.toString());   // 不會只換掉「柯基」兩個字
    }

    @Test
    void projectSynonymFileLoads() {
        assertTrue(Synonyms.defaults().variants("掉毛").contains("換毛"));
    }

    // ===== 原本的規則不受影響 =====

    @Test
    void spacedLanguagesKeepTheirRules() {
        assertTrue(in("puppy", "Two puppies playing"));               // 詞幹
        assertFalse(in("corgi", "A husky in the snow"));
        assertFalse(SearchQuery.isUnspacedPhrase("shedding"));
        assertFalse(SearchQuery.isUnspacedPhrase("كلب"));              // 阿拉伯文有空白，不用涵蓋率
        assertTrue(SearchQuery.isUnspacedPhrase("柴犬怎麼洗澡"));
    }
}
