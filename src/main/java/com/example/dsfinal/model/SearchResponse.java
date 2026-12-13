package com.example.dsfinal.model;

import java.util.List;

/**
 * /api/search 回傳的內容。
 *
 * @param results         排序好的結果
 * @param warnings        某些搜尋來源失敗時的訊息（其他來源的結果照樣回傳）
 * @param searchedQuery   實際送給搜尋來源的查詢（含強制附加的前後綴）
 * @param scorer          這次實際使用的計分算法 id
 * @param profile         這次實際使用的身份 id
 * @param language        這次實際使用的語言代碼（例如 zh-TW、en）
 * @param relatedSearches 搜尋引擎建議的相關搜尋（目前只有 SerpApi 的 related_searches；已去掉身份附加字）
 * @param relatedKeywords 從前幾名結果內文挖出的相關關鍵字（見 RelatedKeywordMiner）
 * @param queryLanguage   查詢實際用的語言代碼（從查詢偵測，例如輸入泰文就是 th；language 是介面語言）
 * @param queryLanguageLabel 查詢語言的名稱（例如 ไทย），前端顯示用
 * @param translatedQuery 使用者選了搜尋語言、查詢被 LLM 翻譯過時，翻好的查詢；沒翻譯是 null
 * @param translatedBy    翻譯用的 LLM（例如 "Gemini (gemini-3.8-flash)"）；沒翻譯是 null
 * @param candidates      搜尋引擎一共給了幾筆（合併重複網址後、計分排除之前）
 * @param excluded        被計分算法排除的結果和原因（查詢詞沒出現等）
 * @param relatedQuestions Google 的「其他人也問了」（SerpApi 的 related_questions）
 */
public record SearchResponse(List<SearchResult> results, List<String> warnings, String searchedQuery,
                             String scorer, String profile, String language,
                             List<String> relatedSearches, List<RelatedKeyword> relatedKeywords,
                             String queryLanguage, String queryLanguageLabel,
                             String translatedQuery, String translatedBy,
                             int candidates, List<ExcludedResult> excluded,
                             List<RelatedQuestion> relatedQuestions) {

    /** 沒有相關搜尋、相關關鍵字時用 */
    public SearchResponse(List<SearchResult> results, List<String> warnings, String searchedQuery,
                          String scorer, String profile, String language) {
        this(results, warnings, searchedQuery, scorer, profile, language, List.of(), List.of(), language, "", null, null,
                results.size(), List.of(), List.of());
    }

    /** 沒有翻譯時用 */
    public SearchResponse(List<SearchResult> results, List<String> warnings, String searchedQuery,
                          String scorer, String profile, String language,
                          List<String> relatedSearches, List<RelatedKeyword> relatedKeywords,
                          String queryLanguage, String queryLanguageLabel) {
        this(results, warnings, searchedQuery, scorer, profile, language, relatedSearches, relatedKeywords,
                queryLanguage, queryLanguageLabel, null, null, results.size(), List.of(), List.of());
    }
}
