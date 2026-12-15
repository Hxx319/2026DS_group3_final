package com.example.boogle.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SearchLimiterTest {

    @Test
    void perIpLimitResetsAfterAnHour() {
        SearchLimiter l = new SearchLimiter(2, 100);
        assertTrue(l.tryAcquire("1.1.1.1", 0).allowed());
        assertTrue(l.tryAcquire("1.1.1.1", 1).allowed());
        assertFalse(l.tryAcquire("1.1.1.1", 2).allowed());              // 第 3 次被擋
        assertTrue(l.tryAcquire("2.2.2.2", 3).allowed());               // 別人不受影響
        assertTrue(l.tryAcquire("1.1.1.1", SearchLimiter.HOUR_MS + 1).allowed());   // 一小時後恢復
    }

    @Test
    void dailyLimitCoversEveryone() {
        SearchLimiter l = new SearchLimiter(100, 3);
        assertTrue(l.tryAcquire("a", 0).allowed());
        assertTrue(l.tryAcquire("b", 0).allowed());
        assertTrue(l.tryAcquire("c", 0).allowed());
        assertFalse(l.tryAcquire("d", 0).allowed());
        assertTrue(l.tryAcquire("d", SearchLimiter.DAY_MS + 1).allowed());
    }

    @Test
    void zeroMeansNoLimit() {
        SearchLimiter l = new SearchLimiter(0, 0);
        for (int i = 0; i < 1000; i++) assertTrue(l.tryAcquire("a", i).allowed());
    }
}
