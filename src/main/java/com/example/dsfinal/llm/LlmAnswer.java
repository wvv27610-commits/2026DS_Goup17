package com.example.dsfinal.llm;

/**
 * LLM 的回答。
 *
 * @param text  回答的文字
 * @param label 實際回答的 LLM 和模型，例如 "Gemini (gemini-3.5-flash)"。
 *              主要模型太忙時會改用備用模型，報告要寫實際用的是哪一個
 */
public record LlmAnswer(String text, String label) {
}
