package com.example.dsfinal.language;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 判斷查詢是用哪個語言寫的（老師的要求：輸入中文、英文、泰文、俄文等都要能搜尋）。
 *
 * 看「文字系統」（Unicode script）就能分出大部分語言：
 *   泰文 → th、西里爾字母 → ru、韓文 → ko、阿拉伯文 → ar、天城文 → hi、
 *   有平假名或片假名 → ja、只有漢字 → zh-TW
 * 同一個查詢混了好幾種文字時，取「拉丁字母以外」字母最多的那種，
 * 因為中文、泰文的查詢常夾英文（例如「柴犬 DIY」），不應該被當成英文。
 *
 * 只有拉丁字母時，看特殊字母：
 *   越南文的 đ ơ ư 和聲調字母 → vi、ß ä ö ü → de、ñ ¿ ¡ → es、ç œ è ê à ù → fr，其他 → en
 * 沒有任何字母（只有數字、符號）回傳 null，由呼叫的人決定（SearchService 用介面語言）。
 */
public final class QueryLanguageDetector {

    private static final Map<Character.UnicodeScript, String> SCRIPT_LANGUAGES = new EnumMap<>(Map.of(
            Character.UnicodeScript.HAN, "zh-TW",
            Character.UnicodeScript.HIRAGANA, "ja",
            Character.UnicodeScript.KATAKANA, "ja",
            Character.UnicodeScript.HANGUL, "ko",
            Character.UnicodeScript.THAI, "th",
            Character.UnicodeScript.CYRILLIC, "ru",
            Character.UnicodeScript.ARABIC, "ar",
            Character.UnicodeScript.DEVANAGARI, "hi"));

    private static final String VIETNAMESE = "đơưăạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹ";
    private static final String GERMAN = "ßäöü";
    private static final String SPANISH = "ñ¿¡";
    private static final String FRENCH = "çœèêëàâùûîïô";

    private QueryLanguageDetector() {
    }

    /** 回傳語言代碼（例如 th、ru、zh-TW、en）；沒有字母時回傳 null */
    public static String detect(String query) {
        if (query == null) {
            return null;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        int latin = 0;
        boolean kana = false;
        for (int i = 0; i < query.length(); ) {
            int cp = query.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) {
                continue;
            }
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script == Character.UnicodeScript.LATIN) {
                latin++;
            } else if (SCRIPT_LANGUAGES.containsKey(script)) {
                kana |= script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA;
                counts.merge(SCRIPT_LANGUAGES.get(script), 1, Integer::sum);
            } else {
                counts.merge(script.name().toLowerCase(Locale.ROOT), 1, Integer::sum);   // 其他文字：回傳 script 名稱
            }
        }
        if (kana) {
            return "ja";   // 日文常混漢字和假名，有假名就是日文
        }
        String best = null;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (best == null || e.getValue() > counts.get(best)) {
                best = e.getKey();
            }
        }
        if (best != null) {
            return best;
        }
        return latin > 0 ? latinLanguage(query.toLowerCase(Locale.ROOT)) : null;
    }

    /** detect 是不是「只有拉丁字母」時猜的結果（en、vi、de、es、fr） */
    public static boolean isLatinGuess(String code) {
        return switch (code) {
            case "en", "vi", "de", "es", "fr" -> true;
            default -> false;
        };
    }

    /** 這個詞是不是全部由拉丁字母組成 */
    public static boolean isLatinWord(String word) {
        if (word.isEmpty()) {
            return false;
        }
        for (int i = 0; i < word.length(); i++) {
            if (Character.UnicodeScript.of(word.charAt(i)) != Character.UnicodeScript.LATIN) {
                return false;
            }
        }
        return true;
    }

    /** 只有拉丁字母時，用特殊字母分辨；分不出來就是英文 */
    static String latinLanguage(String lowerQuery) {
        if (containsAny(lowerQuery, VIETNAMESE)) {
            return "vi";
        }
        if (containsAny(lowerQuery, GERMAN)) {
            return "de";
        }
        if (containsAny(lowerQuery, SPANISH)) {
            return "es";
        }
        if (containsAny(lowerQuery, FRENCH)) {
            return "fr";
        }
        return "en";
    }

    private static boolean containsAny(String text, String chars) {
        for (int i = 0; i < chars.length(); i++) {
            if (text.indexOf(chars.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }
}
