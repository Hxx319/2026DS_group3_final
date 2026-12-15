package com.example.boogle.bo;

import java.util.List;

/**
 * City：台灣 22 個縣市與寫法（台／臺）。
 * 搜尋字有縣市時（例如「台中 領養狗」），加上權重 Keyword.CITY_WEIGHT 的縣市關鍵字，
 * 動物卡片也只列這個縣市的動物（不知道在哪個縣市的照常列出）。
 * 新竹、嘉義的縣和市合在一起算。別名之間不能互相包含。
 */
public final class City {
    private final String name;
    private final List<String> aliases;   // 包含 name

    private City(String name, String... others) {
        this.name = name;
        java.util.List<String> all = new java.util.ArrayList<>();
        all.add(name);
        all.addAll(List.of(others));
        this.aliases = List.copyOf(all);
    }

    public static final List<City> ALL = List.of(
            new City("台北", "臺北"), new City("新北"), new City("基隆"), new City("桃園"),
            new City("新竹"), new City("苗栗"), new City("台中", "臺中"), new City("彰化"),
            new City("南投"), new City("雲林"), new City("嘉義"), new City("台南", "臺南"),
            new City("高雄"), new City("屏東"), new City("宜蘭"), new City("花蓮"),
            new City("台東", "臺東"), new City("澎湖"), new City("金門"), new City("連江", "馬祖"));

    /** 文字裡第一個出現的縣市（看出現位置最前面的）；沒有就回傳 null。 */
    public static City find(String text) {
        if (text == null || text.isEmpty()) return null;
        City best = null;
        int bestAt = Integer.MAX_VALUE;
        for (City c : ALL) {
            for (String a : c.aliases) {
                int at = text.indexOf(a);
                if (at >= 0 && at < bestAt) { best = c; bestAt = at; }
            }
        }
        return best;
    }

    /** 這個詞是不是剛好就是縣市名稱（可以多一個「市」或「縣」，例如「台中市」）。 */
    public boolean isNamedBy(String word) {
        if (word == null) return false;
        String w = word.strip();
        if (w.endsWith("市") || w.endsWith("縣")) w = w.substring(0, w.length() - 1);
        return aliases.contains(w);
    }

    public String getName()          { return name; }
    public List<String> getAliases() { return aliases; }
}
