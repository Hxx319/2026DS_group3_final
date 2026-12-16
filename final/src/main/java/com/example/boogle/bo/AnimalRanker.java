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
 *  - 搜尋字有品種（柴犬、英短…）時，只列提到這個品種的
 *  - 搜尋字有毛色（黑色、白貓、🖤🐱…）時，只列確定是這個顏色的（見 Coat）
 *  - 搜尋字有年紀（幼犬、3歲以下、老年…）時，只列年紀符合的，看不出年紀的不列（見 Age）
 *  - 總分小於 0 的不列（例如寵物店）
 *  - 同一個來源最多 MAX_PER_SOURCE 隻，避免卡片被同一個網站洗版
 *
 * 分批：結果頁一次顯示 BATCH_SIZE 隻、按「換一批」換下一批。
 * toBatches() 重新排順序，讓每一批同一個來源最多 MAX_PER_BATCH 隻（例如開放資料不會佔滿一整批）。
 */
public final class AnimalRanker {
    private AnimalRanker() {}

    /** 最多給結果頁幾隻（分成好幾批，按「換一批」輪流看）。 */
    public static final int TOP_K = 50;
    /** 一批幾隻。 */
    public static final int BATCH_SIZE = 10;
    /** 同一個來源最多幾隻。 */
    static final int MAX_PER_SOURCE = 25;
    /** 一批裡同一個來源最多幾隻（做不到時才放寬）。 */
    static final int MAX_PER_BATCH = 5;

    /** 分數高的排前面；同分時有照片的優先。 */
    static final Comparator<Animal> BETTER_FIRST = Comparator
            .comparingDouble(Animal::getScore).reversed()
            .thenComparing(a -> a.getPhoto() == null);

    public static List<Animal> rank(List<Animal> animals, List<Keyword> keywords, int k) {
        Set<Species> wanted = Species.wantedBy(keywords);
        Set<String> wantedCity = new java.util.HashSet<>();     // 「北部」「雙北」會有好幾個縣市
        for (Keyword kw : keywords) {
            if (kw.isCity() && kw.getWeight() > 0) wantedCity.add(kw.getName());
        }

        Age.Range wantedAge = Age.wanted(keywords);     // 「幼犬」「3歲以下」「老年」…；沒指定是 null
        Set<String> wantedCoat = Coat.wanted(keywords);  // 「黑色」「白貓」…；沒指定是空的
        List<Keyword> wantedBreeds = new ArrayList<>();  // 「柴犬」「英短」…：卡片只列這些品種
        for (Keyword kw : keywords) if (kw.isBreed() && kw.getWeight() > 0) wantedBreeds.add(kw);

        // heap：依分數排的優先佇列，每次 poll 出目前分數最高的
        PriorityQueue<Animal> heap = new PriorityQueue<>(BETTER_FIRST);
        for (Animal a : animals) {
            if (!speciesOk(a, wanted) || !cityOk(a, wantedCity) || !Age.ok(a, wantedAge) || !Coat.ok(a, wantedCoat)
                    || !breedOk(a, wantedBreeds)) continue;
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
        return toBatches(top);
    }

    /**
     * 照分數排好的清單，重新排成一批一批：每一批從剩下的動物裡、依分數由高到低挑，
     * 同一個來源在這一批已經有 MAX_PER_BATCH 隻就跳過；挑不滿時才放寬，用剩下分數最高的補。
     * 所以第一批還是分數最高的那些，只是不會全部來自同一個網站。
     */
    static List<Animal> toBatches(List<Animal> sorted) {
        List<Animal> rest = new ArrayList<>(sorted);
        List<Animal> out = new ArrayList<>();
        while (!rest.isEmpty()) {
            Map<String, Integer> inBatch = new HashMap<>();
            int size = 0;
            for (java.util.Iterator<Animal> it = rest.iterator(); it.hasNext() && size < BATCH_SIZE; ) {
                Animal a = it.next();
                int n = inBatch.getOrDefault(a.getSource(), 0);
                if (n >= MAX_PER_BATCH) continue;
                inBatch.put(a.getSource(), n + 1);
                out.add(a);
                it.remove();
                size++;
            }
            while (size < BATCH_SIZE && !rest.isEmpty()) {   // 放寬：來源不夠多時照分數補滿
                out.add(rest.remove(0));
                size++;
            }
        }
        return out;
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

    /** 有指定品種時，卡片文字要提到其中一個品種（別名也算，例如「柴柴」「shiba」）。 */
    private static boolean breedOk(Animal a, List<Keyword> wantedBreeds) {
        if (wantedBreeds.isEmpty()) return true;
        for (Keyword b : wantedBreeds) {
            Keyword c = b.copy();
            c.countIn(a.getText());
            if (c.getCount() > 0) return true;
        }
        return false;
    }

    private static boolean speciesOk(Animal a, Set<Species> wanted) {
        if (wanted.size() != 1) return true;
        if (a.getSpecies() == null) return false;        // 只找狗（或只找貓）時，不知道是什麼的不顯示
        Species s = "狗".equals(a.getSpecies()) ? Species.DOG : Species.CAT;
        return wanted.contains(s);
    }

    private static boolean cityOk(Animal a, Set<String> wantedCity) {
        // 有指定縣市時，只顯示確定在這些縣市的；不知道在哪的不顯示
        return wantedCity.isEmpty() || wantedCity.contains(a.getCity());
    }
}
