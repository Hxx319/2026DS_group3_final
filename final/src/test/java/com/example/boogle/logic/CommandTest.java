package com.example.boogle.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Keyword;
import com.example.boogle.service.TavilySearchService;

/** C 的驗收測試：Facade 與 Command。用假的 Tavily，不需要 API key、不耗額度。 */
class CommandTest {

    /** 假的 Tavily：記下收到的查詢，回傳事先準備的結果。 */
    static class FakeTavily extends TavilySearchService {
        String lastQuery;
        RuntimeException failWith;

        @Override
        public Map<String, String> search(String query) {
            lastQuery = query;
            if (failWith != null) throw failWith;
            Map<String, String> results = new LinkedHashMap<>();   // 網址 → 標題，順序就是排名
            for (int i = 1; i <= 10; i++) results.put("http://localhost:1/" + i, "結果 " + i);
            return results;
        }
    }

    @Test
    void facadeRejectsUnknownSignal() {
        Facade f = new Facade(new FakeTavily());
        assertThrows(IllegalArgumentException.class, () -> f.execute("X", new Keyword("狗", 1)));
    }

    @Test
    void tavilyQueryUsesOnlyPositiveKeywordsAndKeepsOriginalOrder() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TavilySearchCommand(tavily).execute(new Keyword("狗", 1), new Keyword("販售", -1));
        assertEquals("狗", tavily.lastQuery);
        assertEquals(8, r.getRanking().size());                       // 只取前 8 筆
        assertEquals("http://localhost:1/1", r.getOriginalOrder().get(0).getUrl());
        assertEquals("結果 1", r.getOriginalOrder().get(0).getName());
    }

    @Test
    @Disabled("C：完成錯誤處理後刪掉這行")
    void tavilyFailureGivesEmptyReportInsteadOfCrashing() {
        FakeTavily tavily = new FakeTavily();
        tavily.failWith = new RuntimeException("401 Unauthorized");
        Report r = new TavilySearchCommand(tavily).execute(new Keyword("狗", 1));
        assertEquals(0, r.getRanking().size());
        assertTrue(r.getSource().contains("無法使用"));
    }
}
