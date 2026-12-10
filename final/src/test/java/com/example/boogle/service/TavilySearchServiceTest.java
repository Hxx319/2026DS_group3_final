package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** C 的測試：TavilySearchService 的錯誤訊息與快取 key。不連網、不耗額度。 */
class TavilySearchServiceTest {

    @Test
    void disabledReturnsEmptyWithoutCallingTavily() {
        TavilySearchService s = new TavilySearchService();
        s.configure(false, "");
        assertTrue(s.search("狗").isEmpty());
    }

    @Test
    void missingKeyGivesClearMessage() {
        TavilySearchService s = new TavilySearchService();
        s.configure(true, "  ");
        TavilySearchService.TavilyUnavailableException e =
                assertThrows(TavilySearchService.TavilyUnavailableException.class, () -> s.search("狗"));
        assertTrue(e.getMessage().contains("TAVILY_API_KEY"));
    }

    @Test
    void sameQueryWithDifferentSpacingSharesCache() {
        assertEquals(TavilySearchService.normalize("領養狗  台北"), TavilySearchService.normalize(" 領養狗 台北 "));
        assertEquals(TavilySearchService.normalize("Shiba 送養"), TavilySearchService.normalize("shiba 送養"));
    }

    @Test
    void statusCodesAreExplained() {
        assertTrue(TavilySearchService.describeStatus(401).contains("金鑰"));
        assertTrue(TavilySearchService.describeStatus(432).contains("額度"));
        assertTrue(TavilySearchService.describeStatus(503).contains("伺服器"));
    }
}
