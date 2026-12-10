package com.example.dsfinal.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.UrlChecker;
import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.llm.LlmAnswer;
import com.example.dsfinal.llm.LlmAnswerParser;
import com.example.dsfinal.llm.LlmClient;
import com.example.dsfinal.llm.LlmClients;
import com.example.dsfinal.llm.LlmItem;
import com.example.dsfinal.model.LlmCompareResponse;
import com.example.dsfinal.model.LlmCompareResponse.LlmPage;
import com.example.dsfinal.model.LlmCompareResponse.Metrics;
import com.example.dsfinal.model.LlmCompareResponse.OurPage;
import com.example.dsfinal.model.SearchResponse;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.scoring.SearchQuery;
import com.example.dsfinal.util.Parallel;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.util.TtlCache;

/**
 * Stage 6：同一個查詢，自動比較 LLM 和 Goo狗 Search 的前 10 名。
 *
 *   1. 用本站搜尋（有快取，剛搜過不會再花 API 額度）取前 10 名
 *   2. 把「複製 LLM 提示詞」同一段提示詞送給 LLM（LlmPromptBuilder），拆出它列的網頁（LlmAnswerParser）
 *   3. 實際下載 LLM 給的每個網址：打不打得開、身份關鍵字密度、有沒有出現查詢詞
 *      打不開的再用 UrlChecker 查原因：網址不存在（LLM 編的）還是網站擋程式下載
 *   4. 算兩邊的重疊：網址相同幾個、網站（網域）相同幾個
 *
 * LLM 的回答也快取（和搜尋同樣的 search.cache-minutes），重按不會再呼叫 API。
 * 支援多個 LLM（Gemini、OpenAI 相容 API…）：有設定 key 的才會出現在 /api/llm-status，用 id 選擇。
 */
@Service
public class LlmCompareService {

    static final int TOP = 10;

    private final List<LlmClient> llms;
    private final SearchService searchService;
    private final ProfileRegistry profiles;
    private final LanguageRegistry languages;
    private final HtmlKeywordExtractor pages;
    private final UrlChecker checker;
    private final TtlCache<String, LlmAnswer> answers;

    public LlmCompareService(List<LlmClient> llms, SearchService searchService, ProfileRegistry profiles,
                             LanguageRegistry languages, HtmlKeywordExtractor pages, UrlChecker checker,
                             @Value("${search.cache-size:200}") int cacheSize,
                             @Value("${search.cache-minutes:30}") int cacheMinutes) {
        // 固定順序：Gemini 先（id 照字母排）
        this.llms = llms.stream().sorted(Comparator.comparing(LlmClient::id)).toList();
        this.searchService = searchService;
        this.profiles = profiles;
        this.languages = languages;
        this.pages = pages;
        this.checker = checker;
        this.answers = new TtlCache<>(cacheSize, cacheMinutes, TimeUnit.MINUTES);
    }

    /** 前端顯示的按鈕：一個有設定 key 的 LLM 一個 */
    public record LlmInfo(String id, String name, String shortName) {
    }

    /** 有設定 key、可以用的 LLM */
    public List<LlmInfo> available() {
        return available(ApiKeys.NONE);
    }

    /** 可以用的 LLM，包含使用者在網頁上輸入 key 的（排前面，見 LlmClients） */
    public List<LlmInfo> available(ApiKeys keys) {
        return LlmClients.resolve(llms, keys).stream()
                .map(l -> new LlmInfo(l.id(), l.name(), l.shortName())).toList();
    }

    public boolean isEnabled() {
        return isEnabled(ApiKeys.NONE);
    }

    public boolean isEnabled(ApiKeys keys) {
        return !available(keys).isEmpty();
    }

    LlmClient pick(String llmId) {
        return pick(llmId, ApiKeys.NONE);
    }

    /** 用 id 找 LLM；沒給 id 就用第一個可以用的；找不到或沒設定 key 就丟例外 */
    LlmClient pick(String llmId, ApiKeys keys) {
        for (LlmClient l : LlmClients.resolve(llms, keys)) {
            if (llmId == null || llmId.isBlank() || l.id().equalsIgnoreCase(llmId.trim())) {
                return l;
            }
        }
        throw new IllegalArgumentException("沒有可以用的 LLM：" + (llmId == null ? "" : llmId)
                + "（請在網頁的「API 金鑰」輸入 key，或在 .env 設定）");
    }

    /** 用第一個可以用的 LLM 比較 */
    public LlmCompareResponse compare(String query, String profileId, String scorerId, String languageCode) {
        return compare(null, query, profileId, scorerId, languageCode);
    }

    public LlmCompareResponse compare(String llmId, String query, String profileId, String scorerId, String languageCode) {
        return compare(llmId, query, profileId, scorerId, languageCode, null, ApiKeys.NONE);
    }

