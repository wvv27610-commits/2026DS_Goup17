package com.example.dsfinal.model;

import java.util.List;

/**
 * /api/images 回傳的內容。
 *
 * @param results       圖片結果（照我們的分數排序；每張的 rank 是 Google 原本的名次）
 * @param searchedQuery 實際送給 Google 圖片的查詢（含身份附加字、自動補「狗」）
 * @param profile       這次實際使用的身份 id
 * @param language      這次實際使用的語言代碼（例如 zh-TW、en）
 */
public record ImageResponse(List<ImageResult> results, String searchedQuery, String profile, String language) {
}
