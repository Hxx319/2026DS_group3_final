package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.List;

/**
 * BoManager：管理本次搜尋所有網站的 Tree，並負責排名。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › BoManager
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

    /** Command 呼叫以取得 Bo：依總分由高到低排序後回傳（使用 QuickSort）。 */
    public synchronized List<Tree> getBo() {
        List<Tree> result = new ArrayList<>(boPool);
        if (result.size() > 1) {
            quickSort(result, 0, result.size() - 1);
        }
        return result;
    }

    /** QuickSort 主遞迴函式（降冪排列）。 */
    private void quickSort(List<Tree> list, int low, int high) {
        if (low < high) {
            int pivotIdx = partition(list, low, high);
            quickSort(list, low, pivotIdx - 1);
            quickSort(list, pivotIdx + 1, high);
        }
    }

    /** Lomuto 分割法：將排名應該在 pivot 前面的元素移到左側。 */
    private int partition(List<Tree> list, int low, int high) {
        Tree pivot = list.get(high);
        int i = low - 1;
        for (int j = low; j < high; j++) {
            if (comesBefore(list.get(j), pivot)) {
                i++;
                swap(list, i, j);
            }
        }
        swap(list, i + 1, high);
        return i + 1;
    }

    /** 判斷 a 是否應排在 b 前面：總分高者優先；同分時 bestPage 的 ownScore 高者優先。 */
    private boolean comesBefore(Tree a, Tree b) {
        int scoreCmp = Double.compare(a.getScore(), b.getScore());
        if (scoreCmp != 0) {
            return scoreCmp > 0;
        }
        return Double.compare(a.bestPage().ownScore(), b.bestPage().ownScore()) > 0;
    }

    private void swap(List<Tree> list, int i, int j) {
        if (i != j) {
            Tree temp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, temp);
        }
    }
}