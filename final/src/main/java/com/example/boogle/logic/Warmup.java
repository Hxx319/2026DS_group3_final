package com.example.boogle.logic;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.example.boogle.bo.Keyword;
import com.example.boogle.service.AdoptOpenData;
import com.example.boogle.service.HTMLHandler;

/**
 * Warmup：網站啟動後，在背景每 INTERVAL_MIN 分鐘把常用的網頁先抓好放進快取。
 *
 * 為什麼能加速：常用領養網站的清單固定，和搜尋字無關，所以先抓好，搜尋時就不用再等這幾個網站。
 * Tavily 找到的其他網站每次不同，仍要等網路下載。
 * 快取（HTMLHandler）保留 30 分鐘，比預先抓取的間隔長，所以快取不會空掉。
 *
 * 抓的東西：
 *  1. 常用領養網站（見 AdoptionSites；用一次真的搜尋把它們全部走過一遍，不會呼叫 Tavily）
 *  2. 農業部開放資料：全國第一頁＋每個縣市一頁（各縣市每 20 分鐘才查一次，對政府網站負擔很小）
 *
 * boogle.warmup=false 可以關掉（mock、eval 模式和測試都關掉）。
 */
@Component
public class Warmup {
    static final int INTERVAL_MIN = 20;

    private final boolean enabled;
    private ScheduledExecutorService timer;

    public Warmup(@Value("${boogle.warmup:true}") boolean enabled) {
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!enabled) return;
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "boogle-warmup");
            t.setDaemon(true);                 // 不會擋住程式結束
            return t;
        });
        timer.scheduleWithFixedDelay(Warmup::runOnce, 0, INTERVAL_MIN, TimeUnit.MINUTES);
    }

    /** 抓一輪；出錯只記錄，下一輪再試。 */
    static void runOnce() {
        long start = System.currentTimeMillis();
        try {
            new AbstractCommand() {
                @Override
                protected java.util.List<Seed> collectSeeds(Keyword... keywords) {
                    return AdoptionSites.all();
                }
            }.execute(new Keyword("領養", 1));
            HTMLHandler h = new HTMLHandler();
            int ok = 0;
            for (String url : AdoptOpenData.warmUrls()) {
                if (!h.getData(url).isEmpty()) ok++;
            }
            System.out.println("[預先抓取] 完成：常用領養網站＋開放資料 " + ok + "/" + AdoptOpenData.warmUrls().size()
                    + " 頁，用了 " + (System.currentTimeMillis() - start) / 1000 + " 秒");
        } catch (RuntimeException e) {
            System.err.println("[預先抓取] 失敗：" + e.getMessage());
        }
    }
}
