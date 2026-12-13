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
        String raw = token.trim();
        int colonIdx = Math.max(raw.lastIndexOf(':'), raw.lastIndexOf('：'));

        String rawName = raw;
        Double parsedWeight = null;

        if (colonIdx > 0 && colonIdx < raw.length() - 1) {
            String candidateName = raw.substring(0, colonIdx).trim();
            String weightStr = raw.substring(colonIdx + 1).trim();
            if (!weightStr.isEmpty()) {
                try {
                    parsedWeight = Double.parseDouble(weightStr);
                    rawName = candidateName;
                } catch (NumberFormatException ignored) {
                    // 冒號後方不是合法數字（例如 "流浪:動物"），保留整段字串作為關鍵字
                }
            }
        }

        // 去除前後成對雙引號，例如 "\"流浪 動物\"" -> "流浪 動物"
        if (rawName.length() >= 2 && rawName.startsWith("\"") && rawName.endsWith("\"")) {
            rawName = rawName.substring(1, rawName.length() - 1).trim();
        }

        double weight = (parsedWeight != null)
                ? parsedWeight
                : DEFAULT_WEIGHTS.getOrDefault(rawName, 1.0);

        return new Keyword(rawName, weight);
    }
    /** 計算 name 在文字中出現幾次，存入 count（不重疊、英文不分大小寫）。 */
    public void countIn(String text) {
        if (text == null || name == null || name.isEmpty()) {
            count = 0;
            return;
        }

        String lowerText = text.toLowerCase();
        String lowerName = name.toLowerCase();

        int total = 0;
        int fromIndex = 0;
        while ((fromIndex = lowerText.indexOf(lowerName, fromIndex)) != -1) {
            total++;
            fromIndex += lowerName.length();
        }
        this.count = total;
    }

    /** 只給 mock 模式和測試用：直接指定次數。請不要刪。 */
    public static Keyword fixture(String name, double weight, int count) {
        Keyword k = new Keyword(name, weight);
        k.count = count;
        return k;
    }

    /**
     * 同一個詞在一頁裡最多算幾次。
     * 不設上限的話，一直重複同一個詞的頁面（例如字典把「領養」寫了上百次）會贏過
     * 真正在講領養動物、但每個詞只出現幾次的頁面。
     */
    public static final int MAX_COUNTED = 10;

    /** 單一關鍵字分數 = min(count, MAX_COUNTED) × weight；畫面上的次數仍顯示實際次數。 */
    public double getScore() {
        return Math.min(count, MAX_COUNTED) * weight;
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
