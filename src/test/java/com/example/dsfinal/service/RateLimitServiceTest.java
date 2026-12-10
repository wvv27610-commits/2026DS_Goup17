package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.service.RateLimitService.Kind;
import com.example.dsfinal.service.RateLimitService.Rejection;
import com.example.dsfinal.util.RateLimiter;

class RateLimitServiceTest {

    @Test
    void perClientLimitComesWithSecondsToWait() {
        RateLimitService limits = new RateLimitService(2, 1, 0, 0);
        assertTrue(limits.check(Kind.SEARCH, "1.1.1.1").isEmpty());
        assertTrue(limits.check(Kind.SEARCH, "1.1.1.1").isEmpty());
        Rejection r = limits.check(Kind.SEARCH, "1.1.1.1").orElseThrow();
        assertTrue(r.message().contains("搜尋太頻繁"), r.message());
        assertTrue(r.retryAfterSeconds() >= 1 && r.retryAfterSeconds() <= 60);
        // 別人、和 LLM 比較分開算
        assertTrue(limits.check(Kind.SEARCH, "2.2.2.2").isEmpty());
        assertTrue(limits.check(Kind.LLM, "1.1.1.1").isEmpty());
        assertTrue(limits.check(Kind.LLM, "1.1.1.1").orElseThrow().message().contains("LLM 比較太頻繁"));
    }

    @Test
    void dailyLimitIsSharedByEveryone() {
        RateLimitService limits = new RateLimitService(new RateLimiter(0, 60_000, 10), new RateLimiter(0, 60_000, 10),
                new RateLimiter(2, 86_400_000L, 1), new RateLimiter(0, 86_400_000L, 1));
        assertTrue(limits.check(Kind.SEARCH, "a").isEmpty());
        assertTrue(limits.check(Kind.SEARCH, "b").isEmpty());
        Rejection r = limits.check(Kind.SEARCH, "c").orElseThrow();
        assertTrue(r.message().contains("今天"), r.message());
        assertTrue(limits.check(Kind.LLM, "c").isEmpty());
    }

    @Test
    void clientIpPrefersForwardedHeader() {
        assertEquals("203.0.113.5", RateLimitService.clientIp("203.0.113.5, 10.0.0.1", "10.0.0.2"));
        assertEquals("10.0.0.2", RateLimitService.clientIp(null, "10.0.0.2"));
        assertEquals("10.0.0.2", RateLimitService.clientIp("  ", "10.0.0.2"));
    }
}
