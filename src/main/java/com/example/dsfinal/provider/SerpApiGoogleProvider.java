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
import com.example.dsfinal.model.RelatedQuestion;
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
    private final String apiKey;
    private final int resultCount;

    public SerpApiGoogleProvider(@Value("${serpapi.key:}") String apiKey,
                                 @Value("${search.results-per-provider:10}") int resultCount) {
        this.apiKey = apiKey;
        this.resultCount = resultCount;
    }

    @Override
    public String name() {
        return "google";
    }

    @Override
    public boolean isEnabled() {
        return !apiKey.isBlank();
    }

    /** 使用者在網頁上輸入了 SerpApi key 也算 */
    @Override
    public boolean isEnabled(ApiKeys keys) {
        return !keys.or(ApiKeys.SERPAPI, apiKey).isBlank();
    }

    @Override
    public boolean hasUserKey(ApiKeys keys) {
        return keys.has(ApiKeys.SERPAPI);
    }

    @Override
    public List<SearchResult> search(String query) {
        return request(query, "zh-tw", "tw", apiKey).results();
    }

    /** 使用者有輸入 key 就用他的 */
    @Override
    public ProviderResponse searchWithRelated(String query, Language language, ApiKeys keys) {
        return request(query, language.googleHl(), language.googleGl(), keys.or(ApiKeys.SERPAPI, apiKey));
    }

    /** 依語言設定 hl（結果語言）和 gl（地區），設定在 languages.json */
    @Override
    public List<SearchResult> search(String query, Language language) {
        return searchWithRelated(query, language).results();
    }

    /** 同一次 API 呼叫，順便取出 related_searches（不會多花額度） */
    @Override
    public ProviderResponse searchWithRelated(String query, Language language) {
        return request(query, language.googleHl(), language.googleGl(), apiKey);
    }

    private ProviderResponse request(String query, String hl, String gl, String key) {
        Map<String, Object> body = http.get()
                .uri(URL, query, hl, gl, resultCount, key)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
        return parse(body, name());
    }

    /** 把 SerpApi 回傳的 JSON 轉成結果和相關搜尋（拆出來方便測試） */
    static ProviderResponse parse(Map<String, Object> body, String source) {
        List<SearchResult> results = new ArrayList<>();
        List<String> related = new ArrayList<>();
        List<RelatedQuestion> questions = new ArrayList<>();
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

        // 「其他人也問了」：[{"question": "...", "snippet": "...", "title": "...", "link": "..."}, ...]
        // AI 摘要型的沒有 snippet／link，改用 text_blocks 第一段和 references 第一筆
        if (body.get("related_questions") instanceof List<?> items) {
            for (Object o : items) {
                if (o instanceof Map<?, ?> item) {
                    String question = text(item.get("question")).trim();
                    if (question.isEmpty() || questions.stream().anyMatch(q -> q.question().equals(question))) {
                        continue;
                    }
                    String snippet = text(item.get("snippet"));
                    String title = text(item.get("title"));
                    String link = text(item.get("link"));
                    if (snippet.isEmpty() && item.get("text_blocks") instanceof List<?> blocks && !blocks.isEmpty()
                            && blocks.get(0) instanceof Map<?, ?> block) {
                        snippet = text(block.get("snippet"));
                    }
                    if (link.isEmpty() && item.get("references") instanceof List<?> refs && !refs.isEmpty()
                            && refs.get(0) instanceof Map<?, ?> ref) {
                        title = text(ref.get("title"));
                        link = text(ref.get("link"));
                    }
                    questions.add(new RelatedQuestion(question, snippet.trim(), title.trim(), link.trim()));
                }
            }
        }
        return new ProviderResponse(results, related, questions);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
