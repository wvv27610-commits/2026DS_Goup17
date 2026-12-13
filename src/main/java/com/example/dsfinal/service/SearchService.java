package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.model.PageStats;
import com.example.dsfinal.model.RelatedKeyword;
import com.example.dsfinal.model.RelatedQuestion;
import com.example.dsfinal.model.ScorerInfo;
import com.example.dsfinal.model.ExcludedResult;
import com.example.dsfinal.model.SearchResponse;
import com.example.dsfinal.model.SearchResult;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.provider.ProviderResponse;
import com.example.dsfinal.provider.SearchProvider;
import com.example.dsfinal.scoring.KeywordMatcher;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.util.Parallel;
import com.example.dsfinal.util.Secrets;
import com.example.dsfinal.util.TtlCache;
import com.example.dsfinal.scoring.Rejection;
import com.example.dsfinal.scoring.ResultScorer;
import com.example.dsfinal.scoring.ScoringContext;
import com.example.dsfinal.scoring.SearchQuery;

/**
 * 搜尋流程：
 *   0. 偵測查詢是用哪個語言寫的（泰文、俄文…），用那個語言搜尋、補那個語言的「狗」、用那個語言的身份關鍵字
 *   1. 組出實際要搜尋的字串（加上前後綴；依查詢內容自動補「狗」，見 QueryExpander）
 *   2. 同時向所有已啟用的 SearchProvider 搜尋（帶上語言參數）
 *   3. 同一個網址出現在多個來源就合併成一筆
 *   4. 用使用者選的計分算法、依身份計分（Exact 不符合的排除）
 *   5. 排序：分數高的先 → 查詢詞出現在標題的先 → 原始名次好的先
 *   6. 相關搜尋（搜尋引擎給的）和相關關鍵字（從前幾名內文挖的），見 Stage 4
 */
@Service
public class SearchService {

    private final List<SearchProvider> providers;
    private final Map<String, ResultScorer> scorers;
    private final String defaultScorerId;
    private final ProfileRegistry profiles;
    private final LanguageRegistry languages;
    private final HtmlKeywordExtractor pageFetcher;
    private final LinkTreeBuilder linkTrees;
    private final String globalPrefix;
    private final String globalSuffix;
    private final Set<String> autoDogWords;
    private final String dogDictionaryProfile;
    private final int relatedPages;
    private final int relatedMinPages;
    private final int relatedLimit;
    private final boolean detectQueryLanguage;
    /** 搜尋來源的回傳：key = 來源 + 語言 + 實際查詢（同一個查詢 search.cache-minutes 分鐘內不重新呼叫 API） */
    private final TtlCache<String, ProviderResponse> providerCache;
    /** 把查詢翻成使用者選的搜尋語言（可能是 null：測試或沒有 LLM 時） */
    private final QueryTranslator translator;

    public SearchService(List<SearchProvider> providers,
                         Map<String, ResultScorer> scorers,
                         ProfileRegistry profiles,
                         LanguageRegistry languages,
                         HtmlKeywordExtractor pageFetcher,
                         LinkTreeBuilder linkTrees,
                         @Value("${search.scorer:my}") String scorerName,
                         @Value("${search.query-prefix:}") String globalPrefix,
                         @Value("${search.query-suffix:}") String globalSuffix,
                         @Value("${search.auto-dog-words:狗,狗狗,犬,dog,dogs}") String autoDogWords,
                         @Value("${search.dog-dictionary-profile:pet-owner}") String dogDictionaryProfile,
                         @Value("${search.related.pages:5}") int relatedPages,
                         @Value("${search.related.min-pages:2}") int relatedMinPages,
                         @Value("${search.related.limit:8}") int relatedLimit,
                         @Value("${search.detect-query-language:true}") boolean detectQueryLanguage,
                         @Value("${search.cache-size:200}") int cacheSize,
                         @Value("${search.cache-minutes:30}") int cacheMinutes) {
        this(providers, scorers, profiles, languages, pageFetcher, linkTrees, scorerName, globalPrefix, globalSuffix,
                autoDogWords, dogDictionaryProfile, relatedPages, relatedMinPages, relatedLimit, detectQueryLanguage,
                cacheSize, cacheMinutes, null);
    }