    /**
     * @param searchLanguageCode 使用者選的搜尋語言（和本站搜尋一樣，前 10 名才會相同）
     * @param keys               使用者在網頁上輸入的 API key
     */
    public LlmCompareResponse compare(String llmId, String query, String profileId, String scorerId, String languageCode,
                                      String searchLanguageCode, ApiKeys keys) {
        LlmClient llm = pick(llmId, keys);
        // 1. 本站前 10 名
        SearchResponse ours = searchService.search(query, profileId, scorerId, languageCode, searchLanguageCode, keys);
        List<SearchResult> ourTop = ours.results().subList(0, Math.min(TOP, ours.results().size()));

        // 2. 問 LLM（提示詞用介面語言，和「複製 LLM 提示詞」一樣）
        Language uiLanguage = languages.get(languageCode);
        String prompt = LlmPromptBuilder.build(query, profiles.get(profileId, uiLanguage.code()), uiLanguage.code());
        String cacheKey = llm.name() + "\n" + prompt;
        LlmAnswer answer = answers.get(cacheKey);
        if (answer == null) {
            answer = llm.ask(prompt);   // 主要模型太忙時會自動改用備用模型
            answers.put(cacheKey, answer);
        }
        List<LlmItem> items = LlmAnswerParser.parse(answer.text(), TOP);

        // 3. 下載 LLM 給的網址（同時下載；計分用的身份和本站搜尋一樣，跟著查詢語言）
        Profile profile = profiles.get(profileId, searchService.queryLanguage(query, uiLanguage).code());
        SearchQuery parsedQuery = SearchQuery.parse(query);
        List<UrlChecker.Result> contents = Parallel.map(items, item -> open(item.url()));

        // 4. 比較
        Set<String> ourUrls = new HashSet<>();
        Set<String> ourSites = new HashSet<>();
        for (SearchResult r : ourTop) {
            ourUrls.add(SearchService.normalizeUrl(r.url()));
            ourSites.add(site(r.url()));
        }
        Set<String> llmUrls = new HashSet<>();
        Set<String> llmSites = new HashSet<>();

        List<LlmPage> llmPages = new ArrayList<>();
        int reachable = 0;
        int blocked = 0;
        int notFound = 0;
        int containsQuery = 0;
        double densitySum = 0;
        for (int i = 0; i < items.size(); i++) {
            LlmItem item = items.get(i);
            UrlChecker.Result result = contents.get(i);
            PageContent page = result.page();
            boolean ok = result.status() == UrlChecker.Status.OK;
            if (result.status() == UrlChecker.Status.BLOCKED) {
                blocked++;
            } else if (UrlChecker.isWrongUrl(result.status())) {
                notFound++;
            }
            double density = 0;
            boolean hasQuery = false;
            if (ok) {
                reachable++;
                density = SearchService.pageStats(page.text(), true, profile).perHundredWords();
                densitySum += density;
                hasQuery = containsAll(parsedQuery, page.title() + " " + page.text());
                if (hasQuery) {
                    containsQuery++;
                }
            }
            String url = SearchService.normalizeUrl(item.url());
            String site = site(item.url());
            llmUrls.add(url);
            llmSites.add(site);
            llmPages.add(new LlmPage(item.rank(), item.title(), item.url(), item.reason(), item.unsure(), ok,
                    result.status().code(), result.httpStatus(), ourUrls.contains(url), ourSites.contains(site), round(density), hasQuery));
        }

        List<OurPage> ourPages = new ArrayList<>();
        double ourDensitySum = 0;
        int ourDensityCount = 0;
        for (int i = 0; i < ourTop.size(); i++) {
            SearchResult r = ourTop.get(i);
            double density = 0;
            if (r.stats() != null && r.stats().fromPage()) {
                density = r.stats().perHundredWords();
                ourDensitySum += density;
                ourDensityCount++;
            }
            ourPages.add(new OurPage(i + 1, r.title(), r.url(), r.score(),
                    llmUrls.contains(SearchService.normalizeUrl(r.url())), llmSites.contains(site(r.url())), round(density)));
        }

        Set<String> sameSites = new HashSet<>(ourSites);
        sameSites.retainAll(llmSites);
        sameSites.remove("");
        Set<String> sameUrls = new HashSet<>(ourUrls);
        sameUrls.retainAll(llmUrls);

        Metrics metrics = new Metrics(items.size(), reachable, blocked, notFound, containsQuery, sameUrls.size(), sameSites.size(),
                reachable == 0 ? 0 : round(densitySum / reachable),
                ourDensityCount == 0 ? 0 : round(ourDensitySum / ourDensityCount));
        // llm 欄位寫實際回答的模型（可能是備用模型），報告才不會寫錯
        return new LlmCompareResponse(query, answer.label(), prompt, answer.text(), llmPages, ourPages, metrics);
    }

    /** 先用一般下載（有快取）；打不開再用 UrlChecker 查原因（也給慢的網站多一點時間） */
    private UrlChecker.Result open(String url) {
        PageContent page = pages.fetch(url);
        if (!page.isEmpty() && !page.text().isBlank()) {
            return new UrlChecker.Result(UrlChecker.Status.OK, 200, page);
        }
        return checker.check(url);
    }

    /** 網站 = 網域，去掉 www.（例如 https://www.dog.com/a → dog.com）；網址壞掉回傳空字串 */
    static String site(String url) {
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /** 每個查詢詞（OR 群組任一個）都有出現；排除詞不管 */
    private static boolean containsAll(SearchQuery query, String text) {
        for (List<String> group : query.groups()) {
            if (!SearchQuery.groupIn(group, text)) {
                return false;
            }
        }
        return true;
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
