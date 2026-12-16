package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * AnimalRanker：用「關鍵字次數 × 權重」幫每隻動物計分，再用 heap 取出前 K 名。
 *
 * 計分和網站用同一套關鍵字（使用者的權重、預設的領養詞、品種 ×4、縣市 ×4、寵物店扣分詞），
 * 每個詞一樣最多算 Keyword.MAX_COUNTED 次。計分文字是卡片內容加上所在網頁的標題。
 *
 * 篩選：
 *  - 只找一種動物時，看得出是另一種的動物不列
 *  - 搜尋字有縣市時，看得出在別的縣市的動物不列（看不出縣市的照常列）
 *  - 總分小於 0 的不列（例如寵物店）
 *  - 同一個來源最多 MAX_PER_SOURCE 隻，避免卡片被同一個網站洗版
 */
public final class AnimalRanker {
    private AnimalRanker() {}

    /** 結果頁最多顯示幾隻。 */
    public static final int TOP_K = 12;
    /** 同一個來源最多幾隻。 */
    static final int MAX_PER_SOURCE = 6;

    /** 分數高的排前面；同分時有照片的優先。 */
    static final Comparator<Animal> BETTER_FIRST = Comparator
            .comparingDouble(Animal::getScore).reversed()
            .thenComparing(a -> a.getPhoto() == null);

    public static List<Animal> rank(List<Animal> animals, List<Keyword> keywords, int k) {
        Set<Species> wanted = Species.wantedBy(keywords);
        String wantedCity = null;
        for (Keyword kw : keywords) {
            if (kw.isCity() && kw.getWeight() > 0) { wantedCity = kw.getName(); break; }
        }

        // heap：依分數排的優先佇列，每次 poll 出目前分數最高的
        PriorityQueue<Animal> heap = new PriorityQueue<>(BETTER_FIRST);
        for (Animal a : animals) {
            if (!speciesOk(a, wanted) || !cityOk(a, wantedCity)) continue;
            a.setScore(score(a, keywords));
            if (a.getScore() < 0) continue;
            heap.add(a);
        }

        List<Animal> top = new ArrayList<>();
        Map<String, Integer> perSource = new HashMap<>();
        java.util.Set<String> seenLinks = new java.util.HashSet<>();
        while (!heap.isEmpty() && top.size() < k) {
            Animal a = heap.poll();
            int used = perSource.getOrDefault(a.getSource(), 0);
            if (used >= MAX_PER_SOURCE) continue;
            String key = a.getLink() + "|" + a.getName();          // 同一隻不重複
            if (!seenLinks.add(key)) continue;
            perSource.put(a.getSource(), used + 1);
            top.add(a);
        }
        return top;
    }

    /** 每個關鍵字在動物文字裡出現幾次 × 權重（每個詞最多算 10 次）。 */
    static double score(Animal a, List<Keyword> keywords) {
        double s = 0;
        for (Keyword k : keywords) {
            Keyword c = k.copy();
            c.countIn(a.getText());
            s += c.getScore();
        }
        return s;
    }

    private static boolean speciesOk(Animal a, Set<Species> wanted) {
        if (wanted.size() != 1) return true;
        if (a.getSpecies() == null) return false;        // 只找狗（或只找貓）時，不知道是什麼的不顯示
        Species s = "狗".equals(a.getSpecies()) ? Species.DOG : Species.CAT;
        return wanted.contains(s);
    }

    private static boolean cityOk(Animal a, String wantedCity) {
        // 有指定縣市時，只顯示確定在那個縣市的；不知道在哪的不顯示
        return wantedCity == null || wantedCity.equals(a.getCity());
    }
}
