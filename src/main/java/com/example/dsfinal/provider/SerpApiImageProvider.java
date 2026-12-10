package com.example.dsfinal.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.model.ImageResult;

/**
 * Google 圖片搜尋，透過 SerpApi（engine=google_images），和 SerpApiGoogleProvider 用同一把 SERPAPI_KEY。
 *
 * 圖片的回傳格式跟網頁不一樣，所以不實作 SearchProvider，也不會參與網頁搜尋的合併和計分。
 * 每次搜尋用掉 1 次 SerpApi 額度。
 */
@Component
public class SerpApiImageProvider {

    private static final String URL =
            "https://serpapi.com/search.json?engine=google_images&q={q}&hl={hl}&gl={gl}&api_key={key}";

    /** 沒有結果時 SerpApi 也會放在 error 欄位（例如 "Google Images hasn't returned any results for this query."），不算錯誤 */
    private static final String NO_RESULTS_HINT = "hasn't returned any results";

    private final RestClient http = RestClient.create();
    private final String apiKey;
    private final int maxResults;

    public SerpApiImageProvider(@Value("${serpapi.key:}") String apiKey,
                                @Value("${search.image-results:40}") int maxResults) {
        this.apiKey = apiKey;
        this.maxResults = maxResults;
    }

    public boolean isEnabled() {
        return !apiKey.isBlank();
    }

    /** 使用者在網頁上輸入了 SerpApi key 也算 */
    public boolean isEnabled(ApiKeys keys) {
        return !keys.or(ApiKeys.SERPAPI, apiKey).isBlank();
    }

    /** 依語言設定 hl 和 gl（設定在 languages.json），和網頁搜尋一樣 */
    public List<ImageResult> search(String query, Language language) {
        return search(query, language, ApiKeys.NONE);
    }

    /** 使用者有輸入 key 就用他的 */
    public List<ImageResult> search(String query, Language language, ApiKeys keys) {
        Map<String, Object> body = http.get()
                .uri(URL, query, language.googleHl(), language.googleGl(), keys.or(ApiKeys.SERPAPI, apiKey))
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
        return parse(body, maxResults);
    }

    /** 把 SerpApi 的 JSON 轉成圖片結果（獨立出來方便測試）。有 error 欄位就丟例外，「沒有結果」除外。 */
    static List<ImageResult> parse(Map<String, Object> body, int maxResults) {
        List<ImageResult> results = new ArrayList<>();
        if (body == null) {
            return results;
        }

        Object error = body.get("error");
        if (error != null && !String.valueOf(error).contains(NO_RESULTS_HINT)) {
            throw new IllegalStateException(String.valueOf(error));
        }

        if (body.get("images_results") instanceof List<?> items) {
            int rank = 1;
            for (Object o : items) {
                if (results.size() >= maxResults) {
                    break;
                }
                if (!(o instanceof Map<?, ?> item)) {
                    continue;
                }
                String thumbnail = text(item.get("thumbnail"));
                String original = text(item.get("original"));
                if (thumbnail.isEmpty() && original.isEmpty()) {
                    continue;   // 沒有圖可以顯示
                }
                results.add(new ImageResult(
                        text(item.get("title")),
                        thumbnail.isEmpty() ? original : thumbnail,
                        original.isEmpty() ? thumbnail : original,
                        text(item.get("link")),
                        text(item.get("source")),
                        number(item.get("original_width")),
                        number(item.get("original_height")),
                        rank++));
            }
        }
        return results;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int number(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }
}
