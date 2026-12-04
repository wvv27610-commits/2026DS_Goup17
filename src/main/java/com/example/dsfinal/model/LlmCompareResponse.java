package com.example.dsfinal.model;

import java.util.List;

/**
 * /api/llm-compare 的回傳（Stage 6：同一個查詢，LLM 的前 10 名 vs Goo狗 Search 的前 10 名）。
 *
 * @param query    查詢
 * @param llm      用的 LLM，例如 "Gemini (gemini-3.8-flash)"
 * @param prompt   送給 LLM 的提示詞（和「複製 LLM 提示詞」一樣）
 * @param answer   LLM 的原始回答
 * @param llmPages LLM 列出的網頁（已檢查打不打得開）
 * @param ourPages 本站前 10 名
 * @param metrics  比較數字
 */
public record LlmCompareResponse(String query, String llm, String prompt, String answer,
                                 List<LlmPage> llmPages, List<OurPage> ourPages, Metrics metrics) {

    /**
     * @param reachable      網址實際打得開（下載得到內容）
     * @param sameUrl        本站前 10 名也有同一個網址
     * @param sameSite       本站前 10 名有同一個網站（網域相同）
     * @param keywordDensity 身份關鍵字每百字出現幾次（打不開是 0）
     * @param containsQuery  網頁裡有出現所有查詢詞
     */
    public record LlmPage(int rank, String title, String url, String reason, boolean unsure, boolean reachable,
                          boolean sameUrl, boolean sameSite, double keywordDensity, boolean containsQuery) {
    }

    public record OurPage(int rank, String title, String url, double score,
                          boolean sameUrl, boolean sameSite, double keywordDensity) {
    }

    /**
     * @param llmCount         LLM 列了幾個網頁
     * @param llmReachable     其中幾個打得開
     * @param llmContainsQuery 打得開的網頁裡，幾個有出現所有查詢詞
     * @param sameUrls         兩邊前 10 名相同的網址數
     * @param sameSites        兩邊前 10 名相同的網站數（網域相同）
     * @param llmDensity       LLM 打得開的網頁，身份關鍵字平均每百字幾次
     * @param ourDensity       本站下載得到的網頁，身份關鍵字平均每百字幾次
     */
    public record Metrics(int llmCount, int llmReachable, int llmContainsQuery, int sameUrls, int sameSites,
                          double llmDensity, double ourDensity) {
    }
}
