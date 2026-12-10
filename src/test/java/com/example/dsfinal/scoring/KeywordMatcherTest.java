package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** KeywordMatcher：中文最長匹配、英文整字比對 */
class KeywordMatcherTest {

    @Test
    void chineseLongestMatchStillWorks() {
        Map<String, Integer> counts = KeywordMatcher.count("我家的黃金獵犬很愛吃熱狗，狗狗好可愛",
                Set.of("黃金獵犬", "犬", "狗", "狗狗", "熱狗"));
        assertEquals(1, counts.get("黃金獵犬"));
        assertFalse(counts.containsKey("犬"));      // 「黃金獵犬」不會再拆出「犬」
        assertEquals(1, counts.get("熱狗"));
        assertEquals(1, counts.get("狗狗"));
        assertFalse(counts.containsKey("狗"));
    }

    @Test
    void englishWordsMustBeWholeWords() {
        Map<String, Integer> counts = KeywordMatcher.count(
                "My dog loves hotdogs. Category: vacation. The cat sleeps.",
                Set.of("dog", "cat"));
        assertEquals(1, counts.get("dog"));          // hotdogs 不算
        assertEquals(1, counts.get("cat"));          // category、vacation 不算
    }

    @Test
    void englishPluralsCount() {
        Map<String, Integer> counts = KeywordMatcher.count(
                "Dogs need vaccines. One vaccine a year. Doggo is not a dog.",
                Set.of("dog", "vaccine"));
        assertEquals(2, counts.get("dog"));          // Dogs + dog；Doggo 不算
        assertEquals(2, counts.get("vaccine"));      // vaccines + vaccine
    }

    @Test
    void englishPhrasesAndStopwords() {
        Map<String, Integer> counts = KeywordMatcher.count(
                "A golden retriever ate a hot dog. Hot dogs are not dog food.",
                Set.of("golden retriever", "hot dog", "dog", "dog food"));
        assertEquals(1, counts.get("golden retriever"));
        assertEquals(2, counts.get("hot dog"));      // hot dog + hot dogs，不會被算成 dog
        assertEquals(1, counts.get("dog food"));
        assertFalse(counts.containsKey("dog"));
    }

    @Test
    void mixedChineseAndEnglish() {
        Map<String, Integer> counts = KeywordMatcher.count("這款飼料通過AAFCO標準，柴犬Shiba很愛",
                Set.of("aafco", "shiba", "柴犬"));
        assertEquals(1, counts.get("aafco"));        // 前後是中文，算整字
        assertEquals(1, counts.get("shiba"));
        assertEquals(1, counts.get("柴犬"));
    }

    // ===== 其他語言（老師要求：泰文、俄文等也要能用）=====

    @Test
    void russianEndingsCountButLongerWordsDoNot() {
        Map<String, Integer> counts = KeywordMatcher.count(
                "Собака, собаки и собаками. Котлета, который, кота.", Set.of("собак", "кот"));
        assertEquals(3, counts.get("собак"));
        assertEquals(1, counts.get("кот"));   // кота 算；котлета、который 多了 4 個字母，不算
    }

    @Test
    void thaiUsesLongestMatchAndStopwords() {
        Map<String, Integer> counts = KeywordMatcher.count(
                "ความหมายของหมา และสุนัขจิ้งจอก กับสุนัข", Set.of("หมา", "หมาย", "สุนัข", "สุนัขจิ้งจอก"));
        assertEquals(1, counts.get("หมา"));      // ความหมาย 裡的 หมา 被 หมาย（排除詞）吃掉
        assertEquals(1, counts.get("หมาย"));
        assertEquals(1, counts.get("สุนัข"));    // สุนัขจิ้งจอก（狐狸）是另一個詞
    }

    @Test
    void otherLatinLanguagesUseWholeWords() {
        assertEquals(Map.of("chó", 1), KeywordMatcher.count("con chó chạy nhanh chóng", Set.of("chó")));
        assertEquals(Map.of("perro", 2), KeywordMatcher.count("Perros y un perro", Set.of("perro")));
    }

    @Test
    void wordCountForManyLanguages() {
        assertEquals(3, KeywordMatcher.textLength("สุนัขกินอาหาร"));   // สุนัข|กิน|อาหาร（BreakIterator 切詞）
        assertEquals(3, KeywordMatcher.textLength("Собака ест корм"));
        assertEquals(2, KeywordMatcher.textLength("강아지 사료"));
        assertEquals(4, KeywordMatcher.textLength("柴犬 dog 2"));
        assertEquals(5, KeywordMatcher.textLength("thức ăn cho chó con"));
    }
}
