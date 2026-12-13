package com.example.dsfinal.model;

/**
 * Google 的「其他人也問了」（People also ask）裡的一個問題，SerpApi 回傳的 related_questions，不用多花額度。
 *
 * @param question 問題，例如「柴犬多久洗一次澡？」
 * @param snippet  Google 附的簡短回答；沒有就是空字串
 * @param title    回答出處的網頁標題；沒有就是空字串
 * @param link     回答出處的網址；沒有就是空字串
 */
public record RelatedQuestion(String question, String snippet, String title, String link) {
}
