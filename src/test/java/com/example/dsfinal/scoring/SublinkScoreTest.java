package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.Link;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.profile.Profile;

/**
 * 子網頁分數 S = β × 子網頁 D 的加權平均（老師要求：sublink 的內容也要算分）。
 *
 *   首頁 /        連到 /a、/b、/c
 *   /a  內文 4 個「狗」 → D = clamp(4 × 2 ÷ 200 × 100, −3, 3) = 3（被上限 C 截掉）
 *   /b  內文 1 個「狗」 → D = 1 × 2 ÷ 200 × 100 = 1
 *   /c  打不開         → 不算
 *   S = 0.5 × (3 + 1) ÷ 2 = 1.0
 */
class SublinkScoreTest {

    private static final String HOME = "https://dog.example.com/";

    private final Profile profile = new Profile("pet-owner", "寵物主人", "",
            Map.of("狗", 2.0, "貓", -2.0), List.of(), "", "", "", "zh-TW", true);

    private static class FakeSite extends HtmlKeywordExtractor {
        final Map<String, PageContent> pages = new HashMap<>();

        @Override
        public PageContent fetch(String url) {
            return pages.getOrDefault(url, PageContent.EMPTY);
        }
    }

    private static MyScorer scorer(FakeSite site) {
        return new MyScorer(site, new LinkTreeBuilder(site, 2, 30, 3, 16), 200, 3, 2, -3, 0.5);
    }

    private ScoringContext ctx(String query) {
        return new ScoringContext(SearchQuery.parse(query), profile);
    }

    @Test
    void averagesDensityOfDownloadedSubpages() {
        FakeSite site = new FakeSite();
        site.pages.put(HOME, new PageContent("首頁", "歡迎", List.of(
                new Link("A", HOME + "a"), new Link("B", HOME + "b"), new Link("C", HOME + "c"))));
        site.pages.put(HOME + "a", new PageContent("A", "狗 狗 狗 狗", List.of()));
        site.pages.put(HOME + "b", new PageContent("B", "狗", List.of()));

        MyScorer s = scorer(site);
        assertEquals(1.0, s.sublinkScore(ctx("柴犬"), new LinkTreeBuilder(site, 2, 30, 3, 16).build(HOME, profile)), 1e-9);
    }

    @Test
    void negativeSubpagesLowerTheScoreUnlessTheQueryAsksForIt() {
        FakeSite site = new FakeSite();
        site.pages.put(HOME, new PageContent("首頁", "歡迎", List.of(new Link("A", HOME + "a"))));
        site.pages.put(HOME + "a", new PageContent("A", "貓", List.of()));
        LinkTreeBuilder trees = new LinkTreeBuilder(site, 2, 30, 3, 16);
        MyScorer s = scorer(site);

        assertEquals(0.5 * -1.0, s.sublinkScore(ctx("柴犬"), trees.build(HOME, profile)), 1e-9);
        assertEquals(0.0, s.sublinkScore(ctx("貓"), trees.build(HOME, profile)), 1e-9);   // 查詢詞優先：貓權重視為 0
    }

    @Test
    void noDownloadedSubpagesMeansZero() {
        FakeSite site = new FakeSite();
        site.pages.put(HOME, new PageContent("首頁", "狗", List.of()));
        assertEquals(0.0, scorer(site).sublinkScore(ctx("柴犬"),
                new LinkTreeBuilder(site, 2, 30, 3, 16).build(HOME, profile)), 1e-9);
    }
}
