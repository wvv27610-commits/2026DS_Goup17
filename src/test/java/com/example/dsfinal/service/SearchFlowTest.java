package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.Link;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.model.SearchResponse;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.provider.ProviderResponse;
import com.example.dsfinal.provider.SearchProvider;
import com.example.dsfinal.scoring.MyScorer;

/**
 * 整個搜尋流程（不連網路）：3 個假搜尋來源 → 合併重複網址 → 一個來源失敗 → 下載網頁和子網頁 → 計分排序 → 快取。
 *
 *   google：site0～site9（site9 內文幾乎沒有關鍵字），附相關搜尋
 *   brave ：www.site0、site1（和 google 重複）、site20
 *   broken：每次都失敗，錯誤訊息帶著 api_key
 * 每個假網頁下載要 150ms，每頁有 4 個同網站連結。
 */
class SearchFlowTest {

    private static final int DELAY_MS = 150;

    /** 假網站：下載要等 DELAY_MS；site9 是內容很少的網頁 */
    private static class SlowWeb extends HtmlKeywordExtractor {
        final AtomicInteger downloads = new AtomicInteger();

        SlowWeb() {
            super(4096, 60);
        }

        @Override
        protected PageContent download(String url) {
            downloads.incrementAndGet();
            try {
                Thread.sleep(DELAY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String host = url.replaceFirst("^(https://[^/]+).*", "$1");
            List<Link> links = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                links.add(new Link("柴犬飼養 " + i, host + "/p" + i));
            }
            String text = url.contains("site9.")
                    ? "柴犬。" + "今天天氣很好，我們去公園走走。".repeat(30)
                    : "柴犬 狗狗 飼料 散步 疫苗 ".repeat(40);
            return new PageContent("柴犬", text, links);
        }
    }

    private static class FakeProvider implements SearchProvider {
        final String name;
        final List<String> hosts;
        final List<String> related;
        final AtomicInteger calls = new AtomicInteger();
        String lastQuery;

        FakeProvider(String name, List<String> hosts, List<String> related) {
            this.name = name;
            this.hosts = hosts;
            this.related = related;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean isEnabled() {
            return true;
        }

        @Override
        public List<SearchResult> search(String query) {
            return searchWithRelated(query, null).results();
        }

        @Override
        public ProviderResponse searchWithRelated(String query, Language language) {
            calls.incrementAndGet();
            lastQuery = query;
            List<SearchResult> list = new ArrayList<>();
            for (int i = 0; i < hosts.size(); i++) {
                list.add(SearchResult.of("柴犬 " + hosts.get(i), "https://" + hosts.get(i) + ".example.com/",
                        "柴犬的介紹", name, i + 1));
            }
            return new ProviderResponse(list, related);
        }
    }

    private static class BrokenProvider implements SearchProvider {
        @Override
        public String name() {
            return "broken";
        }

        @Override
        public boolean isEnabled() {
            return true;
        }

        @Override
        public List<SearchResult> search(String query) {
            throw new IllegalStateException(
                    "I/O error on GET request for \"https://serpapi.com/search.json?q=x&api_key=SECRET123\": Read timed out");
        }
    }

    private final SlowWeb web = new SlowWeb();
    private final FakeProvider google = new FakeProvider("google",
            List.of("site0", "site1", "site2", "site3", "site4", "site5", "site6", "site7", "site8", "site9"),
            List.of("柴犬 價格", "柴犬 狗 飼養 個性"));
    private final FakeProvider brave = new FakeProvider("brave", List.of("www.site0", "site1", "site20"), List.of());
    private final SearchService service;

    SearchFlowTest() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        ProfileRegistry profiles = new ProfileRegistry(languages);
        LinkTreeBuilder trees = new LinkTreeBuilder(web, 2, 30, 3, 256);
        MyScorer my = new MyScorer(web, trees, 200, 3, 2, -3, 0.5);
        service = new SearchService(List.of(google, brave, new BrokenProvider()), Map.of("my", my), profiles, languages,
                web, trees, "my", "", "", "狗,狗狗,犬,dog,dogs", "pet-owner", 5, 2, 8, true, 200, 30);
    }

    private SearchResponse search() {
        return service.search("柴犬", "pet-owner", "my", "zh-TW");
    }

