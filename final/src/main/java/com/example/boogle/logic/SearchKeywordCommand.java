package com.example.boogle.logic;

import java.util.List;

import com.example.boogle.bo.Keyword;

/**
 * SearchKeywordCommand：對 7 個指定的網站排名（signal = S）。
 *
 * 負責：C（搜尋流程）
 */
public class SearchKeywordCommand extends AbstractCommand {

    /*
     * 寫在程式裡的 7 個網站：5 個領養網站，加上 2 個對照組（見最後兩行）。
     * 12/13 換掉 3 個（見 crawler-verification.txt 的實測）：
     *  - 毛起來幸福站：Java 驗證不了 HTTPS 憑證，永遠下載失敗
     *  - 台灣善牧：網址是兒少中途之家捐款頁，跟狗無關
     *  - 全國動物收容系統：犬隻清單由 JavaScript 載入，爬蟲抓不到
     * 新的 3 個在原始 HTML 就有文字內容。台灣防止虐待動物協會的領養小站以貓為主，
     * 刻意保留當對照組：排名應該把它排在狗的領養網站後面。
     */
    /** 5 個領養網站。Tavily 模式搜尋領養時，也會把它們加進候選名單（見 TavilySearchCommand）。 */
    public static final List<Seed> ADOPTION_SITES = List.of(
            new Seed("臺北市動物保護處（動物之家）", "https://www.tcapo.gov.taipei/"),
            new Seed("中華民國保護動物協會", "https://www.apatw.org/"),
            new Seed("台灣防止虐待動物協會（領養小站）", "https://www.spca.org.tw/help/adopt"),
            new Seed("PACK 台灣認養地圖", "https://packtw.org/find-a-dog"),
            new Seed("高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));

    /** 專門送養貓的網站。Tavily 模式搜尋貓的領養時，也會加進候選名單。 */
    public static final List<Seed> CAT_ADOPTION_SITES = List.of(
            new Seed("台灣認養地圖（貓咪送養）", "https://www.meetpets.org.tw/pets/cat"));

    private static final List<Seed> SITES = concat(ADOPTION_SITES, List.of(
            // 對照組 1：只送養貓。搜「貓」時應該排前面，搜「狗」時應該排後面
            CAT_ADOPTION_SITES.get(0),
            // 對照組 2：賣幼犬的寵物店，「犬」「寶寶」很多但沒有送養、收容這類領養的詞，應該排在領養網站後面
            new Seed("天晴寵物殿堂（幼犬買賣）", "https://www.sunny-puppy.com/")));

    private static List<Seed> concat(List<Seed> a, List<Seed> b) {
        List<Seed> all = new java.util.ArrayList<>(a);
        all.addAll(b);
        return List.copyOf(all);
    }

    /** 回傳 SITES。 */
    @Override
    protected List<Seed> collectSeeds(Keyword... keywords) {
        return SITES;
    }
}
