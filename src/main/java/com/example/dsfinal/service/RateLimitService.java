package com.example.dsfinal.service;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.dsfinal.util.RateLimiter;

/**
 * Stage 5 放上網路後，保護 API 額度（SerpApi、Gemini 都有每月／每日上限）：
 *   - 每個 IP 每分鐘最多幾次搜尋、幾次 LLM 比較（避免一個人狂按）
 *   - 全站每天最多幾次（避免很多人一起用把額度用光）
 * 超過就回 429，告訴使用者幾秒後再試。設定在 application.properties 的 ratelimit.*（0 = 不限制）。
 *
 * 同一個查詢 30 分鐘內有快取、不花額度，但這裡還是算一次：簡單、也擋得住刷新。
 */
@Service
public class RateLimitService {

    /** 哪一類請求 */
    public enum Kind {
        /** 網頁搜尋、圖片搜尋（花 SerpApi 等搜尋額度） */
        SEARCH,
        /** 和 LLM 比較（花 LLM 額度，還會搜尋一次） */
        LLM
    }

    /** 被擋時回給前端的訊息和要等幾秒 */
    public record Rejection(String message, long retryAfterSeconds) {}

    private static final long MINUTE = 60_000L;
    private static final long DAY = 24 * 60 * MINUTE;
    /** 最多記住幾個 IP（LRU） */
    private static final int MAX_CLIENTS = 10_000;
    private static final String EVERYONE = "*";

    private final RateLimiter searchPerClient;
    private final RateLimiter llmPerClient;
    private final RateLimiter searchPerDay;
    private final RateLimiter llmPerDay;

    @Autowired
    public RateLimitService(@Value("${ratelimit.search-per-minute:0}") int searchPerMinute,
                            @Value("${ratelimit.llm-per-minute:0}") int llmPerMinute,
                            @Value("${ratelimit.search-per-day:0}") int searchPerDay,
                            @Value("${ratelimit.llm-per-day:0}") int llmPerDay) {
        this(new RateLimiter(searchPerMinute, MINUTE, MAX_CLIENTS),
                new RateLimiter(llmPerMinute, MINUTE, MAX_CLIENTS),
                new RateLimiter(searchPerDay, DAY, 1),
                new RateLimiter(llmPerDay, DAY, 1));
    }

    /** 測試用：自己給限流器（可以控制時間） */
    RateLimitService(RateLimiter searchPerClient, RateLimiter llmPerClient,
                     RateLimiter searchPerDay, RateLimiter llmPerDay) {
        this.searchPerClient = searchPerClient;
        this.llmPerClient = llmPerClient;
        this.searchPerDay = searchPerDay;
        this.llmPerDay = llmPerDay;
    }

    /**
     * 用掉一次額度。
     *
     * @param kind   哪一類請求
     * @param client 使用者的 IP
     * @return 放行時是空的；被擋時是原因和要等幾秒
     */
    public Optional<Rejection> check(Kind kind, String client) {
        boolean llm = kind == Kind.LLM;
        long wait = (llm ? llmPerClient : searchPerClient).tryAcquire(client == null ? "?" : client);
        if (wait > 0) {
            long seconds = toSeconds(wait);
            String what = llm ? "LLM 比較" : "搜尋";
            return Optional.of(new Rejection(what + "太頻繁了，請 " + seconds + " 秒後再試", seconds));
        }
        wait = (llm ? llmPerDay : searchPerDay).tryAcquire(EVERYONE);
        if (wait > 0) {
            String what = llm ? "LLM 比較" : "搜尋";
            return Optional.of(new Rejection("網站今天的" + what + "次數已經用完（保護 API 額度），請晚一點再試",
                    toSeconds(wait)));
        }
        return Optional.empty();
    }

    private static long toSeconds(long millis) {
        return Math.max(1, (millis + 999) / 1000);
    }

    /**
     * 使用者的 IP：放在雲端主機時，請求會先經過主機的代理伺服器，真正的 IP 在 X-Forwarded-For 的第一個；
     * 自己電腦上沒有這個標頭，就用連線的 IP。
     */
    public static String clientIp(String forwardedFor, String remoteAddr) {
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            String first = forwardedFor.split(",")[0].strip();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return remoteAddr == null ? "?" : remoteAddr;
    }
}
