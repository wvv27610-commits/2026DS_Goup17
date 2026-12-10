package com.example.dsfinal.language;

import java.util.List;

/**
 * 一種介面／搜尋語言。內容寫在 src/main/resources/languages.json。
 *
 * @param code         語言代碼，網址和前端用（例如 zh-TW、en）
 * @param label        語言選單上顯示的名稱，用該語言自己的寫法（例如 繁體中文、English）
 * @param googleHl     SerpApi（Google）的 hl 參數：結果的介面語言
 * @param googleGl     SerpApi（Google）的 gl 參數：結果偏好的國家／地區
 * @param braveLang    Brave 的 search_lang 參數
 * @param braveCountry Brave 的 country 參數
 * @param ui           是否出現在網頁的語言選單（要有 static/i18n/<code>.json）；false = 只用來搜尋（查詢偵測到這個語言時）
 * @param dogWords     這個語言的「狗」（例如 สุนัข、собака）。第一個是沒有身份翻譯時補在查詢後面的字；
 *                     全部都算通用狗字（查詢裡已經有就不再補），也加進關鍵字字典
 */
public record Language(String code, String label,
                       String googleHl, String googleGl,
                       String braveLang, String braveCountry,
                       boolean ui, List<String> dogWords) {

    /** 舊的寫法：出現在語言選單、沒有設定狗字 */
    public Language(String code, String label, String googleHl, String googleGl,
                    String braveLang, String braveCountry) {
        this(code, label, googleHl, googleGl, braveLang, braveCountry, true, List.of());
    }
}
