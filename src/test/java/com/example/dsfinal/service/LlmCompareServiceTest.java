package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.crawler.UrlChecker;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.llm.LlmAnswer;
import com.example.dsfinal.llm.LlmClient;
import com.example.dsfinal.model.LlmCompareResponse;
import com.example.dsfinal.model.LlmCompareResponse.LlmPage;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.provider.SearchProvider;
import com.example.dsfinal.scoring.MyScorer;

/**
 * Stage 6 自動比較（不連網路）：
 *   本站：a.com、b.com、c.com（假搜尋來源）
 *   LLM ：https://www.a.com/（同網址）、https://b.com/other（同網站不同頁）、https://fake.com/（打不開，LLM 自己標不確定）、
 *         https://cat.com/（打得開，但沒有提到柴犬）、https://blocked.com/（網站擋程式，403）
 */
class LlmCompareServiceTest {

    private static class FakeWeb extends HtmlKeywordExtractor {
        @Override
        protected PageContent download(String url) {
            if (url.contains("fake.com") || url.contains("blocked.com")) {
                return PageContent.EMPTY;
            }
            if (url.contains("cat.com")) {
                return new PageContent("貓", "貓咪的日常照顧 ".repeat(20), List.of());
            }
            return new PageContent("柴犬", "柴犬 狗 飼料 散步 ".repeat(30), List.of());
        }
    }

    /** 打不開的原因：fake.com 不存在（404），blocked.com 擋程式（403） */
    private static class FakeChecker extends UrlChecker {
        @Override
        protected Result open(String url) {
            return url.contains("blocked.com") ? Result.of(Status.BLOCKED, 403) : Result.of(Status.NOT_FOUND, 404);
        }
    }

    private static class FakeProvider implements SearchProvider {
        @Override
        public String name() {
            return "google";
        }

        @Override
        public boolean isEnabled() {
            return true;
        }

        @Override
        public List<SearchResult> search(String query) {
            List<SearchResult> list = new ArrayList<>();
            for (String host : List.of("a", "b", "c")) {
                list.add(SearchResult.of("柴犬 " + host, "https://" + host + ".com/", "柴犬", "google", list.size() + 1));
            }
            return list;
        }
    }

    private static class FakeLlm implements LlmClient {
        final AtomicInteger calls = new AtomicInteger();
        String lastPrompt;

        @Override
        public String id() {
            return "fake";
        }

        @Override
        public String name() {
            return "FakeLLM";
        }

        @Override
        public String shortName() {
            return "Fake";
        }

        @Override
        public boolean isEnabled() {
            return true;
        }

        @Override
        public LlmAnswer ask(String prompt) {
            calls.incrementAndGet();
            lastPrompt = prompt;
            return new LlmAnswer("""
                    1. A 站 | https://www.a.com/ | 同一個網址
                    2. B 站其他頁 | https://b.com/other | 同網站
                    3. 不存在 | https://fake.com/ | 編的（不確定）
                    4. 貓網站 | https://cat.com/ | 不相關
                    5. 擋爬蟲 | https://blocked.com/ | 網站擋程式
                    柴犬是日本犬種。""", "FakeLLM (backup-model)");
        }
    }

    private final FakeLlm llm = new FakeLlm();
    private final LlmCompareService service;

    LlmCompareServiceTest() throws Exception {
        LanguageRegistry languages = new LanguageRegistry();
        ProfileRegistry profiles = new ProfileRegistry(languages);
        FakeWeb web = new FakeWeb();
        LinkTreeBuilder trees = new LinkTreeBuilder(web, 2, 30, 3, 256);
        MyScorer my = new MyScorer(web, trees, 200, 3, 2, -3, 0.5);
        SearchService search = new SearchService(List.of(new FakeProvider()), Map.of("my", my), profiles, languages,
                web, trees, "my", "", "", "狗,狗狗,犬,dog,dogs", "pet-owner", 5, 2, 8, true, 200, 30, null);
        service = new LlmCompareService(List.of(llm, new OffLlm()), search, profiles, languages, web,
                new FakeChecker(), 200, 30);
    }

    @Test
    void comparesBothTopLists() {
        LlmCompareResponse r = service.compare("柴犬", "pet-owner", "my", "zh-TW");

        assertEquals("FakeLLM (backup-model)", r.llm());   // 寫實際回答的模型
        assertTrue(llm.lastPrompt.contains("查詢：柴犬"));      // 和「複製 LLM 提示詞」同一段
        assertEquals(5, r.llmPages().size());
        assertEquals(3, r.ourPages().size());

        LlmPage a = r.llmPages().get(0);
        assertTrue(a.reachable() && a.sameUrl() && a.sameSite() && a.containsQuery());
        LlmPage b = r.llmPages().get(1);
        assertFalse(b.sameUrl());
        assertTrue(b.sameSite());
        LlmPage fake = r.llmPages().get(2);
        assertFalse(fake.reachable());
        assertEquals("not-found", fake.status());
        assertEquals(404, fake.httpStatus());
        assertTrue(fake.unsure());
        assertEquals(0.0, fake.keywordDensity(), 0);
        LlmPage cat = r.llmPages().get(3);
        assertTrue(cat.reachable());
        assertEquals("ok", cat.status());
        assertFalse(cat.containsQuery());
        LlmPage blocked = r.llmPages().get(4);
        assertFalse(blocked.reachable());
        assertEquals("blocked", blocked.status());

        assertEquals(5, r.metrics().llmCount());
        assertEquals(3, r.metrics().llmReachable());
        assertEquals(1, r.metrics().llmBlocked());
        assertEquals(1, r.metrics().llmNotFound());
        assertEquals(2, r.metrics().llmContainsQuery());
        assertEquals(1, r.metrics().sameUrls());
        assertEquals(2, r.metrics().sameSites());
        assertTrue(r.metrics().ourDensity() > r.metrics().llmDensity());   // 貓網站拉低了 LLM 的平均
        assertTrue(r.ourPages().get(0).sameUrl());
        assertTrue(r.ourPages().get(1).sameSite());
        assertFalse(r.ourPages().get(2).sameSite());
    }

    @Test
    void llmAnswerIsCached() {
        service.compare("柴犬", "pet-owner", "my", "zh-TW");
        service.compare("柴犬", "pet-owner", "my", "zh-TW");
        assertEquals(1, llm.calls.get());
    }

    @Test
    void siteIgnoresWwwAndPath() {
        assertEquals("a.com", LlmCompareService.site("https://www.A.com/x?y=1"));
        assertEquals("", LlmCompareService.site("not a url"));
    }

    /** 沒設定 key 的 LLM：不會出現在按鈕，也不能選 */
    private static class OffLlm implements LlmClient {
        @Override
        public String id() {
            return "aaa-off";
        }

        @Override
        public String name() {
            return "Off";
        }

        @Override
        public String shortName() {
            return "Off";
        }

        @Override
        public boolean isEnabled() {
            return false;
        }

        @Override
        public LlmAnswer ask(String prompt) {
            throw new AssertionError("不該被呼叫");
        }
    }

    @Test
    void onlyLlmsWithKeysAreListedAndChosen() {
        assertEquals(List.of(new LlmCompareService.LlmInfo("fake", "FakeLLM", "Fake")), service.available());
        assertEquals("fake", service.pick(null).id());          // 沒指定：第一個有 key 的（跳過 aaa-off）
        assertEquals("fake", service.pick("FAKE").id());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> service.pick("aaa-off"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> service.pick("nope"));
    }
}
