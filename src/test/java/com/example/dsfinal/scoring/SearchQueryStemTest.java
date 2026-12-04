package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 查詢詞必須出現：俄文、英文的詞形變化也要算 */
class SearchQueryStemTest {

    @Test
    void inflectedFormsCount() {
        assertTrue(SearchQuery.groupIn(List.of("собака"), "Лучший корм для собак"));
        assertTrue(SearchQuery.groupIn(List.of("puppy"), "Feeding puppies"));
        assertTrue(SearchQuery.groupIn(List.of("Собака"), "СОБАКИ"));
    }

    @Test
    void shortWordsAndChineseThaiAreNotStemmed() {
        assertFalse(SearchQuery.groupIn(List.of("柴犬"), "柴"));
        assertFalse(SearchQuery.groupIn(List.of("สุนัข"), "สุนั"));
        assertFalse(SearchQuery.groupIn(List.of("dogs"), "dog"));
    }
}
