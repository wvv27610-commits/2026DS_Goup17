package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.PageStats;
import com.example.dsfinal.profile.Profile;

/** 每筆結果下方的字數、關鍵字次數 */
class PageStatsTest {

    private static final Profile PROFILE = new Profile("pet-owner", "寵物主人", "",
            Map.of("狗", 3.0, "柴犬", 3.0, "dog", 2.0, "貓", -2.0), List.of("熱狗"), "", "", "", "zh-TW", true);

    @Test
    void countsWordsAndPositiveKeywords() {
        PageStats stats = SearchService.pageStats("柴犬是狗，不是貓。我吃熱狗。Dogs are great", true, PROFILE);
        // 中文 11 個字 + 英文 3 個單字
        assertEquals(14, stats.words());
        // 柴犬、狗、Dogs = 3（貓是負權重不算；熱狗是排除詞，不會被算成狗）
        assertEquals(3, stats.keywords());
        assertEquals(3 * 100.0 / 14, stats.perHundredWords(), 1e-9);
        // 每一個詞的次數（負權重的貓、排除詞熱狗不列）
        assertEquals(Map.of("柴犬", 1, "狗", 1, "dog", 1), stats.counts());
    }

    @Test
    void emptyTextIsZero() {
        PageStats stats = SearchService.pageStats("", false, PROFILE);
        assertEquals(0, stats.words());
        assertEquals(0.0, stats.perHundredWords(), 0);
        assertFalse(stats.fromPage());
    }
}
