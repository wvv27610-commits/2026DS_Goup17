package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.scoring.KeywordMatcher;
import com.example.dsfinal.scoring.SearchQuery;

/**
 * 組出實際送給搜尋引擎的查詢字串（提案第 2 節「自動補『狗』」）。
 *
 * 基本形式：使用者輸入 + 身份的搜尋附加字（例如「狗 領養」）。附加字裡的「狗」「dog」這類通用狗字，
 * 會依使用者的輸入調整：
 *
 *   1. 查詢裡已經有狗狗相關關鍵字（狗狗字典：一般稱呼、犬種，見 SearchService）
 *        → 不再補通用狗字。例：「柴犬」+「狗 領養」→「柴犬 領養」
 *   2. 查詢裡沒有狗狗相關關鍵字（例如「貓」「美容」）
 *        → 使用者的詞加上引號，再補通用狗字。例：「貓」→「"貓" 狗 領養」
 *        → 若字典裡有包含這個詞、更精確的主題詞，就改補該詞。例：「美容」→「"美容" 寵物美容 飼養」
 *
 * 補上的字只用來縮小搜尋範圍：計分（查詢分數 Q、查詢詞必須出現）只看使用者原本的輸入。
 */
public final class QueryExpander {

    private QueryExpander() {
    }

    /**
     * @param userQuery    使用者輸入
     * @param profile      身份（已換成這次的語言）
     * @param genericWords 附加字裡可以拿掉或替換的通用狗字（例如 狗、dog）
     * @param dogWords     狗狗相關關鍵字（一般稱呼、犬種），用來判斷查詢裡是不是已經有狗
     * @return 身份前綴 + 調整後的使用者輸入 + 調整後的身份附加字（全域前後綴由 SearchService 再加）
     */
    public static String expand(String userQuery, Profile profile, Set<String> genericWords, Set<String> dogWords) {
        return expand(userQuery, profile, genericWords, dogWords, true);
    }

    /**
     * @param quote 沒有狗字時要不要幫查詢詞加引號。加了引號 Google 有時反而 0 筆
     *              （例如「"壁蝨" "預防" 狗 飼養」），SearchService 會改用 false 再搜一次
     */
    public static String expand(String userQuery, Profile profile, Set<String> genericWords, Set<String> dogWords,
                                boolean quote) {
        SearchQuery parsed = SearchQuery.parse(userQuery);
        List<String> suffix = new ArrayList<>(List.of(profile.querySuffix().trim().split("\\s+")));
        suffix.removeIf(String::isBlank);
        String query = userQuery.trim();

        if (hasDogKeyword(userQuery, dogWords, profile.stopwords())) {
            suffix.removeIf(token -> isGeneric(token, genericWords));
        } else {
            if (quote) {
                query = quoteSimpleTerms(parsed, query);
            }
            String topic = preciseTopic(parsed, profile);
            if (topic != null) {
                replaceGeneric(suffix, genericWords, topic);
            }
        }

        List<String> parts = new ArrayList<>();
        for (String part : List.of(profile.queryPrefix(), query, String.join(" ", suffix))) {
            if (!part.isBlank()) {
                parts.add(part.trim());
            }
        }
        return String.join(" ", parts);
    }

    /** 查詢裡有沒有狗狗相關關鍵字（最長匹配：「熱狗」這種排除詞不算「狗」） */
    static boolean hasDogKeyword(String userQuery, Set<String> dogWords, List<String> stopwords) {
        Map<String, Boolean> dictionary = new LinkedHashMap<>();
        for (String word : dogWords) {
            dictionary.put(word, true);
        }
        for (String stopword : stopwords) {
            dictionary.putIfAbsent(stopword, false);
        }
        for (String word : KeywordMatcher.count(userQuery, dictionary.keySet()).keySet()) {
            if (dictionary.get(word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 查詢是單純的幾個詞（沒有 OR、NOT、引號）時，每個詞加上引號；否則照原樣，避免破壞使用者寫的語法。
     * 例：「貓」→「"貓"」、「貓 美容」→「"貓" "美容"」
     */
    static String quoteSimpleTerms(SearchQuery parsed, String query) {
        if (!parsed.exact().isEmpty() || !parsed.not().isEmpty() || parsed.groups().isEmpty()) {
            return query;
        }
        List<String> quoted = new ArrayList<>();
        for (List<String> group : parsed.groups()) {
            if (group.size() != 1) {
                return query;   // 有 OR 群組
            }
            quoted.add("\"" + group.get(0) + "\"");
        }
        return String.join(" ", quoted);
    }

    /**
     * 找字典裡「包含查詢詞、但比它長」的正權重關鍵字，例如「美容」→「寵物美容」。
     * 有多個時取權重最高的，同權重取最短的（最接近使用者的意思）；沒有就回傳 null。
     */
    static String preciseTopic(SearchQuery parsed, Profile profile) {
        String best = null;
        double bestWeight = 0;
        for (List<String> group : parsed.groups()) {
            for (String term : group) {
                String lowerTerm = term.toLowerCase(Locale.ROOT);
                for (Map.Entry<String, Double> entry : profile.keywords().entrySet()) {
                    String keyword = entry.getKey();
                    double weight = entry.getValue();
                    if (weight <= 0 || keyword.length() <= term.length()
                            || !keyword.toLowerCase(Locale.ROOT).contains(lowerTerm)) {
                        continue;
                    }
                    boolean better = best == null || weight > bestWeight
                            || (weight == bestWeight && keyword.length() < best.length());
                    if (better) {
                        best = keyword;
                        bestWeight = weight;
                    }
                }
            }
        }
        return best;
    }

    /** 把附加字裡的通用狗字換成 topic（只換一次；沒有通用狗字就不動） */
    private static void replaceGeneric(List<String> suffix, Set<String> genericWords, String topic) {
        boolean replaced = false;
        for (int i = 0; i < suffix.size(); i++) {
            if (isGeneric(suffix.get(i), genericWords)) {
                if (!replaced) {
                    suffix.set(i, topic);
                    replaced = true;
                } else {
                    suffix.remove(i--);
                }
            }
        }
    }

    private static boolean isGeneric(String token, Set<String> genericWords) {
        return genericWords.contains(token.toLowerCase(Locale.ROOT));
    }
}