    /** translator 是 null 時不能翻譯（選了搜尋語言也只會用那個語言的參數搜原文） */
    @Autowired
    public SearchService(List<SearchProvider> providers,
                         Map<String, ResultScorer> scorers,
                         ProfileRegistry profiles,
                         LanguageRegistry languages,
                         HtmlKeywordExtractor pageFetcher,
                         LinkTreeBuilder linkTrees,
                         @Value("${search.scorer:my}") String scorerName,
                         @Value("${search.query-prefix:}") String globalPrefix,
                         @Value("${search.query-suffix:}") String globalSuffix,
                         @Value("${search.auto-dog-words:狗,狗狗,犬,dog,dogs}") String autoDogWords,
                         @Value("${search.dog-dictionary-profile:pet-owner}") String dogDictionaryProfile,
                         @Value("${search.related.pages:5}") int relatedPages,
                         @Value("${search.related.min-pages:2}") int relatedMinPages,
                         @Value("${search.related.limit:8}") int relatedLimit,
                         @Value("${search.detect-query-language:true}") boolean detectQueryLanguage,
                         @Value("${search.cache-size:200}") int cacheSize,
                         @Value("${search.cache-minutes:30}") int cacheMinutes,
                         QueryTranslator translator) {
        this.translator = translator;
        this.providers = providers;
        this.profiles = profiles;
        this.languages = languages;
        this.pageFetcher = pageFetcher;
        this.linkTrees = linkTrees;
        this.globalPrefix = globalPrefix.trim();
        this.globalSuffix = globalSuffix.trim();
        this.dogDictionaryProfile = dogDictionaryProfile.trim();
        this.relatedPages = relatedPages;
        this.relatedMinPages = relatedMinPages;
        this.relatedLimit = relatedLimit;
        this.detectQueryLanguage = detectQueryLanguage;
        this.providerCache = new TtlCache<>(cacheSize, cacheMinutes, TimeUnit.MINUTES);
        this.autoDogWords = new HashSet<>();
        for (String word : autoDogWords.split(",")) {
            if (!word.isBlank()) {
                this.autoDogWords.add(word.trim().toLowerCase(Locale.ROOT));
            }
        }
        // 每個語言的狗字（languages.json 的 dogWords）也是通用狗字：泰文查詢已經有「สุนัข」就不再補
        for (Language language : languages.all()) {
            for (String word : language.dogWords()) {
                this.autoDogWords.add(word.toLowerCase(Locale.ROOT));
            }
        }

        if (!scorers.containsKey(scorerName)) {
            throw new IllegalStateException("search.scorer=" + scorerName + " 找不到，可用的有：" + scorers.keySet());
        }
        this.scorers = new LinkedHashMap<>(scorers);
        this.defaultScorerId = scorerName;
    }

    /** 所有計分算法（預設的排第一個），給前端產生選單 */
    public List<ScorerInfo> scorers() {
        List<ScorerInfo> list = new ArrayList<>();
        for (Map.Entry<String, ResultScorer> entry : scorers.entrySet()) {
            String id = entry.getKey();
            ResultScorer s = entry.getValue();
            ScorerInfo info = new ScorerInfo(id, s.displayName(), s.description(), id.equals(defaultScorerId));
            if (info.isDefault()) {
                list.add(0, info);
            } else {
                list.add(info);
            }
        }
        return list;
    }

    /** 用預設語言搜尋（舊的呼叫方式） */
    public SearchResponse search(String query, String profileId, String scorerId) {
        return search(query, profileId, scorerId, null);
    }

    /**
     * @param profileId    身份 id；沒給或找不到就用 profiles.json 的第一個
     * @param scorerId     計分算法的 id（@Component 的名字）；沒給或找不到就用 search.scorer 設定的預設算法
     * @param languageCode 介面語言代碼（例如 zh-TW、en）；沒給或找不到就用 languages.json 的預設語言。
     *                     實際搜尋用的語言看查詢本身（見 queryLanguage），偵測不出來才用這個
     */
    public SearchResponse search(String query, String profileId, String scorerId, String languageCode) {
        return search(query, profileId, scorerId, languageCode, null, ApiKeys.NONE);
    }

