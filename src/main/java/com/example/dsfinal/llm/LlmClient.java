package com.example.dsfinal.llm;

/**
 * 一個可以問問題的 LLM（Stage 6 比較用）。目前只有 GeminiClient；要加 ChatGPT、Claude 等，實作這個介面即可。
 */
public interface LlmClient {

    /** 顯示用的名稱，例如 "Gemini (gemini-3.8-flash)" */
    String name();

    /** 有設定 API key 才能用 */
    boolean isEnabled();

    /** 送出提示詞，回傳 LLM 的文字回答；失敗就丟例外 */
    String ask(String prompt);
}
