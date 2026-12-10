package com.example.dsfinal.scoring;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 關鍵字字典樹（Trie），用來做「最長匹配」（提案第 3 節 KeywordTrie）。
 *
 * 每個節點代表一個字，從根節點往下走一條路徑就是一個詞，例如加入「狗」「狗狗」「熱狗」後：
 *
 *   (根)
 *    ├─ 狗 ★          ★ = 走到這裡剛好是一個完整的詞
 *    │   └─ 狗 ★
 *    └─ 熱
 *        └─ 狗 ★
 *
 * 比對內文時，從某個位置開始沿著樹往下走，走不下去就停；
 * 途中經過的每個 ★ 都是候選詞，最後經過的 ★ 就是最長的詞。
 * 這樣每個位置只要走一次，不必像以前一樣把每種長度都切出字串再查 HashMap。
 *
 * 比對不分大小寫：加入和查詢時都轉成小寫，但會記住詞原本的寫法。
 */
public final class KeywordTrie {

    /** Trie 的一個節點 */
    private static final class Node {
        /** 下一個字 → 子節點 */
        final Map<Character, Node> children = new HashMap<>();
        /** 走到這裡剛好是一個詞時，記錄詞原本的寫法；不是完整的詞就是 null */
        String word;
    }

    private final Node root = new Node();
    private int size;

    public KeywordTrie() {
    }

    /** 把一群詞一次加進來 */
    public KeywordTrie(Iterable<String> words) {
        for (String word : words) {
            insert(word);
        }
    }

    /** 加入一個詞（空字串忽略；同一個詞加兩次只算一次） */
    public void insert(String word) {
        if (word == null || word.isEmpty()) {
            return;
        }
        Node node = root;
        for (char c : word.toLowerCase(Locale.ROOT).toCharArray()) {
            node = node.children.computeIfAbsent(c, k -> new Node());
        }
        if (node.word == null) {
            size++;
        }
        node.word = word;
    }

    /** 字典裡有幾個詞 */
    public int size() {
        return size;
    }

    /** 這個詞在不在字典裡（不分大小寫） */
    public boolean contains(String word) {
        Node node = find(word.toLowerCase(Locale.ROOT));
        return node != null && node.word != null;
    }

    /**
     * 從 lowerText 的位置 start 開始，沿著 Trie 往下走，
     * 回傳所有剛好是完整詞的長度，由長到短排列；一個都沒有就回傳空清單。
     *
     * @param lowerText 已經轉成小寫的內文
     */
    public List<Integer> matchLengthsAt(String lowerText, int start) {
        List<Integer> lengths = new ArrayList<>();
        Node node = root;
        for (int i = start; i < lowerText.length(); i++) {
            node = node.children.get(lowerText.charAt(i));
            if (node == null) {
                break;   // 走不下去了，後面不可能再有詞
            }
            if (node.word != null) {
                lengths.add(0, i - start + 1);   // 越晚找到越長，放在最前面
            }
        }
        return lengths;
    }

    /** 小寫的詞 → 詞原本的寫法；不在字典裡回傳 null */
    public String original(String lowerWord) {
        Node node = find(lowerWord);
        return node == null ? null : node.word;
    }

    private Node find(String lowerWord) {
        Node node = root;
        for (int i = 0; i < lowerWord.length() && node != null; i++) {
            node = node.children.get(lowerWord.charAt(i));
        }
        return node;
    }
}
