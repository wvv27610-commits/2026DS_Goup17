package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.scoring.SearchQuery;

/** 同分規則：分數 → 查詢詞在標題 → 原始名次（提案第 2 節第五點） */
class RankingOrderTest {

    private static SearchResult r(String title, int rank, double score) {
        return SearchResult.of(title, "https://example.com/" + rank, "", "test", rank).withScore(score);
    }

    @Test
    void tiesAreBrokenByTitleThenOriginalRank() {
        List<SearchResult> list = new ArrayList<>(List.of(
                r("狗狗日常", 1, 5.0),
                r("柴犬飼養指南", 4, 5.0),
                r("其他文章", 2, 7.0),
                r("柴犬照片", 3, 5.0)));
        list.sort(SearchService.rankingOrder(SearchQuery.parse("柴犬")));

        assertEquals(List.of("其他文章", "柴犬照片", "柴犬飼養指南", "狗狗日常"),
                list.stream().map(SearchResult::title).toList());
        // 7 分最高；三個 5 分裡，標題有「柴犬」的兩篇在前，兩篇之間再比原始名次（3 比 4 前面）
    }
}
