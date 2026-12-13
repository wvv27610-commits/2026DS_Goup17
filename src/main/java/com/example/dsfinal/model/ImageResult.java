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
 * @param product   是不是商品圖（購物網站、Google 標成商品；見 SerpApiImageProvider.isProduct）
 * @param score     我們的分數（見 scoring.ImageRanker）；還沒計分是 0
 */
public record ImageResult(String title, String thumbnail, String original, String pageUrl, String source,
                          int width, int height, int rank, boolean product, double score) {

    /** 還不知道是不是商品、還沒計分 */
    public ImageResult(String title, String thumbnail, String original, String pageUrl, String source,
                       int width, int height, int rank) {
        this(title, thumbnail, original, pageUrl, source, width, height, rank, false, 0);
    }

    public ImageResult withProduct(boolean isProduct) {
        return new ImageResult(title, thumbnail, original, pageUrl, source, width, height, rank, isProduct, score);
    }

    public ImageResult withScore(double newScore) {
        return new ImageResult(title, thumbnail, original, pageUrl, source, width, height, rank, product, newScore);
    }
}
