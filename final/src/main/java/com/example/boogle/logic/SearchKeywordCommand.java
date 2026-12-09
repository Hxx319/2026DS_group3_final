package com.example.boogle.logic;

import java.util.List;

import com.example.boogle.bo.Keyword;

/**
 * SearchKeywordCommand：對 5 個指定的認養網站排名（signal = S）。
 *
 * 負責：C（搜尋流程）
 */
public class SearchKeywordCommand extends AbstractCommand {

    // 寫在程式裡的 5 個認養網站
    private static final List<Seed> SITES = List.of(
            new Seed("毛起來幸福站", "https://www.muxinpet.com/"),
            new Seed("台灣善牧（認養專區）", "https://www.goodshepherd.org.tw/contents/project_ct?page=1&p_id=2"),
            new Seed("全國動物收容系統（認養公告）", "https://www.pet.gov.tw/AnimalApp/AnnounceMent.aspx?PageType=Adopt"),
            new Seed("PACK 台灣認養地圖", "https://packtw.org/find-a-dog"),
            new Seed("高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));

    /** 回傳 SITES。 */
    @Override
    protected List<Seed> collectSeeds(Keyword... keywords) {
        return SITES;
    }
}
