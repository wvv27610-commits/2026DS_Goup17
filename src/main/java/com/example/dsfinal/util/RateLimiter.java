package com.example.dsfinal.util;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 滑動視窗限流（sliding window log）：同一個 key（例如同一個 IP）在 window 時間內最多 limit 次。
 *
 * 資料結構：
 *   - 每個 key 一個 Deque（佇列），依序存放每次請求的時間
 *       新請求：先把隊頭「超過 window 的舊時間」拿掉（poll），剩下的數量 < limit 才放行，並把現在的時間加到隊尾
 *       每次最多存 limit 個時間，所以每個 key 的記憶體是 O(limit)
 *   - 所有 key 放在 LinkedHashMap（access order）：超過 maxKeys 時丟掉最久沒出現的 key（LRU），
 *     就算有很多不同 IP 來，記憶體也有上限
 *
 * 和「固定視窗」（每分鐘歸零）比，滑動視窗不會在整點前後各打滿一次（兩倍流量）。
 */
public class RateLimiter {

    private final int limit;
    private final long windowMillis;
    private final Map<String, Deque<Long>> hits;

    /**
     * @param limit        window 內最多幾次（0 或負數 = 不限制）
     * @param windowMillis 視窗長度（毫秒）
     * @param maxKeys      最多記住幾個 key（LRU）
     */
    public RateLimiter(int limit, long windowMillis, int maxKeys) {
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.hits = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Deque<Long>> eldest) {
                return size() > maxKeys;
            }
        };
    }

    /**
     * 試著用掉一次額度。
     *
     * @return 0 = 放行；大於 0 = 被擋，要再等幾毫秒才會有空位
     */
    public synchronized long tryAcquire(String key) {
        if (limit <= 0) {
            return 0;
        }
        long now = now();
        Deque<Long> times = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() >= windowMillis) {
            times.pollFirst();   // 超過視窗的舊紀錄
        }
        if (times.size() >= limit) {
            return windowMillis - (now - times.peekFirst());   // 最舊那次過期時就有空位
        }
        times.addLast(now);
        return 0;
    }

    /** 是否有限制 */
    public boolean isEnabled() {
        return limit > 0;
    }

    /** 現在幾毫秒（測試時覆寫，不用真的等） */
    protected long now() {
        return System.currentTimeMillis();
    }
}
