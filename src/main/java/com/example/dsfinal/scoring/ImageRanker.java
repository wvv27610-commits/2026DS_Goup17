package com.example.dsfinal.scoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.example.dsfinal.model.ImageResult;
import com.example.dsfinal.profile.Profile;

/**
 * 圖片的重新排序（圖片搜尋也用我們的算法，不是照搬 Google 的順序）。
 *
 * 圖片沒有內文，下載 40 個網頁在免費主機上太慢，所以只看標題和來源網站：
 *
 *   分數 = K + Q + R + P
 *     K：身份關鍵字（和網頁搜尋同一份字典，含負權重；和查詢詞重疊的負權重不算），標題裡每個詞 權重 × 次數（最多算 2 次）
 *     Q：查詢詞出現在標題的個數 × 2（規則和網頁搜尋一樣，含同義詞、整句涵蓋率）
 *     R：Google 名次的底分 3 × (n − 名次 + 1) / n，第一張 3 分、最後一張接近 0：標題資訊少時大致維持 Google 的順序
 *     P：商品圖。想買東西（「飼料選購」身份，或查詢有「買、價格、推薦」等字）+2，否則 −2；
 *        只調整順序、不刪，前端可以切換「只看商品／不含商品」
 *
 * 同分照 Google 名次。
 */
public final class ImageRanker {

    static final double QUERY_WEIGHT = 2;
    static final double RANK_WEIGHT = 3;
    static final double PRODUCT_WEIGHT = 2;
    static final int MAX_COUNT = 2;

    /** 查詢裡有這些字 = 想買東西（中、英、泰、俄） */
    static final List<String> SHOPPING_WORDS = List.of(
            "買", "購買", "購入", "價格", "價錢", "多少錢", "推薦", "優惠", "便宜", "哪裡買", "选购", "购买", "价格",
            "buy", "price", "cheap", "shop", "deal", "ซื้อ", "ราคา", "купить", "цена");

    /** 身份本身就是在挑商品 */
    static final String SHOPPING_PROFILE = "dog-food";

    private ImageRanker() {
    }

    public static List<ImageResult> rank(List<ImageResult> images, SearchQuery query, Profile profile) {
        boolean shopping = SHOPPING_PROFILE.equals(profile.id()) || wantsToBuy(query.raw());
        int n = images.size();
        List<ImageResult> scored = new ArrayList<>();
        for (ImageResult image : images) {
            scored.add(image.withScore(round(score(image, query, profile.keywords(), shopping, n))));
        }
        scored.sort(Comparator.comparingDouble(ImageResult::score).reversed()
                .thenComparingInt(ImageResult::rank));
        return scored;
    }

    static double score(ImageResult image, SearchQuery query, Map<String, Double> keywords, boolean shopping, int n) {
        String text = image.title() + " " + image.source();
        double k = 0;
        for (Map.Entry<String, Integer> hit : KeywordMatcher.count(text, keywords.keySet()).entrySet()) {
            double weight = keywords.get(hit.getKey());
            if (weight < 0 && overlapsQuery(hit.getKey(), query)) {
                continue;   // 查詢詞優先（和網頁搜尋一樣）：查「優惠」時，「優惠」不扣分
            }
            k += weight * Math.min(hit.getValue(), MAX_COUNT);
        }
        double q = 0;
        for (List<String> group : query.requiredGroups()) {
            if (SearchQuery.groupIn(group, image.title())) {
                q += QUERY_WEIGHT;
            }
        }
        double r = n == 0 ? 0 : RANK_WEIGHT * (n - image.rank() + 1) / n;
        double p = image.product() ? (shopping ? PRODUCT_WEIGHT : -PRODUCT_WEIGHT) : 0;
        return k + q + r + p;
    }

    private static boolean overlapsQuery(String keyword, SearchQuery query) {
        String lowerKeyword = keyword.toLowerCase(Locale.ROOT);
        for (List<String> group : query.groups()) {
            for (String word : group) {
                String lowerWord = word.toLowerCase(Locale.ROOT);
                if (lowerKeyword.contains(lowerWord) || lowerWord.contains(lowerKeyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean wantsToBuy(String query) {
        String lower = query == null ? "" : query.toLowerCase(Locale.ROOT);
        return SHOPPING_WORDS.stream().anyMatch(lower::contains);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
