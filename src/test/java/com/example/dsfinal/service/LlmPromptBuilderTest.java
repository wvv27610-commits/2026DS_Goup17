package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.profile.Profile;

/** Stage 6：給 LLM 的提示詞 */
class LlmPromptBuilderTest {

    private static Profile profile() {
        Map<String, Double> keywords = new LinkedHashMap<>();
        keywords.put("散步", 1.0);
        keywords.put("柴犬", 3.0);
        keywords.put("飼料", 2.5);
        keywords.put("貓", -2.0);
        keywords.put("排除", 0.0);
        return new Profile("pet-owner", "寵物主人", "日常照顧", keywords, List.of(), "", "", "", "zh-TW", true);
    }

    @Test
    void chinesePromptHasQueryProfileAndWeightedKeywords() {
        String prompt = LlmPromptBuilder.build(" 柴犬 掉毛 ", profile(), "zh-TW");
        assertTrue(prompt.contains("查詢：柴犬 掉毛\n"));
        assertTrue(prompt.contains("使用者身份：寵物主人（日常照顧）"));
        // 權重高的先，整數不顯示 .0
        assertTrue(prompt.contains("柴犬(3)、飼料(2.5)、散步(1)"));
        assertTrue(prompt.contains("請避開的主題：貓\n"));
        assertFalse(prompt.contains("排除"));   // 權重 0 的不列
        assertTrue(prompt.contains("不要編造"));
    }

    @Test
    void otherLanguagesUseEnglishTemplate() {
        String prompt = LlmPromptBuilder.build("shiba", profile(), "en");
        assertTrue(prompt.startsWith("You are a search engine"));
        assertTrue(prompt.contains("Query: shiba\n"));
        assertTrue(prompt.contains("Topics to avoid: 貓\n"));
    }

    @Test
    void keywordListsAreLimited() {
        Map<String, Double> many = new LinkedHashMap<>();
        for (int i = 0; i < 30; i++) {
            many.put("k" + i, 1.0);
        }
        Profile big = new Profile("x", "x", "", many, List.of(), "", "", "", "zh-TW", true);
        assertEquals(LlmPromptBuilder.MAX_POSITIVE, LlmPromptBuilder.topKeywords(big, true, LlmPromptBuilder.MAX_POSITIVE).size());
        assertEquals("k0", LlmPromptBuilder.topKeywords(big, true, 3).get(0).getKey());   // 同權重照原順序
    }
}
