package com.example.dsfinal.util;

import java.net.InetAddress;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 使用者在網頁上自己輸入的 API key（存在使用者的瀏覽器，每次請求用 HTTP header 帶過來）。
 *
 * 有帶就用使用者的，沒帶就用伺服器 .env 設定的。後端不會儲存、也不會記錄這些 key，
 * 只在這次請求裡轉送給對應的服務。
 *
 * Header 名稱：
 *   X-Key-Serpapi、X-Key-Brave、X-Key-Tavily     搜尋服務
 *   X-Key-Gemini                                 Gemini
 *   X-Key-Llm、X-Llm-Base-Url、X-Llm-Model、X-Llm-Name   OpenAI 相容 API（Groq、OpenRouter…）
 */
public final class ApiKeys {

    public static final String SERPAPI = "serpapi";
    public static final String BRAVE = "brave";
    public static final String TAVILY = "tavily";
    public static final String GEMINI = "gemini";
    public static final String LLM_KEY = "llm-key";
    public static final String LLM_BASE_URL = "llm-base-url";
    public static final String LLM_MODEL = "llm-model";
    public static final String LLM_NAME = "llm-name";

    /** 設定名稱 → header 名稱 */
    private static final Map<String, String> HEADERS = Map.of(
            SERPAPI, "X-Key-Serpapi",
            BRAVE, "X-Key-Brave",
            TAVILY, "X-Key-Tavily",
            GEMINI, "X-Key-Gemini",
            LLM_KEY, "X-Key-Llm",
            LLM_BASE_URL, "X-Llm-Base-Url",
            LLM_MODEL, "X-Llm-Model",
            LLM_NAME, "X-Llm-Name");

    /** 太長的值不收（正常的 key、網址都遠短於此） */
    private static final int MAX_LENGTH = 500;

    public static final ApiKeys NONE = new ApiKeys(Map.of());

    private final Map<String, String> values;

    private ApiKeys(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    /** 測試用：直接給值 */
    public static ApiKeys of(Map<String, String> values) {
        Map<String, String> clean = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            String v = clean(value);
            if (!v.isEmpty()) {
                clean.put(name, v);
            }
        });
        return new ApiKeys(clean);
    }

    /** 從 HTTP header 讀（傳 request::getHeader） */
    public static ApiKeys fromHeaders(Function<String, String> header) {
        Map<String, String> values = new LinkedHashMap<>();
        HEADERS.forEach((name, headerName) -> values.put(name, header.apply(headerName)));
        return of(values);
    }

    /** 去掉前後空白；有換行或太長就當成沒給（避免 header 注入之類的問題） */
    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String v = value.trim();
        if (v.length() > MAX_LENGTH || v.contains("\n") || v.contains("\r")) {
            return "";
        }
        return v;
    }

    /** 使用者給的值；沒給是空字串 */
    public String get(String name) {
        return values.getOrDefault(name, "");
    }

    /** 使用者有給就用使用者的，沒給就用 fallback（伺服器的設定） */
    public String or(String name, String fallback) {
        String v = get(name);
        return v.isEmpty() ? (fallback == null ? "" : fallback) : v;
    }

    public boolean has(String name) {
        return !get(name).isEmpty();
    }

    /** 使用者有給任何一個搜尋服務的 key（用自己的額度，不受本站的搜尋次數限制） */
    public boolean hasSearchKey() {
        return has(SERPAPI) || has(BRAVE) || has(TAVILY);
    }

    /** 使用者有給任何一個 LLM 的 key */
    public boolean hasLlmKey() {
        return has(GEMINI) || has(LLM_KEY);
    }

    /**
     * 使用者給的 LLM 網址能不能用：只接受 https，而且不能是本機或內部網路的位址
     * （不然別人可以叫我們的伺服器去連內部服務）。
     */
    public static boolean isSafeBaseUrl(String url) {
        try {
            URI uri = URI.create(url.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                return false;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")
                    || host.endsWith(".internal")) {
                return false;
            }
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                        || address.isAnyLocalAddress() || address.isMulticastAddress()
                        || isUniqueLocalV6(address)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** IPv6 的 fc00::/7（內部網路） */
    private static boolean isUniqueLocalV6(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }
}
