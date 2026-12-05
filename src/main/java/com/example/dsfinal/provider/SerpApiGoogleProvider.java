package com.example.dsfinal.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.dsfinal.util.KeyPool;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.model.SearchResult;

/**
 * Google 搜尋結果，透過 SerpApi（https://serpapi.com）取得。
 *
 * 直接用 HTTP 呼叫 SerpApi，它會回傳 Google 結果的 JSON。
 * 到 serpapi.com 註冊拿 API key（有免費額度），設定到環境變數 SERPAPI_KEY 或 .env 檔即可。
 */
@Component
public class SerpApiGoogleProvider implements SearchProvider {

    private static final String URL =
            "https://serpapi.com/search.json?engine=google&q={q}&hl={hl}&gl={gl}&num={num}&api_key={key}";

    /** 沒有結果時 SerpApi 也會放在 error 欄位，這種情況不算錯誤 */
    private static final String NO_RESULTS_MESSAGE = "Google hasn't returned any results for this query.";

    private final RestClient http = RestClient.create();
    private final KeyPool keys;
    private final int resultCount;

    /** @param apiKey 一把或多把 key（逗號隔開，組員的額度合起來輪流用，見 KeyPool） */
    public SerpApiGoogleProvider(@Value("${serpapi.key:}") String apiKey,
                                 @Value("${search.results-per-provider:10}") int resultCount) {
        this.keys = new KeyPool(apiKey);
        this.resultCount = resultCount;
    }

    @Override
    public String name() {
        return "google";
    }

    @Override
    public boolean isEnabled() {
        return !keys.isEmpty();
    }

    @Override
    public List<SearchResult> search(String query) {
        return request(query, "zh-tw", "tw").results();
    }

    /** 依語言設定 hl（結果語言）和 gl（地區），設定在 languages.json */
    @Override
    public List<SearchResult> search(String query, Language language) {
        return searchWithRelated(query, language).results();
    }

    /** 同一次 API 呼叫，順便取出 related_searches（不會多花額度） */
    @Override
    public ProviderResponse searchWithRelated(String query, Language language) {
        return request(query, language.googleHl(), language.googleGl());
    }

    private ProviderResponse request(String query, String hl, String gl) {
        return keys.withKey(key -> {
            Map<String, Object> body = http.get()
                    .uri(URL, query, hl, gl, resultCount, key)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
            return parse(body, name());   // 額度用完時 SerpApi 也可能回 200 + error，在這裡丟例外才會換下一把
        });
    }

    /** 把 SerpApi 回傳的 JSON 轉成結果和相關搜尋（拆出來方便測試） */
    static ProviderResponse parse(Map<String, Object> body, String source) {
        List<SearchResult> results = new ArrayList<>();
        List<String> related = new ArrayList<>();
        if (body == null) {
            return new ProviderResponse(results, related);
        }

        Object error = body.get("error");
        if (error != null && !NO_RESULTS_MESSAGE.equals(error)) {
            throw new IllegalStateException(String.valueOf(error));
        }

        if (body.get("organic_results") instanceof List<?> items) {
            int rank = 1;
            for (Object o : items) {
                if (o instanceof Map<?, ?> item && item.get("link") != null) {
                    results.add(SearchResult.of(
                            text(item.get("title")),
                            text(item.get("link")),
                            text(item.get("snippet")),
                            source,
                            rank++,
                            text(item.get("thumbnail"))));   // 有些結果 SerpApi 會附縮圖，沒有就是空字串
                }
            }
        }

        // Google 頁面最下方的「相關搜尋」：[{"query": "...", "link": "..."}, ...]
        if (body.get("related_searches") instanceof List<?> items) {
            for (Object o : items) {
                if (o instanceof Map<?, ?> item) {
                    String q = text(item.get("query")).trim();
                    if (!q.isEmpty() && !related.contains(q)) {
                        related.add(q);
                    }
                }
            }
        }
        return new ProviderResponse(results, related);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
