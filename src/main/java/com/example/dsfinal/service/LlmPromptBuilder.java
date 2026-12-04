package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.example.dsfinal.profile.Profile;

/**
 * Stage 6「和 LLM 比較」：產生一段提示詞，讓組員貼到 ChatGPT、Claude、Gemini 等 LLM，
 * 請它扮演搜尋引擎、用同一個身份回答同一個查詢，再拿它的前 10 名和 Goo狗 Search 的前 10 名比較。
 *
 * 提示詞裡會放：
 *   - 查詢
 *   - 身份名稱和說明
 *   - 這個身份權重最高的關鍵字（括號裡是權重），和要避開的主題（負權重）
 *   - 固定的回答格式（名次. 標題 | 網址 | 理由），方便和我們的結果逐筆對照
 *   - 要求不要編造網址：比較時可以順便檢查 LLM 給的網址是不是真的打得開
 *
 * 目前有繁體中文和英文兩種模板，其他語言用英文。
 */
public final class LlmPromptBuilder {

    /** 最多列出幾個正權重、負權重關鍵字（太長 LLM 反而抓不到重點） */
    static final int MAX_POSITIVE = 12;
    static final int MAX_NEGATIVE = 8;
    /** 請 LLM 列出幾筆（和我們比較前 10 名） */
    static final int RESULT_COUNT = 10;

    private LlmPromptBuilder() {
    }

    public static String build(String query, Profile profile, String languageCode) {
        List<Map.Entry<String, Double>> positive = topKeywords(profile, true, MAX_POSITIVE);
        List<Map.Entry<String, Double>> negative = topKeywords(profile, false, MAX_NEGATIVE);
        return isChinese(languageCode)
                ? chinese(query.trim(), profile, positive, negative)
                : english(query.trim(), profile, positive, negative);
    }

    private static String chinese(String query, Profile profile,
                                  List<Map.Entry<String, Double>> positive, List<Map.Entry<String, Double>> negative) {
        StringBuilder sb = new StringBuilder();
        sb.append("你現在是一個專門搜尋「狗」相關資訊的搜尋引擎。請針對下面的查詢，列出你認為最相關的 ")
          .append(RESULT_COUNT).append(" 個網頁，依相關程度由高到低排序。\n\n");
        sb.append("查詢：").append(query).append('\n');
        sb.append("使用者身份：").append(profile.name());
        if (!profile.description().isBlank()) {
            sb.append("（").append(profile.description()).append("）");
        }
        sb.append('\n');
        if (!positive.isEmpty()) {
            sb.append("這個身份在意的主題（括號內是重要程度，越大越重要）：").append(join(positive, "、")).append('\n');
        }
        if (!negative.isEmpty()) {
            sb.append("請避開的主題：").append(join(negative, "、")).append('\n');
        }
        sb.append("\n請用以下格式回答，一行一筆：\n");
        sb.append("名次. 網頁標題 | 完整網址 | 一句話說明為什麼相關\n\n");
        sb.append("規則：\n");
        sb.append("1. 只列出你確定真實存在的網頁，網址要完整（https:// 開頭）。不確定的網址請在該行最後標註「（不確定）」，不要編造。\n");
        sb.append("2. 優先列出和查詢同一種語言的網頁（查詢是中文就優先繁體中文、台灣的網站）。\n");
        sb.append("3. 列完之後，用 3 句話以內直接回答這個查詢。\n");
        return sb.toString();
    }

    private static String english(String query, Profile profile,
                                  List<Map.Entry<String, Double>> positive, List<Map.Entry<String, Double>> negative) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are a search engine that specialises in information about dogs. For the query below, list the ")
          .append(RESULT_COUNT).append(" most relevant web pages, ordered from most to least relevant.\n\n");
        sb.append("Query: ").append(query).append('\n');
        sb.append("User profile: ").append(profile.name());
        if (!profile.description().isBlank()) {
            sb.append(" (").append(profile.description()).append(")");
        }
        sb.append('\n');
        if (!positive.isEmpty()) {
            sb.append("Topics this profile cares about (importance in brackets, higher = more important): ")
              .append(join(positive, ", ")).append('\n');
        }
        if (!negative.isEmpty()) {
            sb.append("Topics to avoid: ").append(join(negative, ", ")).append('\n');
        }
        sb.append("\nAnswer in this format, one line per page:\n");
        sb.append("Rank. Page title | Full URL | One sentence on why it is relevant\n\n");
        sb.append("Rules:\n");
        sb.append("1. Only list pages you are sure exist, with full URLs (starting with https://). ")
          .append("If you are not sure about a URL, add \"(unsure)\" at the end of that line. Do not make up URLs.\n");
        sb.append("2. Prefer pages written in the same language as the query.\n");
        sb.append("3. After the list, answer the query directly in at most 3 sentences.\n");
        return sb.toString();
    }

    /**
     * 正權重：權重高的先；負權重：越負的先。同權重照 profiles.json 裡的順序。
     * 只列出負權重時不列權重（「請避開」就夠了）。
     */
    static List<Map.Entry<String, Double>> topKeywords(Profile profile, boolean positive, int limit) {
        List<Map.Entry<String, Double>> list = new ArrayList<>();
        for (Map.Entry<String, Double> e : profile.keywords().entrySet()) {
            if (positive ? e.getValue() > 0 : e.getValue() < 0) {
                list.add(Map.entry(e.getKey(), e.getValue()));
            }
        }
        Comparator<Map.Entry<String, Double>> byWeight = Comparator.comparingDouble(e -> Math.abs(e.getValue()));
        list.sort(byWeight.reversed());   // List.sort 是穩定排序：同權重保持原順序
        return list.subList(0, Math.min(limit, list.size()));
    }

    private static String join(List<Map.Entry<String, Double>> keywords, String separator) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Double> e : keywords) {
            parts.add(e.getValue() > 0 ? e.getKey() + "(" + formatWeight(e.getValue()) + ")" : e.getKey());
        }
        return String.join(separator, parts);
    }

    /** 3.0 → "3"、1.5 → "1.5" */
    private static String formatWeight(double w) {
        return w == Math.rint(w) ? String.valueOf((long) w) : String.valueOf(w);
    }

    private static boolean isChinese(String languageCode) {
        return languageCode != null && languageCode.toLowerCase(java.util.Locale.ROOT).startsWith("zh");
    }
}
