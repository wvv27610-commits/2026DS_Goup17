package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RateLimiterTest {

    /** 時間由測試控制，不用真的等 */
    static class FakeClock extends RateLimiter {
        long time = 1_000_000;

        FakeClock(int limit, long window, int maxKeys) {
            super(limit, window, maxKeys);
        }

        @Override
        protected long now() {
            return time;
        }
    }

    @Test
    void allowsUpToLimitThenTellsHowLongToWait() {
        FakeClock limiter = new FakeClock(3, 60_000, 100);
        assertEquals(0, limiter.tryAcquire("a"));
        limiter.time += 10_000;
        assertEquals(0, limiter.tryAcquire("a"));
        assertEquals(0, limiter.tryAcquire("a"));
        // 第 4 次被擋：最舊那次在 10 秒前之前，再 50 秒才會過期
        assertEquals(50_000, limiter.tryAcquire("a"));
        // 別的 IP 不受影響
        assertEquals(0, limiter.tryAcquire("b"));
    }

    @Test
    void slidingWindowFreesOldestSlot() {
        FakeClock limiter = new FakeClock(2, 60_000, 100);
        limiter.tryAcquire("a");               // t = 0
        limiter.time += 30_000;
        limiter.tryAcquire("a");               // t = 30 s
        limiter.time += 29_999;
        assertTrue(limiter.tryAcquire("a") > 0);   // t = 59.999 s：還在視窗內
        limiter.time += 1;
        assertEquals(0, limiter.tryAcquire("a"));  // t = 60 s：第一次過期了
        assertTrue(limiter.tryAcquire("a") > 0);   // 但 30 s 和 60 s 那兩次還在
    }

    @Test
    void rejectedRequestsDoNotUseUpSlots() {
        FakeClock limiter = new FakeClock(1, 1_000, 100);
        assertEquals(0, limiter.tryAcquire("a"));
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.tryAcquire("a") > 0);
        }
        limiter.time += 1_000;
        assertEquals(0, limiter.tryAcquire("a"));
    }

    @Test
    void zeroLimitMeansUnlimited() {
        FakeClock limiter = new FakeClock(0, 60_000, 100);
        assertFalse(limiter.isEnabled());
        for (int i = 0; i < 1000; i++) {
            assertEquals(0, limiter.tryAcquire("a"));
        }
    }

    @Test
    void forgetsLeastRecentlySeenClients() {
        FakeClock limiter = new FakeClock(1, 60_000, 2);
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");
        limiter.tryAcquire("c");    // 超過 2 個 key：最久沒出現的 a 被丟掉
        assertEquals(0, limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("c") > 0);
    }
}
