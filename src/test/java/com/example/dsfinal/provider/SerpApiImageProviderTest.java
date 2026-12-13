package com.example.dsfinal.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.ImageResult;

/** SerpApi google_images 回傳格式 → ImageResult */
class SerpApiImageProviderTest {

    private static Map<String, Object> image(String title, String thumbnail, String original) {
        return Map.of("title", title, "thumbnail", thumbnail, "original", original,
                "link", "https://example.com/" + title, "source", "Example",
                "original_width", 800, "original_height", 600);
    }

    @Test
    void mapsFieldsAndNumbersRanks() {
        List<ImageResult> results = SerpApiImageProvider.parse(
                Map.of("images_results", List.of(image("a", "t1", "o1"), image("b", "t2", "o2"))), 10);

        assertEquals(2, results.size());
        ImageResult first = results.get(0);
        assertEquals("a", first.title());
        assertEquals("t1", first.thumbnail());
        assertEquals("o1", first.original());
        assertEquals("https://example.com/a", first.pageUrl());
        assertEquals("Example", first.source());
        assertEquals(800, first.width());
        assertEquals(600, first.height());
        assertEquals(1, first.rank());
        assertEquals(2, results.get(1).rank());
    }

    @Test
    void missingPartsFallBackOrAreSkipped() {
        List<ImageResult> results = SerpApiImageProvider.parse(Map.of("images_results", List.of(
                Map.of("title", "only-thumb", "thumbnail", "t"),          // 沒有原圖 → 原圖用縮圖
                Map.of("title", "only-original", "original", "o"),        // 沒有縮圖 → 縮圖用原圖
                Map.of("title", "nothing"))), 10);                        // 兩個都沒有 → 略過

        assertEquals(2, results.size());
        assertEquals("t", results.get(0).original());
        assertEquals("o", results.get(1).thumbnail());
        assertEquals(0, results.get(0).width());   // 沒有尺寸就是 0
    }

    @Test
    void limitsNumberOfResults() {
        List<Object> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(image("img" + i, "t" + i, "o" + i));
        }
        assertEquals(5, SerpApiImageProvider.parse(Map.of("images_results", many), 5).size());
    }

    @Test
    void noResultsIsNotAnError() {
        Map<String, Object> body = Map.of("error", "Google Images hasn't returned any results for this query.");
        assertTrue(SerpApiImageProvider.parse(body, 10).isEmpty());
        assertTrue(SerpApiImageProvider.parse(null, 10).isEmpty());
    }

    @Test
    void otherErrorsAreThrown() {
        Map<String, Object> body = Map.of("error", "Invalid API key.");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> SerpApiImageProvider.parse(body, 10));
        assertEquals("Invalid API key.", e.getMessage());
    }

    @Test
    void marksProductImages() {
        List<ImageResult> results = SerpApiImageProvider.parse(Map.of("images_results", List.of(
                Map.of("title", "a", "thumbnail", "t", "link", "https://shopee.tw/item-1", "source", "蝦皮購物"),
                Map.of("title", "b", "thumbnail", "t", "is_product", true),
                Map.of("title", "c", "thumbnail", "t", "link", "https://zh.wikipedia.org/wiki/柴犬", "source", "Wikipedia"))),
                10);

        assertTrue(results.get(0).product());
        assertTrue(results.get(1).product());
        assertEquals(false, results.get(2).product());
    }
}
