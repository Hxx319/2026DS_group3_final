package com.example.boogle.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Keyword;
import com.example.boogle.logic.Facade;
import com.example.boogle.service.TavilySearchService;

/** D 的驗收測試：SearchController.parseInput()。 */
@Disabled("D：完成 parseInput() 後刪掉這行")
class SearchControllerTest {

    private final SearchController c = new SearchController(new Facade(new TavilySearchService()));

    @Test
    void quotedPhraseIsOneKeyword() {
        Keyword[] ks = c.parseInput("\"流浪 動物\" 狗");
        assertEquals(2, ks.length);
        assertEquals("流浪 動物", ks[0].getName());
        assertEquals("狗", ks[1].getName());
    }

    @Test
    void fullWidthQuotesAndCornerBracketsWork() {
        assertEquals("流浪 動物", c.parseInput("「流浪 動物」")[0].getName());
        assertEquals("流浪 動物", c.parseInput("“流浪 動物”")[0].getName());
    }

    @Test
    void repeatedKeywordAppearsOnce() {
        assertEquals(2, c.parseInput("狗 送養 狗").length);
    }

    @Test
    void blankInputGivesNoKeywords() {
        assertEquals(0, c.parseInput("   ").length);
    }
}
