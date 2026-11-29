package com.example.dsfinal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.profile.Profile;

/** 自動補「狗」（提案第 2 節） */
class QueryExpanderTest {

    private static final Set<String> GENERIC = Set.of("狗", "狗狗", "犬", "dog", "dogs");
    private static final Set<String> DOG_WORDS = Set.of("狗", "狗狗", "犬", "dog", "dogs", "柴犬", "柯基", "corgi");

    private static Profile profile(String suffix) {
        return new Profile("pet-owner", "寵物主人", "",
                Map.of("柴犬", 3.0, "狗", 2.0, "狗狗", 2.0, "dog", 2.0,
                       "美容", 1.0, "寵物美容", 1.0, "飼養", 1.0, "grooming", 1.0, "pet grooming", 1.0,
                       "貓咪", -1.0),
                List.of("熱狗"), "", suffix, "daily", "zh-TW", true);
    }

    @Test
    void queryWithoutDogWordGetsQuotedAndDogAdded() {
        assertEquals("\"貓\" 狗 飼養", QueryExpander.expand("貓", profile("狗 飼養"), GENERIC, DOG_WORDS));
    }

    @Test
    void queryWithDogWordDoesNotAddDogAgain() {
        assertEquals("柴犬 掉毛 飼養", QueryExpander.expand("柴犬 掉毛", profile("狗 飼養"), GENERIC, DOG_WORDS));
        assertEquals("狗狗 飼料", QueryExpander.expand("狗狗 飼料", profile("狗"), GENERIC, DOG_WORDS));
    }

    @Test
    void preciseTopicReplacesDog() {
        assertEquals("\"美容\" 寵物美容 飼養", QueryExpander.expand("美容", profile("狗 飼養"), GENERIC, DOG_WORDS));
        assertEquals("\"grooming\" pet grooming", QueryExpander.expand("grooming", profile("dog"), GENERIC, DOG_WORDS));
    }

    @Test
    void stopwordIsNotADogWord() {
        // 「熱狗」是排除詞，不算「狗」，所以還是會補狗
        assertEquals("\"熱狗\" 狗", QueryExpander.expand("熱狗", profile("狗"), GENERIC, DOG_WORDS));
    }

    @Test
    void advancedSyntaxIsLeftAsIs() {
        assertEquals("貓 OR 兔 狗", QueryExpander.expand("貓 OR 兔", profile("狗"), GENERIC, DOG_WORDS));
        assertEquals("\"貓咪飼養\" 狗", QueryExpander.expand("\"貓咪飼養\"", profile("狗"), GENERIC, DOG_WORDS));
        // 「貓狗大戰」本身就有「狗」，所以不會再補
        assertEquals("\"貓狗大戰\"", QueryExpander.expand("\"貓狗大戰\"", profile("狗"), GENERIC, DOG_WORDS));
        assertEquals("貓 -罐頭 狗", QueryExpander.expand("貓 -罐頭", profile("狗"), GENERIC, DOG_WORDS));
    }

    @Test
    void topicWordsInTheProfileAreNotDogWords() {
        // 健康身份裡「嘔吐」權重 2，但它不是狗字，所以照樣補狗
        Profile health = new Profile("dog-health", "狗狗健康", "", Map.of("嘔吐", 2.0, "症狀", 3.0),
                List.of(), "", "狗 症狀", "health", "zh-TW", true);
        assertEquals("\"嘔吐\" 狗 症狀", QueryExpander.expand("嘔吐", health, GENERIC, DOG_WORDS));
    }

    @Test
    void suffixWithoutGenericWordIsKept() {
        // 「老犬」不是通用狗字，就算查詢有狗字也保留
        assertEquals("柴犬 老犬", QueryExpander.expand("柴犬", profile("老犬"), GENERIC, DOG_WORDS));
        assertEquals("\"美容\" 老犬", QueryExpander.expand("美容", profile("老犬"), GENERIC, DOG_WORDS));
    }
}
