package com.example.dsfinal.scoring;

import java.util.List;

/**
 * 結果被計分算法排除的原因（前端依 reason 翻成介面語言）。
 *
 * @param reason missing-term（查詢詞沒出現）、missing-phrase（引號裡的完整詞組沒出現）、other（其他條件）
 * @param words  缺少的詞；missing-term 時是同一個 OR 群組裡的所有詞（任一個出現就算有）
 */
public record Rejection(String reason, List<String> words) {

    public static Rejection missingTerm(List<String> group) {
        return new Rejection("missing-term", List.copyOf(group));
    }

    public static Rejection missingPhrase(String phrase) {
        return new Rejection("missing-phrase", List.of(phrase));
    }

    public static Rejection other() {
        return new Rejection("other", List.of());
    }
}
