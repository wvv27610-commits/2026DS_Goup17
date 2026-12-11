package com.example.dsfinal.scoring;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.dsfinal.crawler.HtmlKeywordExtractor;
import com.example.dsfinal.crawler.HtmlKeywordExtractor.PageContent;
import com.example.dsfinal.crawler.LinkNode;
import com.example.dsfinal.crawler.LinkTree;
import com.example.dsfinal.crawler.LinkTreeBuilder;
import com.example.dsfinal.model.SearchResult;

/**
 * Goo狗 評分公式（改良版）
 *
 *   Score = 密度分數 D + 查詢分數 Q + 連結分數 L + 子網頁分數 S
 *
 *   D = Σₖ clamp( Nₖ × Wₖ ÷ T′ × 100 , −C , C )      T′ = max(T, T_min)
 *   Q = (1/n) × Σᵢ ( 2·tᵢ + bᵢ ) + a
 *   L = L_max × （相關連結的 1/d 總和）÷（所有連結的 1/d 總和）
 *   S = β × Σᵥ ( D(v) ÷ d ) ÷ Σᵥ ( 1 ÷ d )            v = 有下載內文的子網頁（sublink）
 *
 * 符號說明：
 *   Nₖ、Wₖ  身份字典裡第 k 個關鍵字的出現次數（最長匹配）和權重；NOT 排除詞權重為 not-weight；
 *           負權重關鍵字和查詢詞重疊時（例如搜尋「貓」時的貓咪、貓砂），這次權重視為 0
 *   T       內文總字數（中文以字計、英文以單字計）
 *   n       查詢詞數（OR 群組算一個）
 *   tᵢ、bᵢ  第 i 個查詢詞出現在標題、內文時為 1
 *   a       查詢有 2 個以上的詞且全部出現時為 1
 *   d       連結在連結樹裡的層數（LinkTreeBuilder 建的樹，最多 2 層）
 *   D(v)    子網頁 v 的密度分數（和 D 同一個公式，用子網頁自己的內文）
 *   β       子網頁分數的比重（scoring.sublink-weight）；S 是子網頁 D 的加權平均 × β，
 *           所以不會因為子網頁多就無限變大，也不會蓋過網頁本身的 D
 *
 * 排除結果的規則（accept）：
 *   - Exact：內文沒有完整詞組
 *   - 查詢詞必須出現：每個查詢詞（OR 群組至少一個詞）都要出現在標題或內文；自動補上的「狗」不算
 *     「出現」包含同義詞、中文／泰文整句的涵蓋率（見 SearchQuery.groupIn）
 *   - 下載不到內文的網頁（網站擋程式、逾時）不排除：只有 Google 的短摘要可以判斷，容易誤刪；
 *     Google 本來就是用這個查詢找到它的，交給計分（內容少，分數自然比較低）
 *
 * 參數在 application.properties 的 scoring.* 調整。
 */
@Component("my")
public class MyScorer implements ResultScorer {

    private final HtmlKeywordExtractor extractor;
    private final LinkTreeBuilder linkTrees;
    private final int minTextLength;      // T_min
    private final double maxPerKeyword;   // C
    private final double maxLinkScore;    // L_max
    private final double notWeight;
    private final double sublinkWeight;   // β

    /** 子網頁分數用預設比重 β = 0.5 */
    public MyScorer(HtmlKeywordExtractor extractor, LinkTreeBuilder linkTrees,
                    int minTextLength, double maxPerKeyword, double maxLinkScore, double notWeight) {
        this(extractor, linkTrees, minTextLength, maxPerKeyword, maxLinkScore, notWeight, 0.5);
    }

