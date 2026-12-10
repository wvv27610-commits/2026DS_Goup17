package com.example.dsfinal.crawler;

import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.Locale;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;

/**
 * 檢查 LLM 給的網址「為什麼打不開」（Stage 6）。
 *
 * 一般下載（HtmlKeywordExtractor）失敗只會得到空內容，分不出是哪一種情況：
 *   - 網站在，但沒有這一頁（404、410）：LLM 猜錯了網址路徑（網站名稱常常是真的，路徑是編的）
 *   - 網域不存在（DNS 查不到）：連網站名稱都是編的
 *   - 網站擋程式下載（401、403、429…，例如 Cloudflare）：網址可能是真的，只是不讓爬蟲看
 *   - 逾時、不是網頁（PDF、圖片）、其他錯誤
 * 這裡再試一次（等比較久、HTTP 錯誤也收下來看狀態碼），把原因分類。報告裡才能分開寫「LLM 編網址」和「網站擋爬蟲」。
 */
@Component
public class UrlChecker {

    private static final int TIMEOUT_MS = 10_000;   // 比一般下載多等一點：有些網站只是比較慢
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36";

    /** 打開網址的結果 */
    public enum Status {
        /** 打得開，有內容 */
        OK("ok"),
        /** 網站擋程式下載（網址可能是真的） */
        BLOCKED("blocked"),
        /** 網站在，但沒有這一頁（404、410）：LLM 可能猜錯了路徑 */
        NOT_FOUND("not-found"),
        /** 網域不存在（DNS 查不到）：LLM 可能編了網站名稱 */
        NO_DOMAIN("no-domain"),
        /** 等太久 */
        TIMEOUT("timeout"),
        /** 打得開，但不是網頁或沒有文字（PDF、圖片、全部用 JavaScript 畫的網頁） */
        NOT_HTML("not-html"),
        /** 其他錯誤（伺服器壞掉、憑證問題…） */
        ERROR("error");

        private final String code;

        Status(String code) {
            this.code = code;
        }

        /** 給前端用的代碼，例如 "not-found" */
        public String code() {
            return code;
        }
    }

    /**
     * @param status     結果
     * @param httpStatus HTTP 狀態碼（沒有連上就是 0）
     * @param page       打得開時的網頁內容，其他情況是空的
     */
    public record Result(Status status, int httpStatus, PageContent page) {
        public static Result of(Status status, int httpStatus) {
            return new Result(status, httpStatus, PageContent.EMPTY);
        }
    }

    /** 網址錯誤：沒有這一頁或網域不存在（LLM 編的網址） */
    public static boolean isWrongUrl(Status status) {
        return status == Status.NOT_FOUND || status == Status.NO_DOMAIN;
    }

    /** 打開網址並分類；不會丟例外 */
    public Result check(String url) {
        try {
            return open(url);
        } catch (Exception e) {
            return Result.of(classify(e), 0);
        }
    }

    /** 實際連線（測試時覆寫） */
    protected Result open(String url) throws Exception {
        Connection.Response response = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .header("Accept-Language", "zh-TW,zh;q=0.9,en;q=0.8")
                .timeout(TIMEOUT_MS)
                .maxBodySize(MAX_BODY_BYTES)
                .followRedirects(true)
                .ignoreHttpErrors(true)     // 404、403 也收下來，才知道狀態碼
                .ignoreContentType(true)    // PDF 等也收下來，才知道「打得開但不是網頁」
                .execute();
        int code = response.statusCode();
        Status status = classify(code);
        if (status != Status.OK) {
            return Result.of(status, code);
        }
        if (!isHtml(response.contentType())) {
            return Result.of(Status.NOT_HTML, code);
        }
        PageContent page = HtmlKeywordExtractor.extract(response.parse());
        return page.text().isBlank()
                ? Result.of(Status.NOT_HTML, code)
                : new Result(Status.OK, code, page);
    }

    /** HTTP 狀態碼 → 結果 */
    public static Status classify(int httpStatus) {
        if (httpStatus >= 200 && httpStatus < 300) {
            return Status.OK;
        }
        return switch (httpStatus) {
            case 404, 410 -> Status.NOT_FOUND;
            // 401/403：沒權限或被 Cloudflare 擋；429：太頻繁；451：法律因素；999：LinkedIn 擋爬蟲
            case 401, 403, 405, 406, 429, 451, 999 -> Status.BLOCKED;
            default -> Status.ERROR;
        };
    }

    /** 連不上的例外 → 結果 */
    public static Status classify(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnknownHostException) {
                return Status.NO_DOMAIN;   // DNS 查不到這個網站
            }
            if (t instanceof MalformedURLException) {
                return Status.NOT_FOUND;   // 網址格式不對
            }
            if (t instanceof SocketTimeoutException || t instanceof HttpTimeoutException) {
                return Status.TIMEOUT;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return Status.ERROR;
    }

    static boolean isHtml(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return true;   // 沒寫就當成網頁試試看
        }
        String type = contentType.toLowerCase(Locale.ROOT);
        return type.contains("html") || type.contains("xml");
    }
}
