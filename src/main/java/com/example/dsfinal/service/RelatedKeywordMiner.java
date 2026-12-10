package com.example.dsfinal.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import com.example.dsfinal.model.RelatedKeyword;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.scoring.KeywordMatcher;
import com.example.dsfinal.scoring.SearchQuery;

/**
 * 相關關鍵字（Stage 4 語意分析）：從排序後前幾名網頁的內文，找出「很多網頁都提到」的身份關鍵字。
 *
 * 做法：
 *   1. 每個網頁用 KeywordMatcher（Trie 最長匹配）數身份關鍵字出現幾次
 *   2. 用 HashMap 累計每個詞的文件頻率 df（出現在幾個網頁）和總次數
 *   3. 去掉：負權重詞、排除詞、和查詢詞重疊的詞（搜「柴犬」不會建議「柴犬」）、通用狗字（狗、dog）
 *   4. 只留 df ≥ minPages 的詞（只有一個網頁提到的可能是巧合）
 *   5. 用大小為 k 的 min-heap（PriorityQueue）取前 k 名：df 多的先 → 權重高的先 → 總次數多的先
 *
 * 前端把這些詞顯示成按鈕，按下去就用「原本的查詢 + 這個詞」再搜尋一次。
 */
public final class RelatedKeywordMiner {

    /** 排序：df 多的先 → 權重高的先 → 總次數多的先 → 字串小的先（結果固定，方便測試） */
    static final Comparator<RelatedKeyword> BEST_FIRST = Comparator
            .comparingInt(RelatedKeyword::pages).reversed()
            .thenComparing(Comparator.comparingDouble(RelatedKeyword::weight).reversed())
            .thenComparing(Comparator.comparingInt(RelatedKeyword::count).reversed())
            .thenComparing(RelatedKeyword::word);

    private RelatedKeywordMiner() {
    }

    /**
     * @param texts    前幾名結果的內文（已排序，呼叫端決定取幾筆）
     * @param profile  目前的身份（已換成這次的語言）
     * @param query    使用者的查詢
     * @param excluded 不要建議的詞（通用狗字等，不分大小寫）
     * @param minPages 至少出現在幾個網頁
     * @param limit    最多回傳幾個
     */
    public static List<RelatedKeyword> mine(List<String> texts, Profile profile, SearchQuery query,
                                            Set<String> excluded, int minPages, int limit) {
        if (texts.isEmpty() || limit <= 0) {
            return List.of();
        }

        // 字典要包含所有關鍵字和排除詞，最長匹配才不會把「熱狗」算成「狗」
        Set<String> dictionary = new LinkedHashSet<>(profile.keywords().keySet());
        dictionary.addAll(profile.stopwords());

        Map<String, Integer> pages = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (String text : texts) {
            for (Map.Entry<String, Integer> e : KeywordMatcher.count(text, dictionary).entrySet()) {
                pages.merge(e.getKey(), 1, Integer::sum);
                counts.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }

        // min-heap：堆頂是目前 k 個裡「最差」的，新的詞比它好就換掉
        PriorityQueue<RelatedKeyword> heap = new PriorityQueue<>(BEST_FIRST.reversed());
        int needPages = Math.min(minPages, texts.size());
        for (Map.Entry<String, Integer> e : pages.entrySet()) {
            String word = e.getKey();
            Double weight = profile.keywords().get(word);
            if (weight == null || weight <= 0 || e.getValue() < needPages
                    || isExcluded(word, excluded) || overlapsQuery(word, query)) {
                continue;
            }
            heap.offer(new RelatedKeyword(word, e.getValue(), counts.get(word), weight));
            if (heap.size() > limit) {
                heap.poll();
            }
        }

        List<RelatedKeyword> top = new ArrayList<>(heap);
        top.sort(BEST_FIRST);
        return Collections.unmodifiableList(top);
    }

    private static boolean isExcluded(String word, Set<String> excluded) {
        return excluded.contains(word.toLowerCase(Locale.ROOT));
    }

    /** 和任一個查詢詞（含 NOT 詞）重疊：其中一個包含另一個（不分大小寫） */
    static boolean overlapsQuery(String word, SearchQuery query) {
        String w = word.toLowerCase(Locale.ROOT);
        List<String> terms = new ArrayList<>(query.not());
        for (List<String> group : query.groups()) {
            terms.addAll(group);
        }
        for (String term : terms) {
            String t = term.toLowerCase(Locale.ROOT);
            if (!t.isEmpty() && (w.contains(t) || t.contains(w))) {
                return true;
            }
        }
        return false;
    }
}
