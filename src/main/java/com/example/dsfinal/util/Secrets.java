package com.example.dsfinal.util;

import java.util.regex.Pattern;

/**
 * 把錯誤訊息裡的 API key 遮掉，再顯示給瀏覽器。
 *
 * SerpApi 的 key 是放在網址裡送出的（...&api_key=xxx）。連線逾時或失敗時，Java 的錯誤訊息會帶著整個網址，
 * 如果直接顯示在網頁的「部分來源失敗」，key 就會被看到（Demo 投影、放上網路時都很危險）。
 */
public final class Secrets {

    /** 網址參數：api_key=xxx、key=xxx、token=xxx、access_token=xxx */
    private static final Pattern URL_PARAM = Pattern.compile(
            "(?i)\\b(api_key|apikey|key|token|access_token)=[^&\\s\"'<>]+");
    /** JSON 欄位："api_key": "xxx" */
    private static final Pattern JSON_FIELD = Pattern.compile(
            "(?i)(\"(?:api_key|apikey|key|token)\"\\s*:\\s*\")[^\"]*(\")");

    private Secrets() {
    }

    public static String mask(String message) {
        if (message == null) {
            return null;
        }
        String masked = URL_PARAM.matcher(message).replaceAll("$1=***");
        return JSON_FIELD.matcher(masked).replaceAll("$1***$2");
    }
}
