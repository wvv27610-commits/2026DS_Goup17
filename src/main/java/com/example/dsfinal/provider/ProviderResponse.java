package com.example.dsfinal.provider;

import java.util.List;

import com.example.dsfinal.model.SearchResult;

/**
 * 一個搜尋來源一次搜尋的完整回傳：結果 + 搜尋引擎建議的相關搜尋。
 *
 * @param results         搜尋結果
 * @param relatedSearches 相關搜尋（例如 Google 頁面最下方的「相關搜尋」）；來源沒有提供就是空的
 */
public record ProviderResponse(List<SearchResult> results, List<String> relatedSearches) {

    public static ProviderResponse of(List<SearchResult> results) {
        return new ProviderResponse(results, List.of());
    }
}
