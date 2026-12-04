package com.example.dsfinal.crawler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;

/** 內文擷取（去選單、頁尾、廣告）與 LRU 快取 */
class HtmlKeywordExtractorTest {

    private static final String LONG = "柴犬是日本的犬種，個性獨立又忠心。".repeat(15);   // 超過 200 字

    private static PageContent parse(String html) {
        return HtmlKeywordExtractor.extract(Jsoup.parse(html, "https://dog.example.com/"));
    }

    // ===== 去掉選單、頁尾、廣告 =====

    @Test
    void removesMenusFootersSidebarsAndAds() {
        PageContent page = parse("""
                <html><head><title>柴犬介紹</title><style>.x{}</style></head><body>
                  <header><a href="/">首頁</a> 網站標誌</header>
                  <nav><a href="/food">狗飼料</a><a href="/cat">貓咪專區</a></nav>
                  <div class="top-ad">貓砂特價</div>
                  <div id="cookie_bar">我們使用 cookie</div>
                  <div class="content">
                    <h1>柴犬飼養</h1><p>柴犬需要每天散步。</p>
                  </div>
                  <aside>熱門文章：貓咪品種</aside>
                  <div class="share-buttons">分享到臉書</div>
                  <footer>版權所有 聯絡我們</footer>
                  <script>var dog = 1;</script>
                </body></html>""");

        assertEquals("柴犬介紹", page.title());
        assertEquals("柴犬飼養 柴犬需要每天散步。", page.text());
        // 選單裡的連結還是要給連結樹用
        assertEquals(List.of("https://dog.example.com/", "https://dog.example.com/food", "https://dog.example.com/cat"),
                page.links().stream().map(HtmlKeywordExtractor.Link::href).toList());
    }

    @Test
    void wordsLikeHeadOrLoadAreNotMistakenForAds() {
        PageContent page = parse("""
                <body><div class="headline">狗狗新聞</div><div class="load-more">更多柴犬</div>
                <div class="download">下載</div></body>""");
        assertEquals("狗狗新聞 更多柴犬 下載", page.text());
    }

    // ===== 主要內文 =====

    @Test
    void usesArticleWhenItIsLongEnough() {
        PageContent page = parse("<body><div>相關推薦：貓咪</div><article><header>文章標題</header><p>"
                + LONG + "</p></article><div>留言區</div></body>");
        assertTrue(page.text().startsWith("文章標題 柴犬是日本的犬種"));   // 文章裡的 header 保留
        assertFalse(page.text().contains("貓咪"));
        assertFalse(page.text().contains("留言區"));
    }

    @Test
    void shortArticleFallsBackToWholeBody() {
        PageContent page = parse("<body><article>柴犬</article><p>柴犬的飼養重點</p></body>");
        assertEquals("柴犬 柴犬的飼養重點", page.text());
    }

    @Test
    void wrapperAroundMainContentIsKept() {
        // 有些網站把整頁包在 class="nav-wrapper" 裡：包著 <main> 的區塊不刪
        PageContent page = parse("<body><div class=\"nav-wrapper\"><nav>選單</nav><main><p>"
                + LONG + "</p></main></div></body>");
        assertTrue(page.text().startsWith("柴犬是日本的犬種"));
        assertFalse(page.text().contains("選單"));
    }

    // ===== LRU 快取 =====

    /** 不連網路：記錄每個網址被下載幾次，fail 裡的網址回傳空內容 */
    private static class CountingExtractor extends HtmlKeywordExtractor {
        final Map<String, AtomicInteger> downloads = new ConcurrentHashMap<>();
        final java.util.Set<String> fail = ConcurrentHashMap.newKeySet();
        long clock;

        CountingExtractor(int cacheSize) {
            super(cacheSize, 60);
        }

        @Override
        protected PageContent download(String url) {
            downloads.computeIfAbsent(url, k -> new AtomicInteger()).incrementAndGet();
            return fail.contains(url) ? PageContent.EMPTY : new PageContent(url, "內文 " + url, List.of());
        }

        @Override
        protected long now() {
            return clock;
        }

        int count(String url) {
            AtomicInteger n = downloads.get(url);
            return n == null ? 0 : n.get();
        }
    }

    @Test
    void sameUrlIsDownloadedOnce() {
        CountingExtractor ex = new CountingExtractor(10);
        ex.fetch("a");
        ex.fetch("a");
        assertEquals(1, ex.count("a"));
    }

    @Test
    void leastRecentlyUsedPageIsDropped() {
        CountingExtractor ex = new CountingExtractor(2);
        ex.fetch("a");
        ex.fetch("b");
        ex.fetch("a");           // a 剛用過，b 變成最久沒用的
        ex.fetch("c");           // 超過 2 個 → 丟掉 b
        assertEquals(2, ex.cacheSize());

        ex.fetch("a");
        assertEquals(1, ex.count("a"));   // a 還在快取
        ex.fetch("b");
        assertEquals(2, ex.count("b"));   // b 被丟掉了，要重新下載
    }

    @Test
    void failuresAreNotCachedButRetriedLater() {
        CountingExtractor ex = new CountingExtractor(10);
        ex.fail.add("x");
        assertTrue(ex.fetch("x").isEmpty());
        assertEquals(0, ex.cacheSize());           // 失敗的不放進快取

        ex.clock += 30_000_000_000L;               // 30 秒內：不重試，避免同一次搜尋重複等逾時
        ex.fetch("x");
        assertEquals(1, ex.count("x"));

        ex.fail.remove("x");
        ex.clock += 31_000_000_000L;               // 超過 60 秒：重試，這次成功
        assertFalse(ex.fetch("x").isEmpty());
        assertEquals(2, ex.count("x"));
        assertEquals(1, ex.cacheSize());
    }

    @Test
    void concurrentRequestsShareOneDownload() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger downloads = new AtomicInteger();
        HtmlKeywordExtractor ex = new HtmlKeywordExtractor(10, 60) {
            @Override
            protected PageContent download(String url) {
                downloads.incrementAndGet();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new PageContent("t", "內文", List.of());
            }
        };
        Thread[] threads = new Thread[8];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> ex.fetch("same"));
            threads[i].start();
        }
        Thread.sleep(200);
        release.countDown();
        for (Thread t : threads) {
            t.join();
        }
        assertEquals(1, downloads.get());
    }

    @Test
    void concurrentDownloadsAreLimited() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        HtmlKeywordExtractor ex = new HtmlKeywordExtractor(100, 60, 3) {
            @Override
            protected PageContent download(String url) {
                maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                running.decrementAndGet();
                return new PageContent("t", "內文", List.of());
            }
        };
        List<String> urls = java.util.stream.IntStream.range(0, 12).mapToObj(i -> "u" + i).toList();
        com.example.dsfinal.util.Parallel.forEach(urls, ex::fetch);
        assertEquals(3, maxRunning.get());   // 12 個網址同時要，但最多 3 個一起下載
    }
}