    /**
     * @param searchLanguageCode 使用者選的搜尋語言；空的 = 自動（看查詢本身）。
     *                           和查詢的語言不同時，先用 LLM 把查詢翻成這個語言再搜尋
     * @param keys               使用者在網頁上輸入的 API key（沒輸入的用伺服器設定的）
     */
    public SearchResponse search(String query, String profileId, String scorerId, String languageCode,
                                 String searchLanguageCode, ApiKeys keys) {
        Language uiLanguage = languages.get(languageCode);
        String usedScorerId = (scorerId != null && scorers.containsKey(scorerId)) ? scorerId : defaultScorerId;
        ResultScorer scorer = scorers.get(usedScorerId);

        if (query == null || query.isBlank()) {
            Profile profile = profiles.get(profileId, queryLanguage(query, uiLanguage).code());
            return new SearchResponse(List.of(), List.of(), "", usedScorerId, profile.id(), uiLanguage.code());
        }
        List<String> warnings = new ArrayList<>();
        PreparedQuery prepared = prepare(query, uiLanguage, searchLanguageCode, keys, warnings);
        Language language = prepared.language();
        Profile profile = profiles.get(profileId, language.code());
        String userQuery = prepared.query();
        SearchQuery parsedQuery = SearchQuery.parse(userQuery);
        ScoringContext ctx = new ScoringContext(parsedQuery, profile);

        // 1. 實際送出的查詢會加上前後綴、自動補「狗」；計分只看使用者輸入的部分
        String searchedQuery = buildSearchedQuery(userQuery, profile, language);

        // 2 + 3. 所有來源同時搜尋，並合併重複網址
        List<String> engineRelated = new ArrayList<>();
        List<RelatedQuestion> questions = new ArrayList<>();
        List<SearchResult> merged = searchAllProviders(searchedQuery, language, keys, warnings, engineRelated, questions);

        // 自動加的引號讓搜尋引擎 0 筆（例如「"壁蝨" "預防" 狗 飼養」，不加引號有 8 筆）→ 拿掉引號再搜一次。
        // 有來源失敗時不重試（重試也會失敗，只會多用一次額度）。
        if (merged.isEmpty() && warnings.isEmpty()) {
            String unquoted = buildSearchedQuery(userQuery, profile, language, false);
            if (!unquoted.equals(searchedQuery)) {
                searchedQuery = unquoted;
                engineRelated.clear();
                questions.clear();
                merged = searchAllProviders(searchedQuery, language, keys, warnings, engineRelated, questions);
            }
        }

        // 4 + 5. 計分、排序（順便算每筆的字數、關鍵字次數）；被排除的記下原因給使用者看
        List<ExcludedResult> excluded = new ArrayList<>();
        List<SearchResult> results = scoreAndFilter(merged, ctx, scorer, excluded);
        results.sort(rankingOrder(parsedQuery));

        // 6. 相關搜尋、相關關鍵字
        List<String> relatedSearches = RelatedSearchCleaner.clean(
                engineRelated, userQuery, addedWords(profile), relatedLimit);
        List<RelatedKeyword> relatedKeywords = RelatedKeywordMiner.mine(
                topTexts(results), profile, parsedQuery, autoDogWords, relatedMinPages, relatedLimit);

        return new SearchResponse(results, warnings, searchedQuery, usedScorerId, profile.id(), uiLanguage.code(),
                relatedSearches, relatedKeywords, language.code(), language.label(),
                prepared.translatedBy() == null ? null : userQuery, prepared.translatedBy(),
                merged.size(), excluded, List.copyOf(questions.subList(0, Math.min(relatedLimit, questions.size()))));
    }

    /** 查詢用的語言：開啟偵測（search.detect-query-language）時看查詢本身，否則用介面語言 */
    Language queryLanguage(String query, Language uiLanguage) {
        return detectQueryLanguage ? languages.detectQueryLanguage(query, uiLanguage) : uiLanguage;
    }

