package com.example.dsfinal.service;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.dsfinal.language.Language;
import com.example.dsfinal.llm.LlmAnswer;
import com.example.dsfinal.llm.LlmClient;
import com.example.dsfinal.llm.LlmClients;
import com.example.dsfinal.util.ApiKeys;
import com.example.dsfinal.util.TtlCache;

/**
 * 用 LLM 把查詢翻成使用者選的搜尋語言（例如輸入「柴犬 掉毛」、選日文 → 「柴犬 抜け毛」）。
 *
 * 用哪個 LLM：使用者在網頁上輸入 key 的優先，沒有就用伺服器 .env 設定的（見 LlmClients）。
 * 翻譯結果會快取（和搜尋同樣的 search.cache-minutes），同一個查詢不會重複花 LLM 額度。
 */
@Service
public class QueryTranslator {

    /** 翻出來的查詢最多幾個字（和 SearchController.MAX_QUERY_LENGTH 一樣） */
    static final int MAX_LENGTH = 200;

    /**
     * @param text 翻好的查詢
     * @param by   實際翻譯的 LLM（例如 "Gemini (gemini-3.8-flash)"）
     */
    public record Translation(String text, String by) {
    }

    private final List<LlmClient> llms;
    private final TtlCache<String, Translation> cache;

    public QueryTranslator(List<LlmClient> llms,
                           @Value("${search.cache-size:200}") int cacheSize,
                           @Value("${search.cache-minutes:30}") int cacheMinutes) {
        this.llms = llms;
        this.cache = new TtlCache<>(cacheSize, cacheMinutes, TimeUnit.MINUTES);
    }

    /** 這次請求有沒有 LLM 可以翻譯 */
    public boolean isEnabled(ApiKeys keys) {
        return !LlmClients.resolve(llms, keys).isEmpty();
    }

    /**
     * 翻譯查詢；沒有可以用的 LLM 或翻譯失敗就丟例外（訊息給使用者看）。
     *
     * @param from 查詢原本的語言（偵測出來的）
     * @param to   要翻成的語言
     */
    public Translation translate(String query, Language from, Language to, ApiKeys keys) {
        List<LlmClient> available = LlmClients.resolve(llms, keys);
        if (available.isEmpty()) {
            throw new IllegalStateException("翻譯需要 LLM 的 API key：請在網頁的「API 金鑰」輸入 Gemini 或 OpenAI 相容 API 的 key");
        }
        String key = from.code() + "\n" + to.code() + "\n" + query.trim();
        Translation cached = cache.get(key);
        if (cached != null) {
            return cached;
        }

        String prompt = prompt(query.trim(), from, to);
        RuntimeException last = null;
        for (LlmClient llm : available) {   // 第一個失敗（例如額度用完）就換下一個
            try {
                LlmAnswer answer = llm.ask(prompt);
                Translation translation = new Translation(clean(answer.text(), query), answer.label());
                cache.put(key, translation);
                return translation;
            } catch (RuntimeException e) {
                last = e;
            }
        }
        throw new IllegalStateException("翻譯失敗：" + last.getMessage(), last);
    }

    /** 送給 LLM 的提示詞（英文寫比較不會被誤解；只要它回傳一行查詢） */
    static String prompt(String query, Language from, Language to) {
        return "Translate this web search query from " + from.label() + " (" + from.code() + ") to "
                + to.label() + " (" + to.code() + ").\n"
                + "Rules:\n"
                + "- Reply with the translated query only, on one line. No quotes around it, no explanation.\n"
                + "- Keep it short, the way a native speaker would type it into a search engine.\n"
                + "- Keep search syntax as it is: text in \"double quotes\" stays quoted, OR stays OR, "
                + "a leading - (exclude) or + stays in front of its word.\n"
                + "- Keep brand names, URLs and numbers unchanged.\n"
                + "\n"
                + "Query: " + query;
    }

    /**
     * 把 LLM 的回答整理成一行查詢：
     *   去掉 <think>…</think>、``` 區塊符號、「Translation:」之類的開頭，只取第一行；
     *   整句被引號包住（原本的查詢沒有）就拿掉引號。
     */
    static String clean(String answer, String original) {
        String text = answer == null ? "" : answer;
        text = text.replaceAll("(?s)<think>.*?</think>", "").replace("```", "");
        String line = "";
        for (String candidate : text.split("\\R")) {
            if (!candidate.isBlank()) {
                line = candidate.trim();
                break;
            }
        }
        line = line.replaceFirst("(?i)^(translated query|translation|query|翻譯)\\s*[:：]\\s*", "");
        boolean originalQuoted = original != null && original.trim().startsWith("\"");
        if (!originalQuoted && line.length() >= 2) {
            char first = line.charAt(0);
            char last = line.charAt(line.length() - 1);
            if ((first == '"' && last == '"') || (first == '“' && last == '”')
                    || (first == '「' && last == '」') || (first == '\'' && last == '\'')) {
                line = line.substring(1, line.length() - 1).trim();
            }
        }
        if (line.isEmpty()) {
            throw new IllegalStateException("LLM 沒有回傳翻譯");
        }
        return line.length() > MAX_LENGTH ? line.substring(0, MAX_LENGTH) : line;
    }
}
