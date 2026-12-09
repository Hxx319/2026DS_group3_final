package com.example.boogle.logic;

/**
 * Seed：要排名的一個網站（網站名稱＋網址）。
 * 搜尋結果的 name 是 Tavily 給的標題。
 *
 * 負責：C（搜尋流程）
 */
public class Seed {
    private final String name;
    private final String url;

    public Seed(String name, String url) {
        this.name = name;
        this.url = url;
    }

    public String getName() { return name; }
    public String getUrl()  { return url; }
}
