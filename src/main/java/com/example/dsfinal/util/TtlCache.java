package com.example.dsfinal.util;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 會過期的 LRU 快取：最多記住 maxSize 筆，超過就丟掉最久沒用的；每筆放進來 ttl 之後就當作不存在。
 * 用 LinkedHashMap 的「存取順序」做 LRU（和 HtmlKeywordExtractor 的網頁快取同一種做法）。
 *
 * 搜尋結果用它：同一個查詢 30 分鐘內再搜一次（換計分算法、重按搜尋、Demo 彩排），
 * 就不再呼叫 SerpApi，省額度也不用重等。
 */
public class TtlCache<K, V> {

    /** 快取的一筆：值 + 放進來的時間。不要取名 Entry：在 LinkedHashMap 的匿名子類別裡會和 Map.Entry 撞名（Java 25 編譯失敗） */
    private record Timed<V>(V value, long storedAt) {
    }

    private final Map<K, Timed<V>> map;
    private final long ttlNanos;

    public TtlCache(int maxSize, long ttl, TimeUnit unit) {
        this.ttlNanos = unit.toNanos(ttl);
        this.map = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Timed<V>> eldest) {
                return size() > maxSize;
            }
        };
    }

    /** 拿快取裡的值；沒有、或已經過期就回傳 null */
    public synchronized V get(K key) {
        Timed<V> entry = map.get(key);
        if (entry == null) {
            return null;
        }
        if (now() - entry.storedAt() >= ttlNanos) {
            map.remove(key);
            return null;
        }
        return entry.value();
    }

    public synchronized void put(K key, V value) {
        if (ttlNanos > 0) {
            map.put(key, new Timed<>(value, now()));
        }
    }

    public synchronized int size() {
        return map.size();
    }

    /** 測試用的時鐘 */
    protected long now() {
        return System.nanoTime();
    }
}
