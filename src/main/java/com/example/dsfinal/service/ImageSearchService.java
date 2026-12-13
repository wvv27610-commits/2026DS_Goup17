package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.model.ImageResponse;
import com.example.dsfinal.model.ImageResult;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.provider.SerpApiImageProvider;
import com.example.dsfinal.scoring.ImageRanker;
import com.example.dsfinal.scoring.SearchQuery;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.util.TtlCache;

/**
 * 圖片搜尋流程：
 *   1. 查詢字串和網頁搜尋一樣處理（身份附加字、自動補「狗」，見 SearchService.buildSearchedQuery）
 *   2. 向 Google 圖片（SerpApi）搜尋，帶上語言參數
 *
 *   3. 用我們的算法重新排序（標題、來源、商品圖，見 scoring.ImageRanker）；每張都帶著 Google 原本的名次，
 *      前端可以切回 Google 的順序比較
 */
@Service
public class ImageSearchService {

    private final SerpApiImageProvider provider;
    private final SearchService searchService;
    private final ProfileRegistry profiles;
    private final LanguageRegistry languages;
    /** 圖片結果也快取（和網頁搜尋同樣的設定）：同一個查詢不重複花 SerpApi 額度 */
    private final TtlCache<String, List<ImageResult>> cache;

    public ImageSearchService(SerpApiImageProvider provider, SearchService searchService,
                              ProfileRegistry profiles, LanguageRegistry languages,
                              @Value("${search.cache-size:200}") int cacheSize,
                              @Value("${search.cache-minutes:30}") int cacheMinutes) {
        this.provider = provider;
        this.searchService = searchService;
        this.profiles = profiles;
        this.languages = languages;
        this.cache = new TtlCache<>(cacheSize, cacheMinutes, TimeUnit.MINUTES);
    }

    /** 有設定 SERPAPI_KEY 才能搜圖片 */
    public boolean isEnabled() {
        return provider.isEnabled();
    }

    /**
     * @param profileId    身份 id；沒給或找不到就用 profiles.json 的第一個
     * @param languageCode 語言代碼；沒給或找不到就用預設語言
     */
    public ImageResponse search(String query, String profileId, String languageCode) {
        return search(query, profileId, languageCode, null, ApiKeys.NONE);
    }

    /** 使用者在網頁上輸入了 SerpApi key 也算 */
    public boolean isEnabled(ApiKeys keys) {
        return provider.isEnabled(keys);
    }

    /**
     * @param searchLanguageCode 使用者選的搜尋語言（空的 = 自動），和網頁搜尋一樣會先翻譯查詢
     * @param keys               使用者在網頁上輸入的 API key
     */
    public ImageResponse search(String query, String profileId, String languageCode,
                                String searchLanguageCode, ApiKeys keys) {
        Language uiLanguage = languages.get(languageCode);
        if (query == null || query.isBlank()) {
            Language language = searchService.queryLanguage(query, uiLanguage);
            return new ImageResponse(List.of(), "", profiles.get(profileId, language.code()).id(), language.code());
        }
        // 和網頁搜尋一樣：查詢是泰文就用泰文搜；選了搜尋語言就先翻譯（見 SearchService.prepare）
        SearchService.PreparedQuery prepared = searchService.prepare(query, uiLanguage, searchLanguageCode, keys, new ArrayList<>());
        Language language = prepared.language();
        Profile profile = profiles.get(profileId, language.code());

        String searchedQuery = searchService.buildSearchedQuery(prepared.query(), profile, language);
        String key = language.code() + "\n" + searchedQuery;
        List<ImageResult> images = cache.get(key);
        if (images == null) {
            images = provider.search(searchedQuery, language, keys);
            cache.put(key, images);
        }
        // 計分很快（只看標題），所以快取的是 Google 原本的結果，每次依身份重新排
        List<ImageResult> ranked = ImageRanker.rank(images, SearchQuery.parse(prepared.query()), profile);
        return new ImageResponse(ranked, searchedQuery, profile.id(), language.code());
    }
}
