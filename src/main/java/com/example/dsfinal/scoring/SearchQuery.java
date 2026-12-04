package com.example.dsfinal.scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把使用者輸入的查詢拆成搜尋語法：
 *
 *   柴犬 飼料            → 兩個查詢詞（空白 = AND）
 *   柴犬 OR 柯基         → 一個 OR 群組，任一詞出現即成立
 *   "黃金獵犬 掉毛"      → Exact：內文必須有完整詞組，沒有就排除
 *   -貓                  → NOT：當作這次查詢的負權重關鍵字
 *
 * @param raw    原始輸入
 * @param groups 查詢詞群組（n = groups.size()；一個 OR 群組算一個詞）
 * @param exact  必須完整出現的詞組
 * @param not    排除詞
 */
public record SearchQuery(String raw, List<List<String>> groups, List<String> exact, List<String> not) {

    /** 一個 token：可加 - 的 "引號詞組"，或一段不含空白的字 */
    private static final Pattern TOKEN = Pattern.compile("-?\"[^\"]+\"|\\S+");

    public static SearchQuery parse(String raw) {
        List<List<String>> groups = new ArrayList<>();
        List<String> exact = new ArrayList<>();
        List<String> not = new ArrayList<>();
        boolean joinWithPrevious = false;   // 上一個 token 是 OR

        Matcher tokens = TOKEN.matcher(raw == null ? "" : raw.trim());
        while (tokens.find()) {
            String token = tokens.group();

            if (token.equals("OR") || token.equals("|")) {
                joinWithPrevious = !groups.isEmpty();
                continue;
            }
            if (token.equals("AND")) {
                continue;   // 空白本來就是 AND
            }
            if (token.startsWith("-") && token.length() > 1) {
                not.add(unquote(token.substring(1)));
                continue;
            }

            String word = unquote(token);
            if (word.isEmpty()) {
                continue;
            }
            if (token.startsWith("\"")) {
                exact.add(word);
            }
            if (joinWithPrevious) {
                groups.get(groups.size() - 1).add(word);
                joinWithPrevious = false;
            } else {
                groups.add(new ArrayList<>(List.of(word)));
            }
        }
        return new SearchQuery(raw, groups, exact, not);
    }

    /** text 裡有沒有任一個查詢詞（同分時用來比較標題） */
    public boolean anyIn(String text) {
        for (List<String> group : groups) {
            if (groupIn(group, text)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 群組裡任一詞出現在 text 裡就算成立（不分大小寫）。
     * 用空白分詞的語言（英文、俄文…）的長詞也接受「詞幹」：去掉最後一個字母後出現也算，
     * 例如查 puppy 時 puppies 也算、查 собака 時 собаки 也算（俄文有格變化）。
     */
    public static boolean groupIn(List<String> group, String text) {
        String lowerText = text == null ? "" : text.toLowerCase(Locale.ROOT);
        for (String word : group) {
            String lowerWord = word.toLowerCase(Locale.ROOT);
            if (lowerText.contains(lowerWord)) {
                return true;
            }
            String stem = stem(lowerWord);
            if (stem != null && lowerText.contains(stem)) {
                return true;
            }
        }
        return false;
    }

    /** 簡易詞幹：5 個字母以上、全是用空白分詞的字母時，去掉最後一個字母；其他（中文、泰文、短詞）回傳 null */
    static String stem(String word) {
        if (word.length() < 5) {
            return null;
        }
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (!Character.isLetter(c) || KeywordMatcher.isUnspaced(c)) {
                return null;
            }
        }
        return word.substring(0, word.length() - 1);
    }

    private static String unquote(String s) {
        return s.replace("\"", "").trim();
    }
}