    @Autowired
    public MyScorer(HtmlKeywordExtractor extractor,
                    LinkTreeBuilder linkTrees,
                    @Value("${scoring.t-min:200}") int minTextLength,
                    @Value("${scoring.c:3}") double maxPerKeyword,
                    @Value("${scoring.l-max:2}") double maxLinkScore,
                    @Value("${scoring.not-weight:-3}") double notWeight,
                    @Value("${scoring.sublink-weight:0.5}") double sublinkWeight) {
        this.extractor = extractor;
        this.linkTrees = linkTrees;
        this.minTextLength = minTextLength;
        this.maxPerKeyword = maxPerKeyword;
        this.maxLinkScore = maxLinkScore;
        this.notWeight = notWeight;
        this.sublinkWeight = sublinkWeight;
    }

    @Override
    public String displayName() {
        return "Goo狗 評分公式";
    }

    @Override
    public String description() {
        return "密度分數 + 查詢分數 + 連結分數 + 子網頁分數，依身份關鍵字權重計算";
    }

    /**
     * 排除結果：
     *   - Exact：標題、摘要、內文都沒有完整詞組
     *   - 查詢詞必須出現：任一個查詢詞（OR 群組內的詞都沒有）沒出現在標題或內文
     * 下載不到內文的網頁不排除（只有短摘要，容易誤刪）。
     * 查詢詞只來自使用者輸入，自動補上的「狗」和身份附加字不受此限。
     */
    @Override
    public boolean accept(ScoringContext ctx, SearchResult r) {
        return rejectReason(ctx, r) == null;
    }

    /** 排除的原因（給使用者看）；不排除回傳 null */
    @Override
    public Rejection rejectReason(ScoringContext ctx, SearchResult r) {
        if (extractor.fetch(r.url()).text().isEmpty()) {
            return null;   // 讀不到內文：不因為摘要太短就排除（網頁已經在快取裡，不會再下載）
        }
        String body = bodyText(r);
        String allText = lower(r.title() + " " + r.snippet() + " " + body);
        for (String phrase : ctx.query().exact()) {
            if (!allText.contains(lower(phrase))) {
                return Rejection.missingPhrase(phrase);
            }
        }
        String titleAndBody = r.title() + " " + body;
        for (List<String> term : ctx.query().requiredGroups()) {   // 單獨打的「怎麼」「如何」不必出現
            if (!SearchQuery.groupIn(term, titleAndBody)) {
                return Rejection.missingTerm(term);
            }
        }
        return null;
    }

    @Override
    public double score(ScoringContext ctx, SearchResult r) {
        String body = bodyText(r);
        LinkTree tree = linkTrees.build(r.url(), ctx.profile());
        return density(ctx, body) + queryScore(ctx, r.title(), body)
                + linkScore(ctx, r.url())    // L（樹已經在快取裡）
                + sublinkScore(ctx, tree);   // S
    }

    // ===== D：密度分數 =====

    /** D = Σₖ clamp( Nₖ × Wₖ ÷ T′ × 100 , −C , C ) */
    double density(ScoringContext ctx, String body) {
        Map<String, Double> weights = dictionary(ctx);
        return density(weights, KeywordMatcher.count(body, weights.keySet()), KeywordMatcher.textLength(body));
    }

