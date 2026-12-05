package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class KeyPoolTest {

    static class FakeClock extends KeyPool {
        long time = 0;

        FakeClock(String raw) {
            super(raw);
        }

        @Override
        protected long now() {
            return time;
        }
    }

    @Test
    void parsesCommaSpaceAndNewlineSeparatedKeys() {
        KeyPool pool = new KeyPool(" a, b;c\nd  a ");
        assertEquals(4, pool.size());                 // 重複的 a 只算一次
        assertTrue(new KeyPool("").isEmpty());
        assertTrue(new KeyPool(null).isEmpty());
        assertEquals(List.of("only"), new KeyPool("only").order(KeyPool.ALL));
    }

    @Test
    void roundRobinStartsFromTheNextKeyEachTime() {
        KeyPool pool = new KeyPool("a,b,c");
        assertEquals(List.of("a", "b", "c"), pool.order(KeyPool.ALL));
        assertEquals(List.of("b", "c", "a"), pool.order(KeyPool.ALL));
        assertEquals(List.of("c", "a", "b"), pool.order(KeyPool.ALL));
        assertEquals(List.of("a", "b", "c"), pool.order(KeyPool.ALL));
    }

    @Test
    void blockedKeyIsSkippedOnlyInItsScopeUntilItExpires() {
        FakeClock pool = new FakeClock("a,b");
        pool.block("a", "flash", 60_000);
        assertEquals(List.of("b"), pool.order("flash"));
        assertEquals(List.of("b", "a"), pool.order("flash-lite"));   // 別的模型還能用 a
        pool.time = 60_000;
        assertEquals(List.of("a", "b"), pool.order("flash"));        // 時間到就恢復
    }

    @Test
    void blockingAllScopesAndEverything() {
        FakeClock pool = new FakeClock("a,b");
        pool.block("a", KeyPool.ALL, 1_000);
        assertEquals(List.of("b"), pool.order("anything"));
        pool.block("b", "m", 1_000);
        assertTrue(pool.order("m").isEmpty());
        assertEquals(2, pool.number("b"));
        assertEquals(0, pool.number("zzz"));
    }

    @Test
    void withKeySwitchesToNextKeyWhenOneIsUsedUp() {
        KeyPool pool = new KeyPool("amy,ben");
        java.util.List<String> tried = new java.util.ArrayList<>();
        String result = pool.withKey(key -> {
            tried.add(key);
            if (key.equals("amy")) {
                throw new IllegalStateException("429 Too Many Requests: \"{\\\"error\\\": \\\"Your account has run out of searches.\\\"}\"");
            }
            return "results from " + key;
        });
        assertEquals("results from ben", result);
        assertEquals(List.of("amy", "ben"), tried);
        // amy 暫停中：之後都直接用 ben
        assertEquals("ben", pool.withKey(key -> key));
        assertEquals("ben", pool.withKey(key -> key));
    }

    @Test
    void withKeyKeepsOtherErrorsAndSingleKeyBehaviour() {
        KeyPool pool = new KeyPool("amy,ben");
        IllegalStateException network = new IllegalStateException("Connection reset");
        IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> pool.withKey(key -> { throw network; }));
        assertEquals(network, thrown);                                 // 和 key 無關：不換 key，原樣丟出

        KeyPool single = new KeyPool("only");
        IllegalStateException used = new IllegalStateException("Your account has run out of searches.");
        assertEquals(used, org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> single.withKey(key -> { throw used; })));         // 只有一把：照原本的錯誤
    }

    @Test
    void allKeysUsedUpSaysSo() {
        KeyPool pool = new KeyPool("amy,ben");
        IllegalStateException e = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> pool.withKey(key -> { throw new IllegalStateException("401 Unauthorized: Invalid API key"); }));
        assertTrue(e.getMessage().contains("2 把 key"), e.getMessage());
        IllegalStateException later = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> pool.withKey(key -> "never"));
        assertTrue(later.getMessage().contains("暫停中"), later.getMessage());
    }

    @Test
    void recognisesKeyProblems() {
        assertTrue(KeyPool.cooldownFor(new IllegalStateException("429 Too Many Requests")) > 0);
        assertTrue(KeyPool.cooldownFor(new IllegalStateException("Your account has run out of searches.")) > 0);
        assertTrue(KeyPool.cooldownFor(new IllegalStateException("401 Unauthorized")) > 0);
        assertEquals(0, KeyPool.cooldownFor(new IllegalStateException("500 Internal Server Error")));
        assertEquals(0, KeyPool.cooldownFor(new IllegalStateException("Read timed out")));
    }
}
