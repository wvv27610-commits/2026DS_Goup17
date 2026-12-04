package com.example.dsfinal.llm;

/**
 * LLM 回答裡的一筆網頁。
 *
 * @param rank   名次（LLM 寫的；沒寫就照出現順序）
 * @param title  標題
 * @param url    網址
 * @param reason LLM 說明為什麼相關
 * @param unsure LLM 自己標註「不確定」這個網址
 */
public record LlmItem(int rank, String title, String url, String reason, boolean unsure) {
}
