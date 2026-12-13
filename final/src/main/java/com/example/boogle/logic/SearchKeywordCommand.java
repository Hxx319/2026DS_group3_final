package com.example.boogle.logic;

import java.util.List;

import com.example.boogle.bo.Keyword;

/**
 * SearchKeywordCommand：對 5 個指定的認養網站排名（signal = S）。
 *
 * 負責：C（搜尋流程）
 */
public class SearchKeywordCommand extends AbstractCommand {

    /*
     * 寫在程式裡的 5 個認養網站。
     * 12/13 換掉 3 個（見 crawler-verification.txt 的實測）：
     *  - 毛起來幸福站：Java 驗證不了 HTTPS 憑證，永遠下載失敗
     *  - 台灣善牧：網址是兒少中途之家捐款頁，跟狗無關
     *  - 全國動物收容系統：犬隻清單由 JavaScript 載入，爬蟲抓不到
     * 新的 3 個在原始 HTML 就有文字內容。台灣防止虐待動物協會的領養小站以貓為主，
     * 刻意保留當對照組：排名應該把它排在狗的領養網站後面。
     */
    private static final List<Seed> SITES = List.of(
            new Seed("臺北市動物保護處（動物之家）", "https://www.tcapo.gov.taipei/"),
            new Seed("中華民國保護動物協會", "https://www.apatw.org/"),
            new Seed("台灣防止虐待動物協會（領養小站）", "https://www.spca.org.tw/help/adopt"),
            new Seed("PACK 台灣認養地圖", "https://packtw.org/find-a-dog"),
            new Seed("高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));

    /** 回傳 SITES。 */
    @Override
    protected List<Seed> collectSeeds(Keyword... keywords) {
        return SITES;
    }
}
