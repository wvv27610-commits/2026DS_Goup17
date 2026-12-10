package com.example.dsfinal.provider;

import java.util.List;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.model.SearchResult;

/**
 * 搜尋來源的接口。
 *
 * 要加一個新的搜尋來源，只要：
 *   1. 在 provider 套件裡新增一個 class，implements SearchProvider
 *   2. 在 class 上面加 @Component
 * SearchService 會自動找到所有的 SearchProvider，同時去搜尋，再把結果合併。
 * 範例可以參考 SerpApiGoogleProvider 和 BraveSearchProvider。
 */
public interface SearchProvider {

    /** 來源名稱，會顯示在結果上，也可以在 ResultScorer 裡拿來判斷（例如 "google"） */
    String name();

    /** 是否啟用。通常是「有設定 API key 才啟用」，沒設定的來源會被略過 */
    boolean isEnabled();

    /**
     * 用關鍵字搜尋，回傳結果。
     * 每筆請用 SearchResult.of(title, url, snippet, name(), 名次) 建立，名次從 1 開始。
     * 失敗時直接丟出例外即可，SearchService 會把它變成警告訊息，不會影響其他來源。
     */
    List<SearchResult> search(String query) throws Exception;

    /**
     * 用指定語言搜尋。搜尋服務有語言參數的話請覆寫這個方法（範例：SerpApiGoogleProvider）；
     * 沒覆寫就忽略語言，直接呼叫 search(query)，所以舊的來源不用改也能用。
     */
    default List<SearchResult> search(String query, Language language) throws Exception {
        return search(query);
    }

    /**
     * 搜尋並一起回傳相關搜尋（Stage 4）。搜尋服務有提供相關搜尋的話請覆寫（範例：SerpApiGoogleProvider）；
     * 沒覆寫就只有結果、相關搜尋是空的，所以舊的來源不用改也能用。
     */
    default ProviderResponse searchWithRelated(String query, Language language) throws Exception {
        return ProviderResponse.of(search(query, language));
    }

    /**
     * 這次請求能不能用：使用者在網頁上輸入了這個來源的 key 也算。
     * 不支援使用者 key 的來源不用覆寫（看伺服器的設定）。
     */
    default boolean isEnabled(ApiKeys keys) {
        return isEnabled();
    }

    /**
     * 使用者有沒有在網頁上輸入這個來源的 key。
     * 使用者輸入了任何一個搜尋 key 時，只用有使用者 key 的來源（不會再用伺服器的 key）。
     */
    default boolean hasUserKey(ApiKeys keys) {
        return false;
    }

    /** 用使用者輸入的 key 搜尋（沒輸入就用伺服器的）。不支援使用者 key 的來源不用覆寫 */
    default ProviderResponse searchWithRelated(String query, Language language, ApiKeys keys) throws Exception {
        return searchWithRelated(query, language);
    }
}
