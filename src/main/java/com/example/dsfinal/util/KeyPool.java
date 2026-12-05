package com.example.dsfinal.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 好幾把 API key 輪流用（組員每個人都有免費額度，合起來用）。
 *
 * 設定：環境變數或 .env 裡用逗號隔開，例如 SERPAPI_KEY=key1,key2,key3；只有一把就和以前一樣。
 *
 * 做法：
 *   - 輪流（round-robin）：每次從「上次的下一把」開始，用量平均分給每一把，也比較不會碰到每小時的上限
 *     （環狀：index = (next + i) % n）
 *   - 某一把回報額度用完（429）或無效（401、403），就暫停它一段時間（blockedUntil），先用其他把
 *   - 暫停可以只針對某個範圍（scope），例如 Gemini 的額度是「每個模型分開算」，
 *     A 把 key 的 3.8 Flash 用完了，A 的 Flash-Lite 還能用
 */
public class KeyPool {

    /** 暫停時用這個 scope 表示「全部範圍都暫停」（例如 key 無效） */
    public static final String ALL = "*";

    /** 額度用完（429 或 SerpApi 的 "run out of searches"）：暫停一小時再試 */
    static final long USED_UP_COOLDOWN_MS = 60 * 60_000L;
    /** key 無效（401、403）：暫停六小時 */
    static final long INVALID_COOLDOWN_MS = 6 * 60 * 60_000L;

    private static final Pattern STATUS = Pattern.compile("^\\s*(\\d{3})\\b");

    private final List<String> keys;
    private final Map<String, Long> blockedUntil = new HashMap<>();
    private int next;

    /** @param raw 一把或多把 key，用逗號、分號、空白或換行隔開；重複的只算一次 */
    public KeyPool(String raw) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String part : (raw == null ? "" : raw).split("[,;\\s]+")) {
            if (!part.isBlank()) {
                unique.add(part.strip());
            }
        }
        this.keys = List.copyOf(unique);
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    public int size() {
        return keys.size();
    }

    /**
     * 這一次要依序試哪幾把（已經跳過暫停中的）。每呼叫一次，起點往後移一把，達到輪流的效果。
     *
     * @param scope 範圍，例如模型名稱；不分範圍就傳 ALL
     */
    public synchronized List<String> order(String scope) {
        List<String> result = new ArrayList<>();
        int n = keys.size();
        if (n == 0) {
            return result;
        }
        long now = now();
        for (int i = 0; i < n; i++) {
            String key = keys.get((next + i) % n);
            if (!isBlocked(key, scope, now)) {
                result.add(key);
            }
        }
        next = (next + 1) % n;
        return result;
    }

    /** 暫停這把 key 一段時間（只在這個範圍；scope 是 ALL 就是全部範圍） */
    public synchronized void block(String key, String scope, long millis) {
        blockedUntil.merge(id(key, scope), now() + millis, Math::max);
    }

    /**
     * 用 key 送一次請求（搜尋來源用）：輪到的那把額度用完或無效，就暫停它、換下一把再送一次。
     * 只有一把 key、或錯誤和 key 無關（例如網路斷線），就照原本的錯誤丟出去。
     *
     * @param request 拿一把 key 送請求，回傳結果（失敗就丟例外）
     */
    public <T> T withKey(Function<String, T> request) {
        List<String> available = order(ALL);
        if (available.isEmpty()) {
            throw new IllegalStateException("所有 " + keys.size() + " 把 key 都暫停中（額度用完或無效），請晚一點再試");
        }
        RuntimeException last = null;
        for (String key : available) {
            try {
                return request.apply(key);
            } catch (RuntimeException e) {
                long cooldown = cooldownFor(e);
                if (cooldown <= 0 || keys.size() == 1) {
                    throw e;
                }
                block(key, ALL, cooldown);
                last = e;
            }
        }
        throw new IllegalStateException("輪流試過 " + keys.size() + " 把 key 都失敗（額度用完或無效）：" + last.getMessage(), last);
    }

    /** 這個錯誤是不是 key 的問題；是的話要暫停多久（0 = 不是 key 的問題） */
    static long cooldownFor(RuntimeException e) {
        String message = String.valueOf(e.getMessage());
        String lower = message.toLowerCase(Locale.ROOT);
        Matcher status = STATUS.matcher(message);
        int code = status.find() ? Integer.parseInt(status.group(1)) : -1;
        if (code == 429 || lower.contains("run out of searches") || lower.contains("quota")) {
            return USED_UP_COOLDOWN_MS;
        }
        if (code == 401 || code == 403 || lower.contains("invalid api key")) {
            return INVALID_COOLDOWN_MS;
        }
        return 0;
    }

    /** 第幾把（從 1 開始），錯誤訊息用；不會把 key 本身顯示出來 */
    public int number(String key) {
        return keys.indexOf(key) + 1;
    }

    private boolean isBlocked(String key, String scope, long now) {
        return blockedUntil.getOrDefault(id(key, scope), 0L) > now
                || blockedUntil.getOrDefault(id(key, ALL), 0L) > now;
    }

    private static String id(String key, String scope) {
        return key + "\n" + scope;
    }

    /** 現在幾毫秒（測試時覆寫） */
    protected long now() {
        return System.currentTimeMillis();
    }
}
