package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.RelatedKeyword;
import com.example.dsfinal.profile.Profile;
import com.example.dsfinal.scoring.SearchQuery;

/** Stage 4 相關關鍵字：文件頻率、排除規則、top-k */
class RelatedKeywordMinerTest {

    private static final Set<String> GENERIC = Set.of("狗", "狗狗", "犬", "dog", "dogs");

    private static Profile profile() {
        Map<String, Double> keywords = new LinkedHashMap<>();
        keywords.put("狗", 3.0);
        keywords.put("柴犬", 3.0);
        keywords.put("飼料", 2.0);
        keywords.put("散步", 1.0);
        keywords.put("疫苗", 2.0);
        keywords.put("貓", -2.0);
        return new Profile("pet-owner", "寵物主人", "", keywords, List.of("熱狗"), "", "狗 飼養", "", "zh-TW", true);
    }

    private static List<String> words(List<RelatedKeyword> list) {
        return list.stream().map(RelatedKeyword::word).toList();
    }

    @Test
    void ordersByPagesThenWeightThenCount() {
        List<String> pages = List.of(
                "柴犬每天要散步，飼料要選好。散步散步散步",
                "柴犬的飼料怎麼挑？散步前也要記得疫苗",
                "柴犬散步時間");
        List<RelatedKeyword> result = RelatedKeywordMiner.mine(
                pages, profile(), SearchQuery.parse("柴犬"), GENERIC, 2, 8);

        // 散步 3 頁；飼料 2 頁（權重 2）；疫苗只有 1 頁 → 不列
        assertEquals(List.of("散步", "飼料"), words(result));
        assertEquals(new RelatedKeyword("散步", 3, 6, 1.0), result.get(0));
    }

    @Test
    void skipsQueryTermsGenericDogWordsNegativeWordsAndStopwords() {
        List<String> pages = List.of("柴犬 狗 貓 熱狗 飼料", "柴犬 狗 貓 熱狗 飼料");
        List<RelatedKeyword> result = RelatedKeywordMiner.mine(
                pages, profile(), SearchQuery.parse("柴"), GENERIC, 2, 8);
        // 柴犬 包含查詢詞「柴」→ 不列；狗是通用狗字；貓負權重；熱狗是排除詞（也不會被算成「狗」）
        assertEquals(List.of("飼料"), words(result));
    }

    @Test
    void notTermsAreAlsoSkipped() {
        List<String> pages = List.of("飼料 散步", "飼料 散步");
        assertEquals(List.of("散步"), words(RelatedKeywordMiner.mine(
                pages, profile(), SearchQuery.parse("柴犬 -飼料"), GENERIC, 2, 8)));
    }

    @Test
    void keepsOnlyTopK() {
        List<String> pages = List.of("飼料 散步 疫苗", "飼料 散步 疫苗");
        // 三個都在 2 頁出現：權重 2 的飼料、疫苗勝過權重 1 的散步；同分照字串排
        List<RelatedKeyword> result = RelatedKeywordMiner.mine(
                pages, profile(), SearchQuery.parse("柴犬"), GENERIC, 2, 2);
        assertEquals(List.of("疫苗", "飼料"), words(result));
    }

    @Test
    void withOnlyOnePageMinPagesIsRelaxed() {
        List<RelatedKeyword> result = RelatedKeywordMiner.mine(
                List.of("飼料"), profile(), SearchQuery.parse("柴犬"), GENERIC, 2, 8);
        assertEquals(List.of("飼料"), words(result));
    }

    @Test
    void noPagesGivesNothing() {
        assertTrue(RelatedKeywordMiner.mine(List.of(), profile(), SearchQuery.parse("柴犬"), GENERIC, 2, 8).isEmpty());
    }
}
