package com.example.boogle.web;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Tavily 搜尋次數上限，保護 Tavily 額度：
 *  - 每個 IP 每小時最多 perHour 次
 *  - 全部使用者加起來每天（滾動 24 小時）最多 perDay 次
 * 上限設成 0 或負數代表不限制。只存在記憶體，網站重新啟動就重算。
 */
public class SearchLimiter {
    static final long HOUR_MS = 60L * 60 * 1000;
    static final long DAY_MS = 24 * HOUR_MS;

    private final int perHour;
    private final int perDay;
    private final Map<String, Deque<Long>> byIp = new HashMap<>();
    private final Deque<Long> all = new ArrayDeque<>();

    public SearchLimiter(int perHour, int perDay) {
        this.perHour = perHour;
        this.perDay = perDay;
    }

    /** 結果。allowed 為 false 時，reason 是給使用者看的說明。 */
    public record Result(boolean allowed, String reason) {}

    /** 試著記一次搜尋；超過上限就不記，回傳不允許。 */
    public synchronized Result tryAcquire(String ip, long now) {
        drop(all, now - DAY_MS);
        Deque<Long> mine = byIp.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayDeque<>());
        drop(mine, now - HOUR_MS);
        if (perDay > 0 && all.size() >= perDay) {
            return new Result(false, "今天的 Tavily 搜尋次數已經用完（全站每天 " + perDay + " 次），請改用「指定網站」模式。");
        }
        if (perHour > 0 && mine.size() >= perHour) {
            return new Result(false, "你這一小時已經搜尋 " + perHour + " 次了，請稍後再試，或改用「指定網站」模式。");
        }
        mine.addLast(now);
        all.addLast(now);
        if (byIp.size() > 10_000) byIp.values().removeIf(Deque::isEmpty);   // 避免記憶體一直變大
        return new Result(true, "");
    }

    private static void drop(Deque<Long> times, long before) {
        while (!times.isEmpty() && times.peekFirst() <= before) times.pollFirst();
    }
}
