package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.ImageResult;
import com.example.dsfinal.profile.Profile;

class ImageRankerTest {

    private static Profile profile(String id, Map<String, Double> keywords) {
        return new Profile(id, id, "", keywords, List.of(), "", "", "", "zh-TW", true);
    }

    private static ImageResult image(String title, int rank, boolean product) {
        return new ImageResult(title, "t", "o", "https://a.com/" + rank, "src", 0, 0, rank).withProduct(product);
    }

    private static List<String> titles(List<ImageResult> images) {
        return images.stream().map(ImageResult::title).toList();
    }

    @Test
    void relevantTitlesMoveUp() {
        Profile owner = profile("pet-owner", Map.of("柴犬", 3.0, "貓咪", -3.0));
        List<ImageResult> ranked = ImageRanker.rank(List.of(
                image("貓咪睡覺", 1, false),
                image("風景照", 2, false),
                image("柴犬洗澡", 3, false)), SearchQuery.parse("柴犬 洗澡"), owner);

        assertEquals(List.of("柴犬洗澡", "風景照", "貓咪睡覺"), titles(ranked));
        assertEquals(3, ranked.get(0).rank());   // 保留 Google 原本的名次
        assertTrue(ranked.get(0).score() > ranked.get(1).score());
    }

    @Test
    void productsGoDownUnlessShopping() {
        Profile owner = profile("pet-owner", Map.of());
        List<ImageResult> images = List.of(image("柴犬 A", 1, true), image("柴犬 B", 2, false));

        // 一般查詢：商品圖往後
        assertEquals(List.of("柴犬 B", "柴犬 A"), titles(ImageRanker.rank(images, SearchQuery.parse("柴犬"), owner)));
        // 查詢有「推薦」= 想買：商品圖往前
        assertEquals(List.of("柴犬 A", "柴犬 B"),
                titles(ImageRanker.rank(images, SearchQuery.parse("柴犬 牽繩 推薦"), owner)));
        // 「飼料選購」身份：商品圖往前
        assertEquals(List.of("柴犬 A", "柴犬 B"),
                titles(ImageRanker.rank(images, SearchQuery.parse("柴犬"), profile("dog-food", Map.of()))));
    }

    @Test
    void sameScoreKeepsGoogleOrder() {
        List<ImageResult> ranked = ImageRanker.rank(List.of(image("x", 1, false), image("y", 2, false)),
                SearchQuery.parse("柴犬"), profile("pet-owner", Map.of()));
        assertEquals(List.of("x", "y"), titles(ranked));
    }

    @Test
    void queryWordIsNotPenalised() {
        Profile food = profile("dog-food", Map.of("優惠", -2.0));
        double withQuery = ImageRanker.score(image("飼料優惠", 1, false), SearchQuery.parse("飼料 優惠"), food.keywords(), true, 1);
        double other = ImageRanker.score(image("飼料優惠", 1, false), SearchQuery.parse("飼料"), food.keywords(), true, 1);
        assertTrue(withQuery > other);
    }

    @Test
    void detectsShoppingWords() {
        assertTrue(ImageRanker.wantsToBuy("柴犬 牽繩 哪裡買"));
        assertTrue(ImageRanker.wantsToBuy("dog leash price"));
        assertFalse(ImageRanker.wantsToBuy("柴犬 洗澡"));
    }
}
