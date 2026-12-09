package com.example.boogle.bo;

import java.util.Map;

/**
 * Keyword：代表單一關鍵字，每個 Node 各持有一份自己的計數。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › Keyword
 *
 * TODO(A)
 *  [ ] parse()：解析「送養:2」「"流浪 動物":1.5」，冒號半形、全形都要支援，權重可為負
 *  [ ] countIn()：計算 name 在文字中出現幾次（不重疊，英文不分大小寫）
 *  [ ] 寫測試：countIn("送養送養狗") → 送養 = 2
 */
public class Keyword {

    /** 沒寫權重時的預設值；不在表裡的詞為 1.0。 */
    public static final Map<String, Double> DEFAULT_WEIGHTS = Map.of(
            "狗", 1.0,
            "犬", 1.0,
            "送養", 2.0,
            "動物之家", 2.0,
            "收容", 1.5,
            "流浪動物", 1.5);

    // 關鍵字名稱；引號片語視為一個關鍵字
    private final String name;
    // 權重，可為負數（例如 販售:-1 扣分）
    private final double weight;
    // 在單一網頁中出現的次數
    private int count;

    public Keyword(String name, double weight) {
        this.name = name;
        this.weight = weight;
    }

    /** 把「送養:2」轉成 Keyword，沒寫權重時套用 DEFAULT_WEIGHTS。 */
    public static Keyword parse(String token) {
        // TODO(A)：解析冒號後面的權重；目前只用預設權重
        String name = token.trim();
        return new Keyword(name, DEFAULT_WEIGHTS.getOrDefault(name, 1.0));
    }

    /** 計算 name 在文字中出現幾次，存入 count。 */
    public void countIn(String text) {
        // TODO(A)：實作計數
        count = 0;
    }

    /** 只給 mock 模式和測試用：直接指定次數。請不要刪。 */
    public static Keyword fixture(String name, double weight, int count) {
        Keyword k = new Keyword(name, weight);
        k.count = count;
        return k;
    }

    /** 單一關鍵字分數 = count × weight */
    public double getScore() {
        return count * weight;
    }

    /** 複製一份同名、同權重、次數歸零的 Keyword，讓每個 Node 各自計數。 */
    public Keyword copy() {
        return new Keyword(name, weight);
    }

    public String getName()   { return name; }
    public double getWeight() { return weight; }
    public int getCount()     { return count; }

    @Override
    public String toString() {
        return name + "=" + count;
    }
}
