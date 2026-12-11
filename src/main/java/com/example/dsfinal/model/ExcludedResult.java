package com.example.dsfinal.model;

import java.util.List;

/**
 * 搜尋引擎有給、但被計分算法排除的結果（顯示在結果最下面，讓使用者知道排除了什麼、為什麼）。
 *
 * @param title  標題
 * @param url    網址
 * @param rank   在搜尋引擎裡的原本名次
 * @param reason 排除原因：missing-term、missing-phrase、other（見 scoring.Rejection）
 * @param words  缺少的詞
 */
public record ExcludedResult(String title, String url, int rank, String reason, List<String> words) {
}
