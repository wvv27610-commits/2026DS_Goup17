package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.Profile;

/** 提案第 2 節：查詢詞必須出現、查詢詞優先 */
class ScoringRulesTest {

    private final Profile profile = new Profile("pet-owner", "寵物主人", "",
            Map.of("狗", 2.0, "貓咪", -1.0, "貓砂", -2.0, "狗仔隊", -2.0),
            List.of("熱狗"), "", "狗", "daily", "zh-TW", true);

    /** 假的下載器：每個網址回傳寫好的內文 */
    private static class FakePages extends HtmlKeywordExtractor {
        final Map<String, String> bodies;

        FakePages(Map<String, String> bodies) {
            this.bodies = bodies;
        }

        @Override
        public PageContent fetch(String url) {
            String body = bodies.get(url);
            return body == null ? PageContent.EMPTY : new PageContent("", body, List.of());
        }
    }

    private static MyScorer scorer(Map<String, String> bodies) {
        return new MyScorer(new FakePages(bodies), null, 200, 3, 2, -3, 0.5);
    }

    private static SearchResult result(String url, String title) {
        return SearchResult.of(title, url, "", "test", 1);
    }

    private ScoringContext ctx(String query) {
        return new ScoringContext(SearchQuery.parse(query), profile);
    }

    // ===== 查詢詞必須出現 =====

    @Test
    void everyQueryTermMustAppearInTitleOrBody() {
        MyScorer s = scorer(Map.of(
                "a", "柴犬和貓咪一起長大",
                "b", "柴犬的飼養方法",
                "c", "貓咪的故事"));
        ScoringContext c = ctx("柴犬 貓咪");
        assertTrue(s.accept(c, result("a", "")));
        assertFalse(s.accept(c, result("b", "")));          // 沒有「貓咪」
        assertTrue(s.accept(c, result("c", "柴犬日記")));     // 「柴犬」在標題也算
    }

    @Test
    void pagesThatCouldNotBeDownloadedAreKept() {
        // 網站擋程式、逾時：只有 Google 的短摘要，摘要沒提到「洗澡」也不排除（交給計分）
        MyScorer s = scorer(Map.of("ok", "柴犬的個性"));
        ScoringContext c = ctx("柴犬 洗澡");
        assertTrue(s.accept(c, result("blocked", "柴犬")));
        assertFalse(s.accept(c, result("ok", "柴犬")));                // 讀得到內文：照規則排除
    }

    @Test
    void chineseQueryWithoutSpacesKeepsRelevantPages() {
        MyScorer s = scorer(Map.of("a", "教你幫柴犬洗澡，不怕水的小技巧", "b", "柴犬的歷史"));
        ScoringContext c = ctx("柴犬怎麼洗澡");
        assertTrue(s.accept(c, result("a", "")));
        assertFalse(s.accept(c, result("b", "")));
    }

    @Test
    void rejectReasonSaysWhichWordIsMissing() {
        MyScorer s = scorer(Map.of("b", "柴犬的飼養方法"));
        assertEquals(Rejection.missingTerm(List.of("貓咪")), s.rejectReason(ctx("柴犬 貓咪"), result("b", "")));
        assertEquals(Rejection.missingTerm(List.of("貓咪", "兔子")),
                s.rejectReason(ctx("柴犬 貓咪 OR 兔子"), result("b", "")));
        assertEquals(Rejection.missingPhrase("柴犬洗澡"), s.rejectReason(ctx("\"柴犬洗澡\""), result("b", "")));
        assertEquals(null, s.rejectReason(ctx("柴犬"), result("b", "")));
    }

    @Test
    void orGroupNeedsOnlyOneWord() {
        MyScorer s = scorer(Map.of("a", "柯基很可愛", "b", "博美很可愛"));
        ScoringContext c = ctx("柴犬 OR 柯基");
        assertTrue(s.accept(c, result("a", "")));
        assertFalse(s.accept(c, result("b", "")));
    }

    @Test
    void autoAddedDogIsNotRequired() {
        // 使用者只搜尋「貓」，系統補上的「狗」不是查詢詞，所以沒有狗的網頁也不會被排除
        MyScorer s = scorer(Map.of("a", "貓咪的日常"));
        assertTrue(s.accept(ctx("貓"), result("a", "")));
    }

    @Test
    void notWordsAreNotRequired() {
        MyScorer s = scorer(Map.of("a", "狗狗食品推薦"));
        assertTrue(s.accept(ctx("狗狗食品 -罐頭"), result("a", "")));
    }

    // ===== 查詢詞優先 =====

    @Test
    void negativeKeywordsOverlappingQueryAreNotPenalised() {
        MyScorer s = scorer(Map.of());
        Map<String, Double> forCat = s.dictionary(ctx("貓"));
        assertEquals(0.0, forCat.get("貓咪"));        // 「貓咪」包含「貓」
        assertEquals(0.0, forCat.get("貓砂"));
        assertEquals(-2.0, forCat.get("狗仔隊"));      // 跟查詢無關，照樣扣分

        Map<String, Double> forDog = s.dictionary(ctx("柴犬"));
        assertEquals(-1.0, forDog.get("貓咪"));        // 沒搜尋貓，照樣扣分
    }

    @Test
    void notWordsStillPenalised() {
        Map<String, Double> weights = scorer(Map.of()).dictionary(ctx("貓 -貓砂"));
        assertEquals(0.0, weights.get("貓咪"));
        assertEquals(-3.0, weights.get("貓砂"));       // 使用者自己要排除的，用 NOT 的權重
    }

    @Test
    void densityNoLongerPenalisesTheSearchedTopic() {
        MyScorer s = scorer(Map.of());
        String body = "狗 貓咪 貓咪 貓砂";
        // 搜尋「柴犬」：狗 +2×1÷200×100=1，貓咪 −1×2÷200×100=−1，貓砂 −2×1÷200×100=−1 → −1
        assertEquals(-1.0, s.density(ctx("柴犬"), body), 1e-9);
        // 搜尋「貓」：貓咪、貓砂不扣分 → 只剩狗的 1
        assertEquals(1.0, s.density(ctx("貓"), body), 1e-9);
    }
}
