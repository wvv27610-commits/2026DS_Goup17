package com.example.dsfinal.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.RelatedQuestion;

/** SerpApi google 回傳格式 → 結果 + 相關搜尋 */
class SerpApiGoogleProviderTest {

    @Test
    void parsesOrganicResultsAndRelatedSearches() {
        ProviderResponse response = SerpApiGoogleProvider.parse(Map.of(
                "organic_results", List.of(
                        Map.of("title", "柴犬", "link", "https://a.com", "snippet", "s", "thumbnail", "t"),
                        Map.of("title", "沒有網址"),
                        Map.of("title", "柯基", "link", "https://b.com")),
                "related_searches", List.of(
                        Map.of("query", "柴犬 價格", "link", "x"),
                        Map.of("query", "柴犬 價格"),
                        Map.of("query", " "),
                        Map.of("link", "沒有 query"))), "google");

        assertEquals(2, response.results().size());
        assertEquals("https://b.com", response.results().get(1).url());
        assertEquals(2, response.results().get(1).rank());
        assertEquals("", response.results().get(1).snippet());
        assertEquals("t", response.results().get(0).thumbnail());
        assertEquals(List.of("柴犬 價格"), response.relatedSearches());
    }

    @Test
    void parsesPeopleAlsoAsk() {
        ProviderResponse response = SerpApiGoogleProvider.parse(Map.of(
                "related_questions", List.of(
                        Map.of("question", "柴犬多久洗一次澡？", "snippet", "大約一個月一次",
                                "title", "柴犬洗澡", "link", "https://a.com"),
                        Map.of("question", "柴犬多久洗一次澡？"),
                        // AI 摘要型：回答在 text_blocks，出處在 references
                        Map.of("question", "柴犬會掉毛嗎？", "type", "ai_overview",
                                "text_blocks", List.of(Map.of("snippet", "一年換兩次毛")),
                                "references", List.of(Map.of("title", "換毛季", "link", "https://b.com"))),
                        Map.of("snippet", "沒有問題"))), "google");

        assertEquals(List.of(
                new RelatedQuestion("柴犬多久洗一次澡？", "大約一個月一次", "柴犬洗澡", "https://a.com"),
                new RelatedQuestion("柴犬會掉毛嗎？", "一年換兩次毛", "換毛季", "https://b.com")),
                response.relatedQuestions());
    }

    @Test
    void noResultsMessageIsNotAnError() {
        ProviderResponse response = SerpApiGoogleProvider.parse(
                Map.of("error", "Google hasn't returned any results for this query."), "google");
        assertTrue(response.results().isEmpty());
        assertTrue(response.relatedSearches().isEmpty());
    }

    @Test
    void otherErrorsAreThrown() {
        assertThrows(IllegalStateException.class,
                () -> SerpApiGoogleProvider.parse(Map.of("error", "Invalid API key"), "google"));
    }
}