    @Test
    void wholeFlow() {
        long start = System.nanoTime();
        SearchResponse response = search();
        long millis = (System.nanoTime() - start) / 1_000_000;

        // 實際送出的查詢：補上身份的主題詞
        assertEquals("柴犬 飼養", google.lastQuery);

        // 合併重複網址：site0（有沒有 www 都算同一個）、site1 → 共 11 個網站
        assertEquals(11, response.results().size());
        // 搜尋引擎給的都沒被排除：候選數 = 結果數，排除清單是空的
        assertEquals(11, response.candidates());
        assertTrue(response.excluded().isEmpty(), response.excluded().toString());
        SearchResult site0 = response.results().stream().filter(r -> r.url().contains("site0.")).findFirst().orElseThrow();
        assertEquals(List.of("google", "brave"), site0.sources());

        // 一個來源失敗：其他來源照樣有結果，警告裡的 key 被遮掉
        assertEquals(1, response.warnings().size());
        String warning = response.warnings().get(0);
        assertTrue(warning.contains("api_key=***"), warning);
        assertFalse(warning.contains("SECRET123"), warning);

        // 排序：內容很少的 site9 排最後；每筆都有統計和連結樹（子網頁有計分）
        assertTrue(response.results().get(response.results().size() - 1).url().contains("site9."));
        for (SearchResult r : response.results()) {
            assertNotNull(r.stats());
            assertEquals(3, r.linkTree().getFetchedCount());
        }

        // 相關搜尋：拿掉我們加的「狗」「飼養」
        assertEquals(List.of("柴犬 價格", "柴犬 個性"), response.relatedSearches());

        // 11 個網站 × (1 頁 + 3 個子網頁) = 44 次下載，每次 150ms：一次一個要 6.6 秒，同時下載應該 1～2 秒內
        assertEquals(44, web.downloads.get());
        assertTrue(millis < 3000, "一次搜尋花了 " + millis + "ms");
    }

    @Test
    void sameQueryIsServedFromCache() {
        search();
        long start = System.nanoTime();
        SearchResponse again = search();
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(1, google.calls.get());   // 第二次沒有再呼叫搜尋 API
        assertEquals(1, brave.calls.get());
        assertEquals(44, web.downloads.get()); // 網頁也都在快取裡
        assertEquals(11, again.results().size());
        assertTrue(millis < 500, "第二次搜尋花了 " + millis + "ms");
    }

    /** 查詢有引號就回 0 筆的搜尋來源（模擬 Google 對「"壁蝨" "預防" 狗 飼養」回 0 筆） */
    private static class QuoteSensitiveProvider extends FakeProvider {
        QuoteSensitiveProvider() {
            super("google", List.of("site0", "site1"), List.of());
        }

        @Override
        public ProviderResponse searchWithRelated(String query, Language language) {
            ProviderResponse response = super.searchWithRelated(query, language);
            return query.contains("\"") ? new ProviderResponse(List.of(), List.of()) : response;
        }
    }

    private SearchService serviceWith(SearchProvider provider) throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        ProfileRegistry profiles = new ProfileRegistry(languages);
        LinkTreeBuilder trees = new LinkTreeBuilder(web, 2, 30, 3, 256);
        MyScorer my = new MyScorer(web, trees, 200, 3, 2, -3, 0.5);
        return new SearchService(List.of(provider), Map.of("my", my), profiles, languages,
                web, trees, "my", "", "", "狗,狗狗,犬,dog,dogs", "pet-owner", 5, 2, 8, true, 200, 30);
    }

    @Test
    void retriesWithoutQuotesWhenQuotedQueryFindsNothing() throws Exception {
        QuoteSensitiveProvider provider = new QuoteSensitiveProvider();
        // 「飼料 疫苗」沒有狗字 → 先搜「"飼料" "疫苗" 狗 飼養」→ 0 筆 → 拿掉引號再搜
        SearchResponse response = serviceWith(provider).search("飼料 疫苗", "pet-owner", "my", "zh-TW");

        assertEquals(2, provider.calls.get());
        assertEquals("飼料 疫苗 狗 飼養", response.searchedQuery());
        assertEquals(2, response.results().size());
    }

    @Test
    void doesNotRetryWhenQuotedQueryHasResults() throws Exception {
        FakeProvider provider = new FakeProvider("google", List.of("site0"), List.of());
        SearchResponse response = serviceWith(provider).search("飼料 疫苗", "pet-owner", "my", "zh-TW");

        assertEquals(1, provider.calls.get());
        assertEquals("\"飼料\" \"疫苗\" 狗 飼養", response.searchedQuery());
    }
}
