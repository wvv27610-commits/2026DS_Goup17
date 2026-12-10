package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.llm.LlmAnswer;
import com.example.dsfinal.llm.LlmClient;
import com.example.dsfinal.model.SearchResponse;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.provider.ProviderResponse;
import com.example.dsfinal.provider.SearchProvider;
import com.example.dsfinal.scoring.MyScorer;
import com.example.dsfinal.util.ApiKeys;

/**
 * 選了搜尋語言時，先用 LLM 翻譯查詢再搜尋（不連網路：假的 LLM、假的搜尋來源）。
 * 也測使用者在網頁上輸入的 key：有輸入就只用使用者的。
 */
class QueryTranslationTest {

    /** 記住收到的查詢、語言和 key */
    private static class RecordingProvider implements SearchProvider {
        final String keyName;
        final List<String> queries = new ArrayList<>();
        final List<String> languages = new ArrayList<>();
        final List<String> usedKeys = new ArrayList<>();

        RecordingProvider(String keyName) {
            this.keyName = keyName;
        }

        @Override
        public String name() {
            return keyName;
        }

        @Override
        public boolean isEnabled() {
            return true;   // 伺服器有設定 key
        }

        @Override
        public boolean hasUserKey(ApiKeys keys) {
            return keys.has(keyName);
        }

        @Override
        public List<SearchResult> search(String query) {
            return List.of();
        }

        @Override
        public ProviderResponse searchWithRelated(String query, Language language, ApiKeys keys) {
            queries.add(query);
            languages.add(language.code());
            usedKeys.add(keys.or(keyName, "server-key"));
            return ProviderResponse.of(List.of(SearchResult.of(query, "https://" + keyName + ".example/", query, keyName, 1)));
        }
    }

    /** 假的 LLM：「柴犬 掉毛」翻成日文 */
    private static class FakeTranslator implements LlmClient {
        final AtomicInteger calls = new AtomicInteger();
        final String key;

        FakeTranslator(String key) {
            this.key = key;
        }

        @Override
        public String id() {
            return "gemini";
        }

        @Override
        public String name() {
            return "Fake (" + key + ")";
        }

        @Override
        public String shortName() {
            return "Fake";
        }

        @Override
        public boolean isEnabled() {
            return !key.isEmpty();
        }

        @Override
        public LlmAnswer ask(String prompt) {
            calls.incrementAndGet();
            assertTrue(prompt.contains("to 日本語 (ja)"));
            return new LlmAnswer("Translation: \"柴犬 抜け毛\"\n(This means shedding.)", name());
        }

        @Override
        public LlmClient withKeys(ApiKeys keys) {
            return keys.has(ApiKeys.GEMINI) ? new FakeTranslator(keys.get(ApiKeys.GEMINI)) : this;
        }
    }

    private static class FakeWeb extends HtmlKeywordExtractor {
        @Override
        protected PageContent download(String url) {
            return new PageContent("柴犬", "柴犬 抜け毛 犬 ".repeat(20), List.of());
        }
    }

    private final RecordingProvider serp = new RecordingProvider(ApiKeys.SERPAPI);
    private final RecordingProvider brave = new RecordingProvider(ApiKeys.BRAVE);
    private final FakeTranslator llm = new FakeTranslator("server");
    private final SearchService service;

    QueryTranslationTest() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        ProfileRegistry profiles = new ProfileRegistry(languages);
        FakeWeb web = new FakeWeb();
        LinkTreeBuilder trees = new LinkTreeBuilder(web, 2, 30, 3, 256);
        MyScorer my = new MyScorer(web, trees, 200, 3, 2, -3, 0.5);
        QueryTranslator translator = new QueryTranslator(List.of(llm), 200, 30);
        service = new SearchService(List.of(serp, brave), Map.of("my", my), profiles, languages,
                web, trees, "my", "", "", "狗,狗狗,犬,dog,dogs", "pet-owner", 5, 2, 8, true, 200, 30, translator);
    }

    @Test
    void translatesToChosenSearchLanguage() {
        SearchResponse r = service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "ja", ApiKeys.NONE);

        assertEquals("柴犬 抜け毛", r.translatedQuery());
        assertEquals("Fake (server)", r.translatedBy());
        assertEquals("ja", r.queryLanguage());
        assertTrue(serp.queries.get(0).startsWith("柴犬 抜け毛"));   // 送出的是翻好的查詢
        assertEquals("ja", serp.languages.get(0));                   // 用日文的搜尋參數
    }

    @Test
    void autoModeDoesNotTranslate() {
        SearchResponse r = service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "", ApiKeys.NONE);

        assertNull(r.translatedQuery());
        assertEquals("zh-TW", r.queryLanguage());
        assertEquals(0, llm.calls.get());
    }

    @Test
    void sameLanguageDoesNotTranslate() {
        SearchResponse r = service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "zh-TW", ApiKeys.NONE);

        assertNull(r.translatedQuery());
        assertEquals(0, llm.calls.get());
    }

    @Test
    void translationIsCached() {
        service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "ja", ApiKeys.NONE);
        service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "ja", ApiKeys.NONE);
        assertEquals(1, llm.calls.get());
    }

    @Test
    void userKeysReplaceServerKeys() {
        ApiKeys keys = ApiKeys.of(Map.of(ApiKeys.SERPAPI, "my-serp", ApiKeys.GEMINI, "my-gemini"));
        SearchResponse r = service.search("柴犬 掉毛", "pet-owner", "my", "zh-TW", "ja", keys);

        assertEquals("Fake (my-gemini)", r.translatedBy());   // 用使用者的 LLM key 翻譯
        assertEquals(List.of("my-serp"), serp.usedKeys);       // 用使用者的搜尋 key
        assertTrue(brave.queries.isEmpty());                   // 使用者沒給 Brave key：不花伺服器的 Brave 額度
    }

    @Test
    void cleanKeepsOnlyTheQuery() {
        assertEquals("柴犬 抜け毛", QueryTranslator.clean("<think>hmm</think>\n```\nTranslation: \"柴犬 抜け毛\"\n```", "柴犬 掉毛"));
        assertEquals("\"shiba inu\" -cat", QueryTranslator.clean("\"shiba inu\" -cat", "\"柴犬\" -貓"));
        assertEquals("shiba", QueryTranslator.clean("「shiba」", "柴"));
        assertThrows(IllegalStateException.class, () -> QueryTranslator.clean("  \n ", "柴"));
    }
}
