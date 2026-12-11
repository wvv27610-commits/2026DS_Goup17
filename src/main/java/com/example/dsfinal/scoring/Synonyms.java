package com.example.dsfinal.scoring;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.io.ClassPathResource;

/**
 * 同義詞（src/main/resources/synonyms.txt）：一行一組，同一行的詞當成一樣。
 *
 * 用途：判斷「查詢詞有沒有出現在網頁裡」時，查詢詞換成同義詞出現也算。
 * 例如查「柴犬掉毛」時，寫「柴犬換毛期」的網頁也算有出現（variants 會產生「柴犬換毛」）。
 */
public final class Synonyms {

    private static final String FILE = "synonyms.txt";
    /** 一個查詢詞最多產生幾種說法（同時含很多同義詞時避免爆量） */
    private static final int MAX_VARIANTS = 24;

    public static final Synonyms NONE = new Synonyms(List.of());

    private static volatile Synonyms defaults;

    /** 每組的詞（小寫），組內照長度由長到短排：先換長的，「柯基犬」才不會被當成「柯基」+「犬」 */
    private final List<List<String>> groups;
    /** 算過的查詢詞（同一個查詢會對每筆結果判斷好幾次） */
    private final Map<String, List<String>> cache = new ConcurrentHashMap<>();

    private Synonyms(List<List<String>> groups) {
        this.groups = groups;
    }

    /** 專案的同義詞表（第一次用到時讀檔；讀不到就當作沒有同義詞） */
    public static Synonyms defaults() {
        Synonyms s = defaults;
        if (s == null) {
            synchronized (Synonyms.class) {
                if (defaults == null) {
                    defaults = load();
                }
                s = defaults;
            }
        }
        return s;
    }

    private static Synonyms load() {
        try (InputStream in = new ClassPathResource(FILE).getInputStream()) {
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return NONE;
        }
    }

    /** 解析同義詞表：一行一組，用逗號（全形、半形、頓號都可以）分隔；# 開頭是註解 */
    public static Synonyms parse(String text) {
        List<List<String>> groups = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            Set<String> words = new LinkedHashSet<>();
            for (String part : trimmed.split("[,，、]")) {
                String word = part.strip().toLowerCase(Locale.ROOT);
                if (!word.isEmpty()) {
                    words.add(word);
                }
            }
            if (words.size() >= 2) {
                List<String> group = new ArrayList<>(words);
                group.sort(Comparator.comparingInt(String::length).reversed());
                groups.add(List.copyOf(group));
            }
        }
        return new Synonyms(List.copyOf(groups));
    }

    /**
     * 一個查詢詞（小寫）的各種說法，第一個是原本的詞。
     * 詞裡含有某組的同義詞時，換成同組的其他詞，例如「柴犬掉毛」→「柴犬換毛」「柴柴掉毛」…
     */
    public List<String> variants(String lowerWord) {
        if (cache.size() > 2000) {
            cache.clear();
        }
        return cache.computeIfAbsent(lowerWord, this::compute);
    }

    private List<String> compute(String lowerWord) {
        Set<String> result = new LinkedHashSet<>();
        result.add(lowerWord);
        for (List<String> group : groups) {
            List<String> current = new ArrayList<>(result);
            for (String word : current) {
                for (String member : group) {
                    if (!word.contains(member)) {
                        continue;
                    }
                    for (String other : group) {
                        if (!other.equals(member) && result.size() < MAX_VARIANTS) {
                            result.add(word.replace(member, other));
                        }
                    }
                    break;   // 這組只換最長的那個
                }
            }
        }
        return List.copyOf(result);
    }
}
