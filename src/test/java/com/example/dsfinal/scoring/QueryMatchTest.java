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
        // 柴犬洗澡用品：柴犬、犬洗、洗澡、澡用、用品；網頁有「柴犬」「洗澡」→ 柴犬洗澡 4／6
        assertEquals(4.0 / 6, SearchQuery.coverage("柴犬洗澡用品", "幫柴犬洗澡"), 1e-9);
        assertEquals(1.0, SearchQuery.coverage("柴犬洗澡用品", "柴犬洗澡用品推薦"), 1e-9);
        assertEquals(0.0, SearchQuery.coverage("柴犬洗澡用品", "貓咪的日常"), 1e-9);
        // 「怎麼」是疑問詞，不算：柴犬洗澡 4 個字都涵蓋
        assertEquals(1.0, SearchQuery.coverage("柴犬怎麼洗澡", "幫柴犬洗澡"), 1e-9);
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

    @Test
    void questionWordsTypedSeparatelyAreNotRequired() {
        SearchQuery q = SearchQuery.parse("柴犬 怎麼 洗澡");
        assertEquals(List.of(List.of("柴犬"), List.of("洗澡")), q.requiredGroups());
        // 只打疑問詞：沒有必須出現的詞
        assertTrue(SearchQuery.parse("如何").requiredGroups().isEmpty());
        // OR 群組裡有實詞就還是要出現
        assertEquals(1, SearchQuery.parse("怎麼 OR 柴犬").requiredGroups().size());
    }

    @Test
    void questionWordsInsideASentenceDoNotCountTowardCoverage() {
        // 「柴犬為什麼會掉毛」：不算「為什麼」→ 柴犬會掉毛 5 個字，網頁有 柴犬、掉毛 → 4／5
        assertEquals(0.8, SearchQuery.coverage("柴犬為什麼會掉毛", "柴犬換季掉毛很正常"), 1e-9);
        assertTrue(SearchQuery.groupIn(List.of("柴犬為什麼會掉毛"), "柴犬換季掉毛很正常"));
        // 泰文：วิธีเลี้ยงสุนัขอย่างไร（怎麼養狗）不算 อย่างไร
        assertTrue(SearchQuery.groupIn(List.of("เลี้ยงสุนัขอย่างไร"), "คู่มือการเลี้ยงสุนัขสำหรับมือใหม่"));
    }

    @Test
    void taiwanAndMainlandBreedNamesMatch() {
        // 實測被誤刪的：查「馬爾濟斯」，簡體網頁寫「马尔济斯」
        assertTrue(SearchQuery.groupIn(List.of("馬爾濟斯"), "马尔济斯的美容"));
        assertTrue(SearchQuery.groupIn(List.of("米格魯"), "比格犬掉毛嚴重嗎"));
        assertTrue(SearchQuery.groupIn(List.of("預防"), "狗狗壁蝨防治方法"));
        // 台灣犬是品種，米克斯是混種：不互相代替
        assertFalse(SearchQuery.groupIn(List.of("台灣犬"), "米克斯領養"));
    }
}
