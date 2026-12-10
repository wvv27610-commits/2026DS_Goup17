package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Stage 4 相關搜尋：拿掉我們自動加上的字、去重複 */
class RelatedSearchCleanerTest {

    private static final Set<String> ADDED = Set.of("狗", "dog", "飼養");

    @Test
    void removesWordsWeAddedButKeepsTheUsersOwn() {
        List<String> related = List.of("柴犬 狗 飼養 注意事項", "柴犬飼養", "Dog 柴犬 價格");
        assertEquals(List.of("柴犬 注意事項", "柴犬飼養", "柴犬 價格"),
                RelatedSearchCleaner.clean(related, "柴犬", ADDED, 8));
        // 使用者自己輸入了「飼養」就不拿掉
        assertEquals(List.of("柴犬 飼養 注意事項"),
                RelatedSearchCleaner.clean(List.of("柴犬 狗 飼養 注意事項"), "柴犬 飼養", ADDED, 8));
    }

    @Test
    void dropsEmptySameAsQueryAndDuplicates() {
        List<String> related = List.of("狗 飼養", "柴犬 狗", "柴犬 價格", "柴犬  價格 飼養", "柴犬 美容");
        assertEquals(List.of("柴犬 價格", "柴犬 美容"), RelatedSearchCleaner.clean(related, "柴犬", ADDED, 8));
    }

    @Test
    void respectsLimit() {
        List<String> related = List.of("a", "b", "c", "d");
        assertEquals(List.of("a", "b"), RelatedSearchCleaner.clean(related, "x", ADDED, 2));
    }
}
