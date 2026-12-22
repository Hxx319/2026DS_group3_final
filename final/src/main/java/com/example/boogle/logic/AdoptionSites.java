package com.example.boogle.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * AdoptionSites：常用的領養網站清單。
 * 搜尋領養時和 Tavily 的結果一起排名（見 TavilySearchCommand），也會在背景預先抓好（見 Warmup）。
 *
 * 負責：C（搜尋流程）
 */
public final class AdoptionSites {
    private AdoptionSites() {}

    /** 5 個領養網站，搜尋領養時一律加入。 */
    public static final List<Seed> COMMON = List.of(
            new Seed("臺北市動物保護處（動物之家）", "https://www.tcapo.gov.taipei/"),
            new Seed("中華民國保護動物協會", "https://www.apatw.org/"),
            new Seed("台灣防止虐待動物協會（領養小站）", "https://www.spca.org.tw/help/adopt"),
            new Seed("PACK 台灣認養地圖", "https://packtw.org/find-a-dog"),
            new Seed("高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));

    /** 專門送養貓的網站，搜尋字提到貓（或狗貓都沒提）時加入。 */
    public static final List<Seed> CAT = List.of(
            new Seed("台灣認養地圖（貓咪送養）", "https://www.meetpets.org.tw/pets/cat"));

    /** 全部常用領養網站。 */
    public static List<Seed> all() {
        List<Seed> sites = new ArrayList<>(COMMON);
        sites.addAll(CAT);
        return sites;
    }
}