    /**
     * 實際要搜尋的查詢和語言。
     *
     * @param query        使用者輸入的（選了搜尋語言時可能是翻譯後的）
     * @param language     搜尋用的語言（搜尋引擎參數、補的「狗」、身份關鍵字都跟著它）
     * @param translatedBy 翻譯用的 LLM；沒翻譯是 null
     */
    public record PreparedQuery(String query, Language language, String translatedBy) {
    }

    /**
     * 決定搜尋語言，必要時翻譯查詢：
     *   - 沒選搜尋語言（自動）：看查詢本身是什麼語言（原本的做法）
     *   - 選了，而且和查詢的語言一樣：不翻譯，用那個語言搜
     *   - 選了，和查詢的語言不一樣：用 LLM 翻成那個語言再搜；翻譯失敗就加一則警告，用原文、原本的語言搜
     */
    public PreparedQuery prepare(String query, Language uiLanguage, String searchLanguageCode, ApiKeys keys,
                                 List<String> warnings) {
        String original = query.trim();
        Language detected = queryLanguage(original, uiLanguage);
        Language target = searchLanguageCode == null || searchLanguageCode.isBlank()
                ? null : languages.find(searchLanguageCode);
        if (target == null) {
            return new PreparedQuery(original, detected, null);
        }
        // 查詢本身已經是這個語言，或沒有字母可以翻（只有數字、符號）：直接用目標語言搜
        Language written = languages.detectQueryLanguage(original, target);
        if (written.code().equals(target.code())) {
            return new PreparedQuery(original, target, null);
        }
        if (translator == null) {
            warnings.add("沒有翻譯功能，用原文搜尋");
            return new PreparedQuery(original, detected, null);
        }
        try {
            QueryTranslator.Translation translation = translator.translate(original, written, target, keys);
            return new PreparedQuery(translation.text(), target, translation.by());
        } catch (RuntimeException e) {
            warnings.add(Secrets.mask(e.getMessage()) + "（改用原文搜尋）");
            return new PreparedQuery(original, detected, null);
        }
    }


    // ===== 1. 組查詢字串 =====

    /** 全域前綴 + （身份前綴 + 使用者輸入 + 身份後綴，經 QueryExpander 調整）+ 全域後綴（空的部分略過） */
    String buildSearchedQuery(String userQuery, Profile profile, Language language) {
        return buildSearchedQuery(userQuery, profile, language, true);
    }

    /** quote = false：不幫查詢詞加引號（加了引號 0 筆時重試用） */
    String buildSearchedQuery(String userQuery, Profile profile, Language language, boolean quote) {
        String expanded = QueryExpander.expand(userQuery, profile, autoDogWords, dogWords(language), quote);
        List<String> parts = new ArrayList<>();
        for (String part : List.of(globalPrefix, expanded, globalSuffix)) {
            if (!part.isBlank()) {
                parts.add(part.trim());
            }
        }
        return String.join(" ", parts);
    }

    /**
     * 狗狗相關關鍵字（提案第 2 節：一般稱呼、犬種）= 通用狗字 + 狗狗字典身份（預設「寵物主人」）裡權重 ≥ 2 的詞。
     * 固定用同一個身份當字典，不跟著使用者選的身份變，避免「嘔吐」這種健康主題詞被當成狗字。
     */
    private Set<String> dogWords(Language language) {
        Set<String> words = new HashSet<>(autoDogWords);
        words.addAll(language.dogWords());
        for (Map.Entry<String, Double> entry : profiles.get(dogDictionaryProfile, language.code()).keywords().entrySet()) {
            if (entry.getValue() >= 2) {
                words.add(entry.getKey());
            }
        }
        return words;
    }

    // ===== 2 + 3. 搜尋並合併 =====

