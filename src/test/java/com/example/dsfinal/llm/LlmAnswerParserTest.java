package com.example.dsfinal.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** LLM 不一定照格式回答：各種寫法都要拆得出網址 */
class LlmAnswerParserTest {

    @Test
    void requestedFormat() {
        List<LlmItem> items = LlmAnswerParser.parse("""
                以下是相關網頁：
                1. 柴犬飼養指南 | https://dog.example.com/shiba | 介紹柴犬個性和照顧方式
                2. 柴犬掉毛怎麼辦 | https://pet.example.org/a?b=1 | 換毛季的整理（不確定）

                柴犬是日本犬種……
                """, 10);
        assertEquals(2, items.size());
        assertEquals(new LlmItem(1, "柴犬飼養指南", "https://dog.example.com/shiba", "介紹柴犬個性和照顧方式", false), items.get(0));
        assertEquals("https://pet.example.org/a?b=1", items.get(1).url());
        assertTrue(items.get(1).unsure());
    }

    @Test
    void markdownLinksBoldAndOtherNumbering() {
        List<LlmItem> items = LlmAnswerParser.parse("""
                1) **[Shiba Inu Care](https://www.akc.org/shiba/)** - complete guide.
                - 2、`https://example.com/x`，詳細說明。
                3：Dog food tips https://example.net/food (unsure)
                """, 10);
        assertEquals(3, items.size());
        assertEquals("Shiba Inu Care", items.get(0).title());
        assertEquals("https://www.akc.org/shiba/", items.get(0).url());
        assertEquals("https://example.com/x", items.get(1).url());       // 中文逗號不算網址
        assertEquals(2, items.get(1).rank());
        assertEquals("Dog food tips", items.get(2).title());
        assertTrue(items.get(2).unsure());
        assertFalse(items.get(0).unsure());
    }

    @Test
    void duplicatesAndLimit() {
        String answer = "1. A https://a.com\n2. A again https://a.com\n3. B https://b.com.\n4. C https://c.com";
        List<LlmItem> items = LlmAnswerParser.parse(answer, 2);
        assertEquals(List.of("https://a.com", "https://b.com"), items.stream().map(LlmItem::url).toList());
    }

    @Test
    void noUrlsMeansNoItems() {
        assertTrue(LlmAnswerParser.parse("抱歉，我無法提供網址。", 10).isEmpty());
        assertTrue(LlmAnswerParser.parse(null, 10).isEmpty());
    }
}
