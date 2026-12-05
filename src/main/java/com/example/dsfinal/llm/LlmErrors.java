package com.example.dsfinal.llm;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.dsfinal.util.Secrets;

/**
 * 把 LLM API 的錯誤分類，並換成看得懂的中文。Gemini 和 OpenAI 相容 API 的錯誤格式差不多：
 * Spring 的錯誤訊息開頭是 HTTP 狀態碼（"503 Service Unavailable: ..."），後面的 JSON 裡有 "message"。
 *
 * @param name       顯示名稱，例如 "Gemini"、"Groq"
 * @param keySetting key 放在 .env 的哪個名稱，例如 "GEMINI_API_KEY"
 * @param modelSetting 模型名稱的設定，例如 "gemini.model"
 */
public record LlmErrors(String name, String keySetting, String modelSetting) {

    private static final Pattern STATUS = Pattern.compile("^\\s*(\\d{3})\\b");
    private static final Pattern MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"([^\"]*)\"");

    /** 失敗的種類：決定要重試、換 key、換模型，還是直接告訴使用者 */
    public enum Reason {
        /** 429：這把 key 的額度用完或太頻繁 → 換下一把 key，或等一下再試 */
        QUOTA,
        /** 5xx：伺服器太忙或故障（和 key 無關）→ 等一下再試，再不行換模型 */
        BUSY,
        /** 404：模型不存在 → 換下一個模型 */
        NOT_FOUND,
        /** 逾時 → 換下一個（通常比較快的）模型 */
        TIMEOUT,
        /** 401、403：key 無效 → 有別把 key 就換，沒有就告訴使用者 */
        BAD_KEY,
        /** 400 等：請求本身有問題，重試也沒用 */
        REJECTED,
        /** 其他（被安全機制擋下、網路斷線…） */
        OTHER
    }

    /** 一次失敗的原因和要給使用者看的中文訊息 */
    public record Failure(String message, Reason reason) {

        /** 同一個模型等一下再試可能會成功（太忙、太頻繁） */
        public boolean retrySameModel() {
            return reason == Reason.QUOTA || reason == Reason.BUSY;
        }

        /** 換別的模型可能會成功 */
        public boolean tryOtherModel() {
            return reason == Reason.QUOTA || reason == Reason.BUSY
                    || reason == Reason.NOT_FOUND || reason == Reason.TIMEOUT;
        }
    }

    /** 逾時：同一個模型不再等，改用下一個（通常比較快的）備用模型 */
    public static class TimeoutFailure extends IllegalStateException {
        public TimeoutFailure(String message) {
            super(message);
        }
    }

    public Failure classify(RuntimeException e) {
        if (e instanceof TimeoutFailure) {
            return new Failure(e.getMessage(), Reason.TIMEOUT);
        }
        String raw = String.valueOf(e.getMessage());
        Matcher status = STATUS.matcher(raw);
        int code = status.find() ? Integer.parseInt(status.group(1)) : -1;
        Matcher detailMatcher = MESSAGE.matcher(raw);
        String detail = detailMatcher.find() ? Secrets.mask(detailMatcher.group(1)) : "";

        if (code == 429) {
            return new Failure(name + " 免費額度短時間內用太多次（429），請等一分鐘再試", Reason.QUOTA);
        }
        if (code >= 500) {
            return new Failure(name + " 目前使用的人太多或暫時故障（" + code + "），請稍後再試", Reason.BUSY);
        }
        if (code == 404) {
            return new Failure("找不到這個 " + name + " 模型（404），請檢查 " + modelSetting, Reason.NOT_FOUND);
        }
        if (code == 401 || code == 403) {
            return new Failure(name + " API key 無效或沒有權限（" + code + "），請檢查 .env 的 " + keySetting, Reason.BAD_KEY);
        }
        if (code == 400 || code == 402 || code == 422) {
            return new Failure(name + " 拒絕這個請求（" + code + "）" + (detail.isEmpty() ? "" : "：" + detail), Reason.REJECTED);
        }
        // 沒有狀態碼（例如被安全機制擋下、網路斷線）：照原本的訊息，但遮掉 key
        return new Failure(Secrets.mask(raw), Reason.OTHER);
    }
}
