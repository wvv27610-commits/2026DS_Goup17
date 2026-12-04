package com.example.dsfinal.llm;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把 LLM 的回答拆成一筆一筆的網頁。提示詞要求的格式是「名次. 標題 | 網址 | 理由」（見 LlmPromptBuilder），
 * 但 LLM 不一定完全照做，所以寬鬆處理：
 *   - 只要一行裡有 http(s) 網址就算一筆；同一個網址只算一次；最多 limit 筆
 *   - 名次：行首的數字（1. / 1) / 1、 都可以）；沒有就照順序
 *   - 標題：網址前面的文字；有 | 就用 | 分欄
 *   - Markdown 的 **粗體**、[文字](網址)、`程式碼` 都會去掉
 *   - 行裡有「不確定」或 unsure 就標成不確定
 */
public final class LlmAnswerParser {

    private static final Pattern URL = Pattern.compile("https?://[^\\s|<>\"'`)\\]，。、）】]+");
    private static final Pattern RANK = Pattern.compile("^\\s*(?:[-*]\\s*)?(?:#\\s*)?(\\d{1,2})\\s*[.)、:：]\\s*");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]*)]\\((https?://[^)\\s]+)\\)");

    private LlmAnswerParser() {
    }

    public static List<LlmItem> parse(String answer, int limit) {
        List<LlmItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (answer == null) {
            return items;
        }
        for (String rawLine : answer.split("\\R")) {
            if (items.size() >= limit) {
                break;
            }
            // [文字](網址) → 文字 網址；去掉粗體、程式碼標記
            String line = MD_LINK.matcher(rawLine).replaceAll("$1 $2").replace("**", "").replace("`", "").trim();
            Matcher url = URL.matcher(line);
            if (!url.find()) {
                continue;
            }
            String link = trimTrailing(url.group());
            if (!seen.add(link.toLowerCase())) {
                continue;
            }

            int rank = items.size() + 1;
            Matcher rankMatcher = RANK.matcher(line);
            if (rankMatcher.find()) {
                rank = Integer.parseInt(rankMatcher.group(1));
                line = line.substring(rankMatcher.end());
            }

            String title;
            String reason = "";
            String[] columns = line.split("\\|");
            if (columns.length >= 2) {
                title = clean(columns[0].replace(link, ""));
                if (title.isEmpty() && columns.length >= 3) {
                    title = clean(columns[1].replace(link, ""));
                }
                reason = columns.length >= 3 ? clean(columns[columns.length - 1].replace(link, "")) : "";
            } else {
                title = clean(line.substring(0, Math.max(0, line.indexOf(link))));
                reason = clean(line.substring(Math.min(line.length(), line.indexOf(link) + link.length())));
            }
            String lower = line.toLowerCase();
            boolean unsure = line.contains("不確定") || lower.contains("unsure") || lower.contains("not sure");
            items.add(new LlmItem(rank, title.isEmpty() ? link : title, link, reason, unsure));
        }
        return items;
    }

    /** 網址結尾的標點不算網址 */
    private static String trimTrailing(String url) {
        return url.replaceAll("[.,;:!?]+$", "");
    }

    /** 去掉前後的空白、破折號、冒號、括號 */
    private static String clean(String text) {
        return text.replaceAll("^[\\s\\-–—:：|]+|[\\s\\-–—:：|]+$", "").replaceAll("[（(]\\s*[)）]", "").trim();
    }
}
