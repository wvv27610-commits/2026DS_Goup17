package com.example.dsfinal.llm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.example.dsfinal.util.ApiKeys;

/**
 * 決定這次請求可以用哪些 LLM：使用者在網頁上輸入了 key 就用使用者的，沒輸入就用伺服器 .env 的。
 */
public final class LlmClients {

    private LlmClients() {
    }

    /**
     * 可以用的 LLM（有 key 的），照 id 排（Gemini 先）。
     * 使用者有輸入任何一個 LLM 的 key，就只用使用者的（不會再用伺服器的 key）：
     * 用自己 key 的人不受本站 LLM 次數限制，不能讓他隨便填一個 key 就免費用伺服器的額度。
     */
    public static List<LlmClient> resolve(List<LlmClient> clients, ApiKeys keys) {
        ApiKeys k = keys == null ? ApiKeys.NONE : keys;
        List<LlmClient> users = new ArrayList<>();
        List<LlmClient> servers = new ArrayList<>();
        for (LlmClient base : clients) {
            LlmClient client = base.withKeys(k);
            if (!client.isEnabled()) {
                continue;
            }
            (client != base ? users : servers).add(client);
        }
        List<LlmClient> result = k.hasLlmKey() ? users : servers;
        result.sort(Comparator.comparing(LlmClient::id));
        return result;
    }
}
