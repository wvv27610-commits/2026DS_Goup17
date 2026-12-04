package com.example.dsfinal.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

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
