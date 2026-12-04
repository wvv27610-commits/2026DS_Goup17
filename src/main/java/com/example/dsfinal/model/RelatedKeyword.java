package com.example.dsfinal.model;

/**
 * 從前幾名結果的內文挖出來的相關關鍵字（Stage 4 語意分析）。
 *
 * @param word   關鍵字
 * @param pages  出現在幾個網頁裡（文件頻率 df）
 * @param count  在這些網頁裡總共出現幾次
 * @param weight 這個詞在目前身份裡的權重
 */
public record RelatedKeyword(String word, int pages, int count, double weight) {
}