    /**
     * 所有啟用的來源同時搜尋。
     * 單一來源失敗只會加一則警告；全部失敗才丟出例外。
     */
    private List<SearchResult> searchAllProviders(String searchedQuery, Language language, ApiKeys keys,
                                                  List<String> warnings, List<String> related,
                                                  List<RelatedQuestion> questions) {
        ApiKeys k = keys == null ? ApiKeys.NONE : keys;
        // 使用者輸入了自己的搜尋 key：只用他有 key 的來源（不再花伺服器的額度，見 SearchProvider.hasUserKey）
        List<SearchProvider> enabled = providers.stream()
                .filter(p -> k.hasSearchKey() ? p.hasUserKey(k) : p.isEnabled(k)).toList();
        if (enabled.isEmpty()) {
            throw new IllegalStateException("沒有可用的搜尋來源：請在網頁的「API 金鑰」輸入 SerpApi、Brave 或 Tavily 的 key"
                    + "（或在伺服器設定 SERPAPI_KEY、BRAVE_API_KEY、TAVILY_API_KEY，見 .env.example）");
        }

        List<CompletableFuture<ProviderResponse>> tasks = new ArrayList<>();
        for (SearchProvider provider : enabled) {
            tasks.add(CompletableFuture.supplyAsync(() -> searchOne(provider, searchedQuery, language, k), Parallel.EXECUTOR));
        }

        Map<String, SearchResult> byUrl = new LinkedHashMap<>();
        for (int i = 0; i < tasks.size(); i++) {
            try {
                ProviderResponse response = tasks.get(i).join();
                for (SearchResult r : response.results()) {
                    byUrl.merge(normalizeUrl(r.url()), r, SearchService::combine);
                }
                related.addAll(response.relatedSearches());
                for (RelatedQuestion q : response.relatedQuestions()) {
                    if (questions.stream().noneMatch(existing -> existing.question().equals(q.question()))) {
                        questions.add(q);
                    }
                }
            } catch (Exception e) {
                warnings.add(errorMessage(e, enabled.get(i)));
            }
        }

        if (byUrl.isEmpty() && warnings.size() == enabled.size()) {
            throw new IllegalStateException(String.join("；", warnings));
        }
        return new ArrayList<>(byUrl.values());
    }

