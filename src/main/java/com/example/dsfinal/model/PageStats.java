package com.example.dsfinal.model;

import java.util.Map;

/**
 * 一筆結果的內文統計（提案畫面示意：每筆結果下方顯示字數和關鍵字次數）。
 *
 * @param words    內文總字數 T（中文以字計、英文以單字計，同 KeywordMatcher.textLength）
 * @param keywords 身份裡「正權重關鍵字」在內文出現的總次數（最長匹配，「熱狗」不算「狗」）
 * @param fromPage true = 內文是下載的網頁；false = 網頁下載失敗，只統計搜尋引擎給的摘要
 * @param counts   每一個正權重關鍵字各出現幾次（次數多的在前）；加起來就是 keywords
 */
public record PageStats(int words, int keywords, boolean fromPage, Map<String, Integer> counts) {

    /** 每 100 字出現幾次關鍵字（字數 0 時是 0） */
    public double perHundredWords() {
        return words == 0 ? 0 : keywords * 100.0 / words;
    }
}
