package com.example.dsfinal.llm;

import com.example.dsfinal.util.ApiKeys;

/**
 * 一個可以問問題的 LLM（Stage 6 比較用）。目前有 GeminiClient 和 OpenAiCompatibleClient；
 * 要再加別的，繼承 RetryingLlmClient（或直接實作這個介面）並加上 @Component 即可。
 */
public interface LlmClient {

    /** 網址參數用的代號，例如 "gemini"、"openai-compatible" */
    String id();

    /** 顯示用的名稱，例如 "Gemini (gemini-3.8-flash)" */
    String name();

    /** 按鈕用的短名稱，例如 "Gemini"、"Groq" */
    String shortName();

    /** 有設定 API key 才能用 */
    boolean isEnabled();

    /** 送出提示詞，回傳 LLM 的回答（含實際用的模型）；失敗就丟例外，訊息要讓使用者看得懂 */
    LlmAnswer ask(String prompt);

    /**
     * 使用者在網頁上自己輸入了 key：回傳用那把 key 的新 client；沒輸入就回傳自己（用伺服器的 key）。
     * 預設不支援使用者 key。
     */
    default LlmClient withKeys(ApiKeys keys) {
        return this;
    }
}