    /** 呼叫一個搜尋來源；快取裡有（search.cache-minutes 分鐘內搜過）就直接用，失敗的不放進快取 */
    private ProviderResponse searchOne(SearchProvider provider, String query, Language language, ApiKeys keys) {
        String key = provider.name() + "\n" + language.code() + "\n" + query;
        ProviderResponse cached = providerCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            ProviderResponse response = provider.searchWithRelated(query, language, keys);
            providerCache.put(key, response);
            return response;
        } catch (Exception e) {
            throw new RuntimeException(provider.name() + "：" + e.getMessage(), e);
        }
    }

    /** 顯示在網頁上的錯誤訊息：遮掉網址裡的 API key */
    private static String errorMessage(Exception e, SearchProvider provider) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        return cause.getMessage() != null ? Secrets.mask(cause.getMessage()) : provider.name() + " 搜尋失敗";
    }

    /** 兩個來源有同一個網址：保留先拿到的標題，摘要取比較長的，來源合併，名次取比較好的 */
    private static SearchResult combine(SearchResult a, SearchResult b) {
        List<String> sources = new ArrayList<>(a.sources());
        for (String source : b.sources()) {
            if (!sources.contains(source)) {
                sources.add(source);
            }
        }
        String longerSnippet = b.snippet().length() > a.snippet().length() ? b.snippet() : a.snippet();
        int bestRank = Math.min(a.rank(), b.rank());
        String thumbnail = a.thumbnail().isEmpty() ? b.thumbnail() : a.thumbnail();
        return new SearchResult(a.title(), a.url(), longerSnippet, sources, bestRank, 0, null, thumbnail, null);
    }

    /** 比對用：忽略 http/https、www、結尾的 /（LlmCompareService 也用） */
    static String normalizeUrl(String url) {
        return url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("/$", "").toLowerCase();
    }

    // ===== 4 + 5. 計分與排序 =====

    private List<SearchResult> scoreAndFilter(List<SearchResult> results, ScoringContext ctx, ResultScorer scorer,
                                              List<ExcludedResult> excluded) {
        // 計分要用到網頁內容：先「同時」把所有網頁下載好（virtual threads，見 util/Parallel）
        Parallel.forEach(results, r -> pageFetcher.fetch(r.url()));

        // 每筆結果也「同時」計分（建連結樹要下載子網頁，一筆一筆等會很慢）。
        // 例如查詢詞沒出現 → rejectReason 回傳 Rejection → 排除（記到 excluded，最後顯示在結果下面）。
        // 計分算法有建連結樹的話，把樹附在結果上給前端顯示。
        List<Optional<Rejection>> rejections = Parallel.map(results,
                r -> Optional.ofNullable(scorer.rejectReason(ctx, r)));
        List<SearchResult> kept = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            SearchResult r = results.get(i);
            Optional<Rejection> rejection = rejections.get(i);
            if (rejection.isEmpty()) {
                kept.add(r);
            } else {
                excluded.add(new ExcludedResult(r.title(), r.url(), r.rank(),
                        rejection.get().reason(), rejection.get().words()));
            }
        }
        excluded.sort(java.util.Comparator.comparingInt(ExcludedResult::rank));
        return new ArrayList<>(Parallel.map(kept, r -> r.withScore(scorer.score(ctx, r))
                .withLinkTree(linkTrees.cached(r.url(), ctx.profile()))
                .withStats(stats(r, ctx.profile()))));
    }

    /** 每筆結果的字數和關鍵字次數（網頁已經在快取裡，不會再下載） */
    private PageStats stats(SearchResult r, Profile profile) {
        PageContent page = pageFetcher.fetch(r.url());
        boolean fromPage = !page.text().isEmpty();
        return pageStats(fromPage ? page.text() : r.snippet(), fromPage, profile);
    }

    /**
     * 字數 T（同 MyScorer 的算法）和正權重關鍵字出現的總次數。
     * 字典包含所有關鍵字和排除詞，最長匹配才不會把「熱狗」算成「狗」。
     */
    static PageStats pageStats(String text, boolean fromPage, Profile profile) {
        Set<String> dictionary = new HashSet<>(profile.keywords().keySet());
        dictionary.addAll(profile.stopwords());
        int keywords = 0;
        for (Map.Entry<String, Integer> e : KeywordMatcher.count(text, dictionary).entrySet()) {
            Double weight = profile.keywords().get(e.getKey());
            if (weight != null && weight > 0) {
                keywords += e.getValue();
            }
        }
        return new PageStats(KeywordMatcher.textLength(text), keywords, fromPage);
    }

    // ===== 6. 相關搜尋、相關關鍵字 =====

    /** 排序後前 relatedPages 筆的內文（下載失敗的用摘要） */
    private List<String> topTexts(List<SearchResult> results) {
        List<String> texts = new ArrayList<>();
        for (SearchResult r : results.subList(0, Math.min(relatedPages, results.size()))) {
            String text = pageFetcher.fetch(r.url()).text();
            texts.add(text.isEmpty() ? r.snippet() : text);
        }
        return texts;
    }

    /** 我們自動加上的字：全域前後綴、身份前後綴、通用狗字（相關搜尋要把它們拿掉） */
    private Set<String> addedWords(Profile profile) {
        Set<String> words = new HashSet<>(autoDogWords);
        for (String part : List.of(globalPrefix, globalSuffix, profile.queryPrefix(), profile.querySuffix())) {
            for (String token : part.trim().split("\\s+")) {
                if (!token.isBlank()) {
                    words.add(token);
                }
            }
        }
        return words;
    }

    /**
     * 排序（提案第 2 節第五點）：分數高的先；同分時，查詢詞出現在標題的先；再同分就照搜尋引擎的原始名次。
     */
    static Comparator<SearchResult> rankingOrder(SearchQuery query) {
        Comparator<SearchResult> byScore = Comparator.comparingDouble(SearchResult::score).reversed();
        Comparator<SearchResult> byTitleMatch = Comparator.comparing((SearchResult r) -> !query.anyIn(r.title()));
        Comparator<SearchResult> byOriginalRank = Comparator.comparingInt(SearchResult::rank);
        return byScore.thenComparing(byTitleMatch).thenComparing(byOriginalRank);
    }
}
