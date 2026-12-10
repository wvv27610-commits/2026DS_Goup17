package com.example.dsfinal.scoring;

import java.text.BreakIterator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用「最長匹配」統計字典裡每個詞出現的次數。
 *
 * 字典存在 KeywordTrie（字典樹）裡。從左到右掃描內文，每個位置沿著 Trie 往下走，取最長的詞：
 *   「黃金獵犬」算一次「黃金獵犬」，不會再拆出「犬」；
 *   「熱狗」若在字典裡（排除詞），就不會被算成「狗」。
 *
 * 用空白分詞的語言（英文、俄文、越南文、西班牙文…）的詞要「整個單字」才算：
 *   「cat」不會在 category、vacation 裡被算到；「dog」不會在 hotdog 裡被算到。
 *   英文字母結尾的詞允許加 s / es（dog → dogs、vaccine → vaccines）。
 *   俄文、希臘文有格變化，詞尾允許多 0～3 個字母（собак → собака、собаки、собаками），
 *   但「кот」（貓）不會在 который（哪一個）裡被算到（多了 4 個字母）。
 * 不用空白分詞的文字（中文、日文、韓文、泰文、阿拉伯文…）照舊用最長匹配，不檢查邊界；
 * 誤判靠排除詞處理，例如泰文「หมาย」（意思）排除後，就不會被算成「หมา」（狗）。
 */
public final class KeywordMatcher {

    /** 字數 T 的一個「字」：一個漢字或假名；一串泰文等（之後再切詞）；或一串其他文字的字母／數字（一個單字） */
    private static final String CJK = "\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}";
    private static final String SEGMENTED = "\\p{IsThai}\\p{IsLao}\\p{IsKhmer}\\p{IsMyanmar}";
    private static final Pattern WORD = Pattern.compile(
            "[" + CJK + "]"
            + "|[" + SEGMENTED + "]+"
            + "|[\\p{L}\\p{N}&&[^" + CJK + SEGMENTED + "]][\\p{L}\\p{M}\\p{N}&&[^" + CJK + SEGMENTED + "]]*");
    private static final Pattern SEGMENTED_RUN = Pattern.compile("[" + SEGMENTED + "]+");

    /** 不用空白分詞的文字：詞連續出現就算，不檢查前後邊界 */
    private static final Set<Character.UnicodeScript> UNSPACED = EnumSet.of(
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL, Character.UnicodeScript.THAI, Character.UnicodeScript.LAO,
            Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR, Character.UnicodeScript.ARABIC);

    /** 有格變化的文字：詞尾可以多幾個字母 */
    private static final Set<Character.UnicodeScript> INFLECTED = EnumSet.of(
            Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK);
    static final int MAX_ENDING = 3;

    private KeywordMatcher() {
    }

    /** 回傳 字典詞 → 出現次數（只列出現過的詞） */
    public static Map<String, Integer> count(String text, Set<String> dictionary) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) {
            return counts;
        }

        KeywordTrie trie = new KeywordTrie(dictionary);
        if (trie.size() == 0) {
            return counts;
        }

        String lowerText = text.toLowerCase(Locale.ROOT);
        int i = 0;
        while (i < lowerText.length()) {
            Match match = longestMatchAt(trie, lowerText, i);
            if (match == null) {
                i++;
            } else {
                counts.merge(match.word(), 1, Integer::sum);
                i += match.length();
            }
        }
        return counts;
    }

    /** 找到的詞（原本的寫法），以及它在內文裡實際佔了幾個字（含 s / es） */
    private record Match(String word, int length) {
    }

    /**
     * 從位置 start 開始，在 Trie 裡找最長、且英文字邊界正確的詞；找不到回傳 null。
     * Trie 給出所有候選長度（由長到短），第一個邊界正確的就是答案。
     */
    private static Match longestMatchAt(KeywordTrie trie, String text, int start) {
        for (int len : trie.matchLengthsAt(text, start)) {
            String candidate = text.substring(start, start + len);
            int length = matchedLength(text, start, candidate);
            if (length > 0) {
                return new Match(trie.original(candidate), length);
            }
        }
        return null;
    }

    /**
     * 檢查單字邊界，回傳這個詞實際佔了幾個字；邊界不對回傳 0。
     *   - 詞的開頭是「用空白分詞的字母或數字」→ 前一個字不能也是
     *   - 詞的結尾是「用空白分詞的字母或數字」→ 後一個字不能也是
     *     （英文字母結尾可先吃掉 s / es；俄文、希臘文字母結尾可先吃掉 0～3 個字母的詞尾）
     */
    private static int matchedLength(String text, int start, String word) {
        if (isWordChar(word.charAt(0)) && start > 0 && isWordChar(text.charAt(start - 1))) {
            return 0;
        }
        int end = start + word.length();
        char last = word.charAt(word.length() - 1);
        if (!isWordChar(last)) {
            return word.length();
        }
        if (!isWordCharAt(text, end)) {
            return word.length();
        }
        if (last >= 'a' && last <= 'z') {
            if (text.startsWith("s", end) && !isWordCharAt(text, end + 1)) {
                return word.length() + 1;
            }
            if (text.startsWith("es", end) && !isWordCharAt(text, end + 2)) {
                return word.length() + 2;
            }
        } else if (INFLECTED.contains(Character.UnicodeScript.of(last))) {
            int ending = 0;
            while (isWordCharAt(text, end + ending) && ending <= MAX_ENDING) {
                ending++;
            }
            if (ending <= MAX_ENDING) {
                return word.length() + ending;
            }
        }
        return 0;
    }

    /** 用空白分詞的文字裡，單字的一部分：字母、數字、附加符號（中文、泰文等不算，它們不檢查邊界） */
    static boolean isWordChar(char c) {
        int type = Character.getType(c);
        boolean letterLike = Character.isLetterOrDigit(c)
                || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
        return letterLike && !isUnspaced(c);
    }

    /** 中文、日文、韓文、泰文、阿拉伯文等不用空白分詞的文字 */
    public static boolean isUnspaced(char c) {
        return UNSPACED.contains(Character.UnicodeScript.of(c));
    }

    private static boolean isWordCharAt(String text, int index) {
        return index < text.length() && isWordChar(text.charAt(index));
    }

    /**
     * 內文總字數 T：
     *   - 中文、日文假名以字計
     *   - 泰文、寮文、高棉文、緬甸文沒有空白，用 Java 內建的 BreakIterator（字典切詞）切成單字再計
     *   - 其他文字（英文、俄文、韓文、阿拉伯文…）和數字以單字計
     */
    public static int textLength(String text) {
        if (text == null) {
            return 0;
        }
        Matcher words = WORD.matcher(text);
        int n = 0;
        while (words.find()) {
            String word = words.group();
            n += SEGMENTED_RUN.matcher(word).matches() ? segmentedWords(word) : 1;
        }
        return n;
    }

    /** 泰文等：用 BreakIterator 切詞，數有字母的段落 */
    private static int segmentedWords(String run) {
        BreakIterator breaks = BreakIterator.getWordInstance(Locale.forLanguageTag("th"));
        breaks.setText(run);
        int n = 0;
        int start = breaks.first();
        for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
            for (int i = start; i < end; i++) {
                if (Character.isLetter(run.charAt(i))) {
                    n++;
                    break;
                }
            }
        }
        return Math.max(n, 1);
    }
}
