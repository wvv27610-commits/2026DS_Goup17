package com.example.dsfinal.controller;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.language.LanguageRegistry;
import com.example.dsfinal.model.ScorerInfo;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.profile.ProfileGroup;
import com.example.dsfinal.profile.ProfileRegistry;
import com.example.dsfinal.service.ImageSearchService;
import com.example.dsfinal.service.LlmCompareService;
import com.example.dsfinal.service.LlmPromptBuilder;
import com.example.dsfinal.service.RateLimitService;
import com.example.dsfinal.service.RateLimitService.Kind;
import com.example.dsfinal.service.RateLimitService.Rejection;
import com.example.dsfinal.util.Secrets;
import com.example.dsfinal.service.SearchService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 後端 API：
 *   GET /api/languages                     → 介面語言和預設語言（前端用來產生語言選單；只用來搜尋的語言不列）
 *   GET /api/profiles?lang=語言            → 所有身份，名稱和關鍵字換成該語言（前端用來產生切換按鈕）
 *   GET /api/groups?lang=語言              → 身份的分組（前端用來把按鈕分區顯示）
 *   GET /api/scorers                       → 所有計分算法（前端用來產生選單，預設的排第一個）
 *   GET /api/search?q=關鍵字&profile=身份id&scorer=算法id&lang=語言
 *                                          → {"results": [...], "warnings": [...], "searchedQuery": "...",
 *                                             "scorer": "...", "profile": "...", "language": "..."}
 *                                            全部來源都失敗時回傳 {"error": "原因"}
 *   GET /api/images?q=關鍵字&profile=身份id&lang=語言
 *                                          → {"results": [{"title", "thumbnail", "original", "pageUrl", "source",
 *                                             "width", "height", "rank"}, ...], "searchedQuery": "...", ...}
 *                                            沒設定 SERPAPI_KEY 回傳 503，搜尋失敗回傳 502，都是 {"error": "原因"}
 *   GET /api/llm-prompt?q=關鍵字&profile=身份id&lang=語言
 *                                          → {"prompt": "...", "profile": "...", "language": "..."}
 *                                            Stage 6：貼到 LLM 的提示詞，用來和我們的結果比較；q 是空的回傳 400
 *   GET /api/llm-status                     → {"enabled": true/false, "llms": [{"id", "name", "shortName"}, ...]}
 *                                            有設定 key 的 LLM（Gemini、OpenAI 相容 API），一個一個按鈕
 *   GET /api/llm-compare?llm=&q=&profile=&scorer=&lang=
 *                                          → LlmCompareResponse：自動問 LLM，和本站前 10 名比較
 *                                            llm 是 id（gemini、openai-compatible），沒給就用第一個
 *                                            沒有任何 LLM key 回傳 503，失敗回傳 502
 *
 * 放上網路後（Stage 5）搜尋、圖片、LLM 比較有次數限制（RateLimitService）：太頻繁回傳 429 {"error": "原因"}，
 * 標頭 Retry-After 是要等幾秒。
 */
@RestController
public class SearchController {

    /** 查詢最多幾個字（太長的查詢搜尋服務也會拒絕，先擋下來） */
    static final int MAX_QUERY_LENGTH = 200;

    private final SearchService searchService;
    private final ImageSearchService imageSearchService;
    private final LlmCompareService llmCompareService;
    private final ProfileRegistry profiles;
    private final LanguageRegistry languages;
    private final RateLimitService rateLimits;

    public SearchController(SearchService searchService, ImageSearchService imageSearchService,
                            LlmCompareService llmCompareService,
                            ProfileRegistry profiles, LanguageRegistry languages, RateLimitService rateLimits) {
        this.searchService = searchService;
        this.imageSearchService = imageSearchService;
        this.llmCompareService = llmCompareService;
        this.profiles = profiles;
        this.languages = languages;
        this.rateLimits = rateLimits;
    }

    /** 檢查次數限制：超過就回傳 429 的回應，沒超過回傳 null */
    private ResponseEntity<?> tooManyRequests(Kind kind, HttpServletRequest request) {
        String client = RateLimitService.clientIp(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        Optional<Rejection> rejection = rateLimits.check(kind, client);
        if (rejection.isEmpty()) {
            return null;
        }
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(rejection.get().retryAfterSeconds()))
                .body(Map.of("error", rejection.get().message()));
    }

    /** {"default": "zh-TW", "languages": [{"code": "zh-TW", "label": "繁體中文", ...}, ...]} */
    @GetMapping("/api/languages")
    public Map<String, Object> languages() {
        return Map.of(
                "default", languages.defaultLanguage().code(),
                "languages", languages.uiLanguages());
    }

    @GetMapping("/api/profiles")
    public List<Profile> profiles(@RequestParam(name = "lang", required = false) String languageCode) {
        Language language = languages.get(languageCode);
        return profiles.all(language.code());
    }

