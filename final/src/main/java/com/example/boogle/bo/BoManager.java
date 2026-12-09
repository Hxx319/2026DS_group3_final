package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.List;

/**
 * BoManager：管理本次搜尋所有網站的 Tree，並負責排名。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › BoManager
 *
 * TODO(A)
 *  [ ] getBo()：依總分由高到低排序；同分時 bestPage 的 ownScore 高者在前
 *  [ ] 排序自己實作（例如 QuickSort），不要用 List.sort 或 Collections.sort：
 *      這是資料結構課，報告和 Demo 要能說明用了什麼演算法
 */
public class BoManager {
    // 存放本次搜尋所有網站的 Tree
    private final List<Tree> boPool = new ArrayList<>();

    /** Command 建好樹後放入（之後可能多個網站同時建樹，所以加 synchronized）。 */
    public synchronized void add(Tree tree) {
        boPool.add(tree);
    }

    /** 新搜尋前清空上一輪結果。 */
    public synchronized void clear() {
        boPool.clear();
    }

    /** Command 呼叫以取得 Bo：依總分排序後回傳。 */
    public synchronized List<Tree> getBo() {
        // TODO(A)：自己實作排序
        return new ArrayList<>(boPool);
    }
}
