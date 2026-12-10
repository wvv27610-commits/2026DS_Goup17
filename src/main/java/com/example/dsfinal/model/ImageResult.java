package com.example.dsfinal.model;

/**
 * 一張圖片搜尋結果（Google 圖片，透過 SerpApi）。
 *
 * @param title     圖片標題
 * @param thumbnail 縮圖網址（格子裡顯示用，可能是 https 網址，也可能是 data:image 內嵌圖）
 * @param original  原圖網址（預覽放大時載入；沒有就等於縮圖）
 * @param pageUrl   圖片所在的網頁
 * @param source    來源網站名稱（例如 Wikipedia）
 * @param width     原圖寬（像素），不知道是 0
 * @param height    原圖高（像素），不知道是 0
 * @param rank      在 Google 圖片裡的名次（1 = 第一張）
 */
public record ImageResult(String title, String thumbnail, String original, String pageUrl, String source,
                          int width, int height, int rank) {
}
