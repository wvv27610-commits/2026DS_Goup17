package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** KeywordTrie：字典樹本身的行為 */
class KeywordTrieTest {

    @Test
    void insertAndContains() {
        KeywordTrie trie = new KeywordTrie(List.of("狗", "狗狗", "熱狗", "Golden Retriever", ""));
        assertEquals(4, trie.size());                      // 空字串不算
        assertTrue(trie.contains("狗狗"));
        assertTrue(trie.contains("golden retriever"));     // 不分大小寫
        assertFalse(trie.contains("熱"));                   // 只是路徑上的字，不是完整的詞
        assertFalse(trie.contains("貓"));

        trie.insert("狗");                                  // 重複加入不會多算
        assertEquals(4, trie.size());
    }

    @Test
    void matchLengthsAreLongestFirst() {
        KeywordTrie trie = new KeywordTrie(List.of("黃金", "黃金獵犬", "犬"));
        String text = "我家的黃金獵犬";
        assertEquals(List.of(4, 2), trie.matchLengthsAt(text, 3));   // 「黃金獵犬」比「黃金」先
        assertEquals(List.of(1), trie.matchLengthsAt(text, 6));      // 「犬」
        assertEquals(List.of(), trie.matchLengthsAt(text, 0));       // 「我」開頭沒有詞
    }

    @Test
    void keepsOriginalSpelling() {
        KeywordTrie trie = new KeywordTrie(List.of("AAFCO", "Shiba"));
        assertEquals("AAFCO", trie.original("aafco"));
        assertEquals("Shiba", trie.original("shiba"));
        assertEquals(null, trie.original("shi"));
    }

    @Test
    void matcherReturnsOriginalSpellingThroughTrie() {
        assertEquals(java.util.Map.of("AAFCO", 2),
                KeywordMatcher.count("aafco 認證、AAFCO 標準", java.util.Set.of("AAFCO")));
    }
}
