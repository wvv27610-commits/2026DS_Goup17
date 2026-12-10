package com.example.dsfinal.crawler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 下載網頁 HTML，取出標題、主要內文和所有連結（提案第 2 節「計算原則」1、2 點，第 3 節 HtmlKeywordExtractor）。
 *
 * 內文：
 *   - 去掉 script、style 等看不到的東西
 *   - 去掉選單、頁首、頁尾、側欄、廣告、分享按鈕等非主要內容
 *   - 網頁有 <main> 或 <article> 而且字數夠多，就只取那一塊
 * 連結：從整個網頁取（選單裡的連結也算，連結樹要用）。
 *
 * 快取（LRU，LinkedHashMap）：
 *   - 同一個網址只下載一次；同時有好幾個地方要同一個網址，也只下載一次
 *   - 最多記住 crawler.cache-size 個網頁，超過就丟掉最久沒用的
 *   - 下載失敗的網頁不放進快取；只暫時記住 crawler.failure-retry-seconds 秒，避免同一次搜尋重複等逾時，之後會重試
 *
 * 同時下載的數量最多 crawler.max-concurrent-downloads 個（Semaphore），
 * 下載改用 virtual threads 之後可以開很多執行緒，用它避免一次對外開太多連線。
 */
@Component
public class HtmlKeywordExtractor {

    private static final int TIMEOUT_MS = 5000;
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;   // 最多讀 2MB
    private static final int MAX_LINKS = 300;
    /** <main>/<article> 至少要有這麼多字，才只取那一塊（太短可能只是標題，改用整頁） */
    static final int MIN_MAIN_TEXT_LENGTH = 200;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36";

    /** 看不到、或一定不是內文的標籤 */
    private static final String NOT_CONTENT_TAGS =
            "script, style, noscript, template, iframe, svg, canvas, nav, footer, aside, form, button, dialog";

    /** ARIA 標示為選單、頁首、頁尾、側欄的區塊 */
    private static final String NOT_CONTENT_ROLES =
            "[role=navigation], [role=banner], [role=contentinfo], [role=complementary], [role=search], [hidden]";

    /** class 或 id 裡有這些「完整的字」（用 - _ 空白分隔）就當作廣告或選單，例如 top-ad、main-menu、cookie_bar */
    private static final String NOT_CONTENT_NAMES = "(?i)(^|[\\s_-])("
            + "ad|ads|advert|advertisement|adsbygoogle|sponsor|sponsored|banner|"
            + "nav|navbar|navigation|menu|breadcrumb|breadcrumbs|sidebar|footer|"
            + "cookie|cookies|popup|modal|share|sharing|social"
            + ")([\\s_-]|$)";

    /** 網頁上的一個連結 */
    public record Link(String text, String href) {
    }

    /** 網頁內容：標題、內文文字、連結 */
    public record PageContent(String title, String text, List<Link> links) {
        public static final PageContent EMPTY = new PageContent("", "", List.of());

        /** 沒有內文也沒有連結（通常是下載失敗） */
        public boolean isEmpty() {
            return text.isEmpty() && links.isEmpty();
        }
    }

    private final Map<String, PageContent> cache;
    /** 下載失敗的網址 → 失敗的時間（System.nanoTime） */
    private final Map<String, Long> failures;
    /** 正在下載中的網址：同時有人要同一個網址，就等同一次下載的結果 */
    private final Map<String, CompletableFuture<PageContent>> inFlight = new ConcurrentHashMap<>();
    private final long failureRetryNanos;
    private final Semaphore downloadSlots;

    /** 預設設定：最多記住 512 個網頁，失敗的網址 60 秒後重試 */
    public HtmlKeywordExtractor() {
        this(512, 60);
    }

    /** 同時下載最多 64 個 */
    public HtmlKeywordExtractor(int cacheSize, int failureRetrySeconds) {
        this(cacheSize, failureRetrySeconds, 64);
    }

    @Autowired
    public HtmlKeywordExtractor(@Value("${crawler.cache-size:512}") int cacheSize,
                                @Value("${crawler.failure-retry-seconds:60}") int failureRetrySeconds,
                                @Value("${crawler.max-concurrent-downloads:64}") int maxConcurrentDownloads) {
        this.cache = lruMap(cacheSize);
        this.failures = lruMap(cacheSize);
        this.failureRetryNanos = TimeUnit.SECONDS.toNanos(failureRetrySeconds);
        this.downloadSlots = new Semaphore(Math.max(1, maxConcurrentDownloads));
    }

