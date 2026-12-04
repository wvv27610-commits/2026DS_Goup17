package com.example.dsfinal.llm;

/**
 * 一個可以問問題的 LLM（Stage 6 比較用）。目前只有 GeminiClient；要加 ChatGPT、Claude 等，實作這個介面即可。
 */
public interface LlmClient {

    /** 顯示用的名稱，例如 "Gemini (gemini-3.8-flash)" */
    String name();

    /** 有設定 API key 才能用 */
    boolean isEnabled();

    /** 送出提示詞，回傳 LLM 的回答（含實際用的模型）；失敗就丟例外，訊息要讓使用者看得懂 */
    LlmAnswer ask(String prompt);
}
