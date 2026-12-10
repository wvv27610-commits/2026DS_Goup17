package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/** 搜尋結果快取：LRU + 過期 */
class TtlCacheTest {

    /** 不用真的等：自己控制時鐘 */
    private static class FakeClockCache extends TtlCache<String, String> {
        long clock;

        FakeClockCache(int maxSize, long ttlMinutes) {
            super(maxSize, ttlMinutes, TimeUnit.MINUTES);
        }

        @Override
        protected long now() {
            return clock;
        }
    }

    @Test
    void expiresAfterTtl() {
        FakeClockCache cache = new FakeClockCache(10, 30);
        cache.put("柴犬", "結果");
        cache.clock += TimeUnit.MINUTES.toNanos(29);
        assertEquals("結果", cache.get("柴犬"));
        cache.clock += TimeUnit.MINUTES.toNanos(1);
        assertNull(cache.get("柴犬"));            // 滿 30 分鐘就過期
        assertEquals(0, cache.size());
    }

    @Test
    void dropsLeastRecentlyUsed() {
        FakeClockCache cache = new FakeClockCache(2, 30);
        cache.put("a", "1");
        cache.put("b", "2");
        cache.get("a");                            // a 剛用過，b 變成最久沒用的
        cache.put("c", "3");
        assertEquals("1", cache.get("a"));
        assertNull(cache.get("b"));
        assertEquals("3", cache.get("c"));
    }

    @Test
    void zeroMinutesMeansNoCache() {
        FakeClockCache cache = new FakeClockCache(10, 0);
        cache.put("a", "1");
        assertNull(cache.get("a"));
    }
}