    @GetMapping("/api/groups")
    public List<ProfileGroup> groups(@RequestParam(name = "lang", required = false) String languageCode) {
        return profiles.groups(languageCode);
    }

    @GetMapping("/api/scorers")
    public List<ScorerInfo> scorers() {
        return searchService.scorers();
    }

    @GetMapping("/api/search")
    public ResponseEntity<?> search(@RequestParam(name = "q", defaultValue = "") String query,
                                    @RequestParam(name = "profile", required = false) String profileId,
                                    @RequestParam(name = "scorer", required = false) String scorerId,
                                    @RequestParam(name = "lang", required = false) String languageCode,
                                    HttpServletRequest request) {
        if (query.length() > MAX_QUERY_LENGTH) {
            return ResponseEntity.badRequest().body(Map.of("error", "查詢太長（最多 " + MAX_QUERY_LENGTH + " 個字）"));
        }
        ResponseEntity<?> limited = query.isBlank() ? null : tooManyRequests(Kind.SEARCH, request);
        if (limited != null) {
            return limited;
        }
        try {
            return ResponseEntity.ok(searchService.search(query, profileId, scorerId, languageCode));
        } catch (Exception e) {
            // 連線失敗的訊息裡可能帶著網址（含 api_key），回給瀏覽器前先遮掉
            Map<String, String> error = Map.of("error", Secrets.mask(String.valueOf(e.getMessage())));
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(error);
        }
    }

    @GetMapping("/api/images")
    public ResponseEntity<?> images(@RequestParam(name = "q", defaultValue = "") String query,
                                    @RequestParam(name = "profile", required = false) String profileId,
                                    @RequestParam(name = "lang", required = false) String languageCode,
                                    HttpServletRequest request) {
        if (query.length() > MAX_QUERY_LENGTH) {
            return ResponseEntity.badRequest().body(Map.of("error", "查詢太長（最多 " + MAX_QUERY_LENGTH + " 個字）"));
        }
        if (!imageSearchService.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "圖片搜尋需要 SERPAPI_KEY（見 .env.example）"));
        }
        ResponseEntity<?> limited = query.isBlank() ? null : tooManyRequests(Kind.SEARCH, request);
        if (limited != null) {
            return limited;
        }
        try {
            return ResponseEntity.ok(imageSearchService.search(query, profileId, languageCode));
        } catch (Exception e) {
            // 連線失敗的訊息裡可能帶著網址（含 api_key），回給瀏覽器前先遮掉
            String message = Secrets.mask(String.valueOf(e.getMessage()));
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", message));
        }
    }

    /** Stage 6：產生「和 LLM 比較」用的提示詞（不會呼叫任何 LLM，也不花 API 額度） */
    @GetMapping("/api/llm-prompt")
    public ResponseEntity<?> llmPrompt(@RequestParam(name = "q", defaultValue = "") String query,
                                       @RequestParam(name = "profile", required = false) String profileId,
                                       @RequestParam(name = "lang", required = false) String languageCode) {
        if (query.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "q 不能是空的"));
        }
        Language language = languages.get(languageCode);
        Profile profile = profiles.get(profileId, language.code());
        return ResponseEntity.ok(Map.of(
                "prompt", LlmPromptBuilder.build(query, profile, language.code()),
                "profile", profile.id(),
                "language", language.code()));
    }

    /** 前端用來決定要顯示哪些「和 ○○ 比較」按鈕 */
    @GetMapping("/api/llm-status")
    public Map<String, Object> llmStatus() {
        return Map.of("enabled", llmCompareService.isEnabled(), "llms", llmCompareService.available());
    }

    /** Stage 6：自動問 LLM，和本站前 10 名比較（會呼叫 Gemini API，回答會快取） */
    @GetMapping("/api/llm-compare")
    public ResponseEntity<?> llmCompare(@RequestParam(name = "llm", required = false) String llmId,
                                        @RequestParam(name = "q", defaultValue = "") String query,
                                        @RequestParam(name = "profile", required = false) String profileId,
                                        @RequestParam(name = "scorer", required = false) String scorerId,
                                        @RequestParam(name = "lang", required = false) String languageCode,
                                        HttpServletRequest request) {
        if (query.isBlank() || query.length() > MAX_QUERY_LENGTH) {
            return ResponseEntity.badRequest().body(Map.of("error", "q 不能是空的，也不能超過 " + MAX_QUERY_LENGTH + " 個字"));
        }
        if (!llmCompareService.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "需要 LLM 的 API key：GEMINI_API_KEY 或 OPENAI_COMPAT_API_KEY（見 README 第 19 節）"));
        }
        ResponseEntity<?> limited = tooManyRequests(Kind.LLM, request);
        if (limited != null) {
            return limited;
        }
        try {
            return ResponseEntity.ok(llmCompareService.compare(llmId, query, profileId, scorerId, languageCode));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", Secrets.mask(String.valueOf(e.getMessage()))));
        }
    }
}
