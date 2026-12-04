package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 整理搜尋引擎給的「相關搜尋」（Stage 4）。
 *
 * 我們送出的查詢有身份附加字（例如「柴犬 狗 飼養」），Google 回的相關搜尋也常帶著這些字。
 * 使用者點相關搜尋時，SearchService 會再加一次附加字，所以這裡先把它們拿掉，避免變成「… 飼養 飼養」：
 *   - 用空白分開的詞，若是附加字、而且使用者原本沒輸入，就拿掉
 *   - 拿掉後是空的、或和使用者原本的查詢一樣，就不顯示
 *   - 重複的只留一個，最多 limit 個
 */
public final class RelatedSearchCleaner {

    private RelatedSearchCleaner() {
    }

    /**
     * @param related    搜尋來源給的相關搜尋（已合併多個來源，照順序）
     * @param userQuery  使用者原本輸入的查詢
     * @param addedWords 我們自動加上的字（身份前後綴、全域前後綴、通用狗字）
     */
    public static List<String> clean(List<String> related, String userQuery, Set<String> addedWords, int limit) {
        Set<String> userTokens = new LinkedHashSet<>(tokens(userQuery));
        Set<String> removable = new LinkedHashSet<>();
        for (String word : addedWords) {
            String w = word.toLowerCase(Locale.ROOT).trim();
            if (!w.isEmpty() && !userTokens.contains(w)) {
                removable.add(w);
            }
        }

        String normalizedUser = String.join(" ", tokens(userQuery));
        Set<String> seen = new LinkedHashSet<>();
        List<String> cleaned = new ArrayList<>();
        for (String q : related) {
            List<String> kept = new ArrayList<>();
            for (String token : q.trim().split("\\s+")) {
                if (!token.isBlank() && !removable.contains(token.toLowerCase(Locale.ROOT))) {
                    kept.add(token);
                }
            }
            String result = String.join(" ", kept);
            String key = result.toLowerCase(Locale.ROOT);
            if (result.isEmpty() || key.equals(normalizedUser) || !seen.add(key)) {
                continue;
            }
            cleaned.add(result);
            if (cleaned.size() >= limit) {
                break;
            }
        }
        return cleaned;
    }

    private static List<String> tokens(String text) {
        List<String> list = new ArrayList<>();
        for (String token : (text == null ? "" : text).trim().split("\\s+")) {
            if (!token.isBlank()) {
                list.add(token.toLowerCase(Locale.ROOT));
            }
        }
        return list;
    }
}