    /** 已經數好關鍵字次數時用（子網頁的次數在建連結樹時就數好了） */
    private double density(Map<String, Double> weights, Map<String, Integer> counts, int words) {
        double textLength = Math.max(words, minTextLength);   // T′
        double total = 0;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            int n = entry.getValue();
            Double w = weights.get(entry.getKey());
            if (w == null || w == 0) {
                continue;   // 排除詞：只用來避免誤算，不加不扣
            }
            double perHundredWords = n * w / textLength * 100;
            total += clamp(perHundredWords, -maxPerKeyword, maxPerKeyword);
        }
        return total;
    }

    /**
     * 這次用的字典：身份關鍵字 + 排除詞（權重 0）+ NOT 詞（負權重）。
     * 查詢詞優先：負權重關鍵字和查詢詞重疊（其中一個包含另一個）時，這次權重改成 0，
     * 例如搜尋「貓」時，貓咪、貓砂、貓糧不扣分。NOT 詞是使用者自己要排除的，照樣扣分。
     */
    Map<String, Double> dictionary(ScoringContext ctx) {
        Map<String, Double> weights = new LinkedHashMap<>(ctx.profile().keywords());
        for (Map.Entry<String, Double> entry : weights.entrySet()) {
            if (entry.getValue() < 0 && overlapsQuery(entry.getKey(), ctx.query())) {
                entry.setValue(0.0);
            }
        }
        for (String stopword : ctx.profile().stopwords()) {
            weights.putIfAbsent(stopword, 0.0);
        }
        for (String excluded : ctx.query().not()) {
            weights.put(excluded, notWeight);
        }
        return weights;
    }

    /** 關鍵字和任一個查詢詞重疊：其中一個包含另一個（不分大小寫） */
    private static boolean overlapsQuery(String keyword, SearchQuery query) {
        String k = lower(keyword);
        for (List<String> group : query.groups()) {
            for (String term : group) {
                String t = lower(term);
                if (!t.isEmpty() && (k.contains(t) || t.contains(k))) {
                    return true;
                }
            }
        }
        return false;
    }

    // ===== Q：查詢分數 =====

    /** Q = (1/n) × Σᵢ ( 2·tᵢ + bᵢ ) + a */
    double queryScore(ScoringContext ctx, String title, String body) {
        List<List<String>> terms = ctx.query().groups();
        int n = terms.size();
        if (n == 0) {
            return 0;
        }

        double sum = 0;
        boolean allTermsFound = true;
        for (List<String> term : terms) {
            int inTitle = SearchQuery.groupIn(term, title) ? 1 : 0;
            int inBody = SearchQuery.groupIn(term, body) ? 1 : 0;
            sum += 2 * inTitle + inBody;
            if (inTitle == 0 && inBody == 0) {
                allTermsFound = false;
            }
        }
        int allBonus = (n >= 2 && allTermsFound) ? 1 : 0;   // a
        return sum / n + allBonus;
    }

    // ===== L：連結分數 =====

    /**
     * L = L_max × （相關連結的 1/d 總和）÷（所有連結的 1/d 總和）
     * 連結樹由 LinkTreeBuilder 建立：BFS 展開同網站連結，最多 2 層；
     * 連結文字或網址含身份關鍵字（正權重）就算相關連結。
     */
    double linkScore(ScoringContext ctx, String url) {
        return maxLinkScore * linkTrees.build(url, ctx.profile()).getRelatedRatio();
    }

    // ===== S：子網頁分數（sublink）=====

    /**
     * S = β × Σᵥ ( D(v) ÷ d ) ÷ Σᵥ ( 1 ÷ d )，v 是有下載內文的子網頁；沒有任何子網頁下載成功時 S = 0。
     * D(v) 用子網頁自己的關鍵字次數和字數，權重和這次查詢的 D 一樣（含「查詢詞優先」的調整）。
     */
    double sublinkScore(ScoringContext ctx, LinkTree tree) {
        Map<String, Double> weights = dictionary(ctx);
        double weightedSum = 0;
        double weightTotal = 0;
        for (LinkNode page : tree.fetchedSubpages()) {
            double w = 1.0 / page.getDepth();
            weightedSum += w * density(weights, page.getKeywordCounts(), page.getTextLength());
            weightTotal += w;
        }
        return weightTotal == 0 ? 0 : sublinkWeight * weightedSum / weightTotal;
    }

    // ===== 小工具 =====

    /** 內文：下載得到網頁就用網頁文字，下載失敗就退回用摘要 */
    private String bodyText(SearchResult r) {
        PageContent page = extractor.fetch(r.url());
        return page.text().isEmpty() ? r.snippet() : page.text();
    }

    private static double clamp(double x, double min, double max) {
        return Math.max(min, Math.min(max, x));
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
