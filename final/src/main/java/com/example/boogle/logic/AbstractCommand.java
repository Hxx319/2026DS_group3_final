package com.example.boogle.logic;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.example.boogle.bo.BoManager;
import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Tree;
import com.example.boogle.service.HTMLHandler;

/**
 * AbstractCommand：Command Pattern 的抽象命令。
 * execute() 採用 Template Method，把一次搜尋固定為五個步驟，子類別只決定「要排名哪些網站」。
 *
 * 負責：C（搜尋流程）    對應報告：3.4 Task › AbstractCommand & SearchKeywordCommand
 *
 * TODO(C)
 *  [ ] 步驟 2 改成多個網站平行建樹（ExecutorService），一個網站慢或失敗不拖住其他網站
 *  [ ] 單一網站建樹出錯時，印出錯誤但繼續處理其他網站
 */
public abstract class AbstractCommand {

    // 存放本次搜尋建好的 Tree
    protected final BoManager boManager = new BoManager();
    // 下載與解析網頁
    protected final HTMLHandler html = new HTMLHandler();

    /** 依序執行五個步驟，子類別不能改順序。 */
    public final Report execute(Keyword... keywords) {
        long start = System.currentTimeMillis();
        List<Keyword> kws = Arrays.asList(keywords);

        // 1. 取得要排名的網站（由子類別實作）
        List<Seed> seeds = collectSeeds(keywords);

        // 2. 每個網站建一棵 Tree，呼叫 buildTree() 後放入 BoManager
        boManager.clear();
        for (Seed seed : seeds) {
            Tree tree = new Tree(seed.getName(), seed.getUrl(), kws);
            tree.buildTree(html);
            boManager.add(tree);
        }

        // 3. BoManager.getBo()：依總分排名
        List<Tree> ranking = boManager.getBo();

        // 4. 取得相關搜尋（預設為空）
        List<String> related = relatedTerms();

        // 5. 打包成 Report 回傳
        return new Report(ranking, related, sourceName(), kws, System.currentTimeMillis() - start, seeds);
    }

    /** 由子類別決定要排名的網站。 */
    protected abstract List<Seed> collectSeeds(Keyword... keywords);

    /** 預設回傳空清單，需要時由子類別覆寫。 */
    protected List<String> relatedTerms() {
        return Collections.emptyList();
    }

    /** 顯示在畫面上的資料來源。 */
    protected String sourceName() {
        return "指定網站";
    }
}