    /** 取得網頁內容（第一次會下載，之後從快取拿） */
    public PageContent fetch(String url) {
        synchronized (cache) {
            PageContent cached = cache.get(url);
            if (cached != null) {
                return cached;
            }
            Long failedAt = failures.get(url);
            if (failedAt != null && now() - failedAt < failureRetryNanos) {
                return PageContent.EMPTY;
            }
        }

        CompletableFuture<PageContent> mine = new CompletableFuture<>();
        CompletableFuture<PageContent> running = inFlight.putIfAbsent(url, mine);
        if (running != null) {
            return running.join();   // 別人正在下載同一個網址，等它的結果
        }

        PageContent page = PageContent.EMPTY;
        try {
            downloadSlots.acquire();
            try {
                page = download(url);
            } finally {
                downloadSlots.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            page = PageContent.EMPTY;
        } catch (RuntimeException e) {
            page = PageContent.EMPTY;
        } finally {
            synchronized (cache) {
                if (page.isEmpty()) {
                    failures.put(url, now());   // 失敗：不放進快取，只暫時記住
                } else {
                    cache.put(url, page);
                    failures.remove(url);
                }
            }
            mine.complete(page);
            inFlight.remove(url);
        }
        return page;
    }

    /** 快取裡現在有幾個網頁（測試用） */
    int cacheSize() {
        synchronized (cache) {
            return cache.size();
        }
    }

    /** 下載並解析網頁；打不開（403、逾時、不是 HTML 等）就回傳空內容 */
    protected PageContent download(String url) {
        try {
            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT_MS)
                    .maxBodySize(MAX_BODY_BYTES)
                    .followRedirects(true)
                    .get();
            return extract(doc);
        } catch (Exception e) {
            return PageContent.EMPTY;
        }
    }

    /** 測試用的時鐘 */
    protected long now() {
        return System.nanoTime();
    }

    // ===== 解析網頁 =====

    /** 從 HTML 取出標題、主要內文、連結 */
    public static PageContent extract(Document doc) {
        List<Link> links = extractLinks(doc);   // 先取連結：選單裡的連結也要算進連結樹
        removeNonContent(doc);
        return new PageContent(doc.title(), mainText(doc), links);
    }

    /** 網頁裡所有 http(s) 連結，最多 MAX_LINKS 個 */
    private static List<Link> extractLinks(Document doc) {
        List<Link> links = new ArrayList<>();
        for (Element a : doc.select("a[href]")) {
            if (links.size() >= MAX_LINKS) {
                break;
            }
            String href = a.absUrl("href");
            if (href.startsWith("http")) {
                links.add(new Link(a.text(), href));
            }
        }
        return links;
    }

    /**
     * 移除選單、頁首、頁尾、側欄、廣告等非主要內容。
     * 安全規則：包著 <main>/<article> 的區塊不刪（有些網站把整頁包在 class="nav-wrapper" 裡），
     * 文章裡面的 <header>（通常是文章標題）也不刪。
     */
    static void removeNonContent(Document doc) {
        removeUnlessWrapsMain(doc.select(NOT_CONTENT_TAGS));
        removeUnlessWrapsMain(doc.select(NOT_CONTENT_ROLES));
        removeUnlessWrapsMain(doc.select("[class~=" + NOT_CONTENT_NAMES + "], [id~=" + NOT_CONTENT_NAMES + "]"));
        for (Element header : doc.select("header")) {
            if (header.closest("article, main, [role=main]") == null) {
                removeUnlessWrapsMain(new Elements(header));
            }
        }
    }

    private static void removeUnlessWrapsMain(Elements elements) {
        for (Element el : elements) {
            String tag = el.normalName();
            if (tag.equals("html") || tag.equals("body") || el.parent() == null) {
                continue;
            }
            if (el.selectFirst("main, article, [role=main]") != null) {
                continue;
            }
            el.remove();
        }
    }

    /** 有夠長的 <main>/[role=main]/<article> 就只取那一塊；否則取整個 body（已經清掉選單等） */
    static String mainText(Document doc) {
        for (String selector : List.of("main", "[role=main]", "article")) {
            Elements found = doc.select(selector);
            String text = found.text();
            if (text.length() >= MIN_MAIN_TEXT_LENGTH) {
                return text;
            }
        }
        return doc.body() == null ? "" : doc.body().text();
    }

    // ===== 快取 =====

    /** LinkedHashMap 設成「存取順序」，超過上限就移除最久沒用的那筆（LRU） */
    private static <V> Map<String, V> lruMap(int maxSize) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > maxSize;
            }
        };
    }
}
