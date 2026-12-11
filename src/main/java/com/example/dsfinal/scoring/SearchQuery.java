package com.example.dsfinal.scoring;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    /** 中文、日文、泰文的查詢詞：網頁要涵蓋查詢詞至少這個比例的字，才算有出現 */
    static final double MIN_COVERAGE = 0.6;

    /**
     * 疑問詞、語助詞：網頁通常不會照著寫（問「怎麼洗澡」，網頁寫「洗澡步驟」），所以
     *   - 用空白分開打的（「柴犬 怎麼 洗澡」）：這種詞不必出現，見 requiredGroups
     *   - 整句打在一起的（「柴犬為什麼會掉毛」）：算涵蓋率時不算這些字，見 coverage
     * 只放明確是虛詞的；單字只放句尾語助詞，避免把「了解」的「了」這種實詞的一部分也去掉。
     */
    static final List<String> FUNCTION_WORDS = List.of(
            // 中文（繁、簡）
            "為什麼", "为什么", "怎麼辦", "怎么办", "有沒有", "有没有", "是不是", "會不會", "会不会",
            "可不可以", "能不能", "要不要", "怎麼", "怎么", "怎樣", "怎样", "如何", "什麼", "什么",
            "為何", "为何", "哪裡", "哪里", "哪些", "哪個", "哪个", "請問", "请问",
            "嗎", "吗", "呢", "吧", "啊", "呀", "的",
            // 日文
            "どうやって", "ですか", "ますか", "どうして", "なぜ", "どう",
            // 泰文：อย่างไร／ยังไง（怎麼）、ทำไม（為什麼）、อะไร（什麼）、ไหม（嗎）
            "อย่างไร", "ยังไง", "ทำไม", "อะไร", "ไหม");

    /** 網頁必須出現的查詢詞群組：整個群組都是疑問詞、語助詞（例如單獨打的「怎麼」）就不必出現 */
    public List<List<String>> requiredGroups() {
        List<List<String>> required = new ArrayList<>();
        for (List<String> group : groups) {
            if (!group.stream().allMatch(word -> FUNCTION_WORDS.contains(word.toLowerCase(Locale.ROOT)))) {
                required.add(group);
            }
        }
        return required;
    }

    /**
     * 群組裡任一詞出現在 text 裡就算成立（不分大小寫）。三種寬鬆的情況也算出現：
     *   - 詞幹：用空白分詞的語言（英文、俄文…）的長詞去掉最後一個字母後出現也算，
     *     例如查 puppy 時 puppies 也算、查 собака 時 собаки 也算（俄文有格變化）
     *   - 同義詞（synonyms.txt）：查「掉毛」時「換毛」也算
     *   - 不用空白的語言（中文、日文、泰文）：使用者通常整句打在一起（「柴犬怎麼洗澡」），
     *     網頁不會一字不差出現整句，所以改成看「涵蓋率」：見 coverage
     */
    public static boolean groupIn(List<String> group, String text) {
        return groupIn(group, text, Synonyms.defaults());
    }

    static boolean groupIn(List<String> group, String text, Synonyms synonyms) {
        String lowerText = text == null ? "" : text.toLowerCase(Locale.ROOT);
        // 同一段內文會被很多個同義說法比對，重複的片段（例如「柴犬」）只查一次
        Map<String, Boolean> found = new HashMap<>();
        for (String word : group) {
            for (String variant : synonyms.variants(word.toLowerCase(Locale.ROOT))) {
                if (wordIn(variant, lowerText, found)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 一個詞（小寫）有沒有出現在 lowerText 裡：完全出現、詞幹出現，或中文／日文／泰文的涵蓋率夠高 */
    static boolean wordIn(String lowerWord, String lowerText) {
        return wordIn(lowerWord, lowerText, new HashMap<>());
    }

    private static boolean wordIn(String lowerWord, String lowerText, Map<String, Boolean> found) {
        if (lowerText.contains(lowerWord)) {
            return true;
        }
        String stem = stem(lowerWord);
        if (stem != null && lowerText.contains(stem)) {
            return true;
        }
        return isUnspacedPhrase(lowerWord) && coverage(lowerWord, lowerText, found) >= MIN_COVERAGE;
    }

    /**
     * 查詢詞裡有幾成的字被 text 涵蓋（0～1）：
     *   - 中文、日文：每兩個相鄰的字一組（bigram），這組出現在 text 裡，兩個字就算被涵蓋。
     *     例如「柴犬洗澡用品」→ 柴犬、犬洗、洗澡、澡用、用品；網頁有「柴犬」「洗澡」
     *     → 柴、犬、洗、澡 4／6 個字被涵蓋 = 0.67
     *   - 泰文：字母會組合成音節，兩兩一組沒有意義，改用 Java 內建的泰文字典切成單字，單字出現就涵蓋那些字
     * 只算字母和數字（標點、空白、泰文的聲調符號不算），疑問詞、語助詞（FUNCTION_WORDS）也不算。
     */
    static double coverage(String lowerWord, String lowerText) {
        return coverage(lowerWord, lowerText, new HashMap<>());
    }

    private static double coverage(String lowerWord, String lowerText, Map<String, Boolean> found) {
        boolean[] covered = new boolean[lowerWord.length()];
        if (hasThai(lowerWord)) {
            BreakIterator words = BreakIterator.getWordInstance(Locale.forLanguageTag("th"));
            words.setText(lowerWord);
            int start = words.first();
            for (int end = words.next(); end != BreakIterator.DONE; start = end, end = words.next()) {
                String piece = lowerWord.substring(start, end).strip();
                if (piece.length() >= 2 && found.computeIfAbsent(piece, lowerText::contains)) {
                    Arrays.fill(covered, start, end, true);
                }
            }
        } else {
            for (int i = 0; i + 1 < lowerWord.length(); i++) {
                if (Character.isLetterOrDigit(lowerWord.charAt(i)) && Character.isLetterOrDigit(lowerWord.charAt(i + 1))
                        && found.computeIfAbsent(lowerWord.substring(i, i + 2), lowerText::contains)) {
                    covered[i] = true;
                    covered[i + 1] = true;
                }
            }
        }
        // 疑問詞、語助詞的字不算（「柴犬為什麼會掉毛」只看 柴犬、會、掉毛）
        boolean[] ignored = new boolean[lowerWord.length()];
        for (String functionWord : FUNCTION_WORDS) {
            for (int at = lowerWord.indexOf(functionWord); at >= 0; at = lowerWord.indexOf(functionWord, at + 1)) {
                Arrays.fill(ignored, at, at + functionWord.length(), true);
            }
        }
        int letters = 0;
        int hits = 0;
        for (int i = 0; i < lowerWord.length(); i++) {
            if (Character.isLetterOrDigit(lowerWord.charAt(i)) && !ignored[i]) {
                letters++;
                if (covered[i]) {
                    hits++;
                }
            }
        }
        return letters == 0 ? 0 : (double) hits / letters;
    }

    /** 3 個字以上、而且含中文／日文／泰文（不用空白分詞）的詞，才用涵蓋率；2 個字的詞要完整出現 */
    static boolean isUnspacedPhrase(String word) {
        int unspaced = 0;
        for (int i = 0; i < word.length(); i++) {
            Character.UnicodeScript script = Character.UnicodeScript.of(word.charAt(i));
            if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.THAI) {
                unspaced++;
            }
        }
        return unspaced >= 3;
    }

    private static boolean hasThai(String word) {
        for (int i = 0; i < word.length(); i++) {
            if (Character.UnicodeScript.of(word.charAt(i)) == Character.UnicodeScript.THAI) {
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
