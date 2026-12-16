package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.boogle.service.HTMLHandler;

/**
 * 測試用的假 HTMLHandler：不連網，網頁內容事先寫好。
 * 讓 A 測試 Tree、Node 時不用等 B 完成，也不受網路影響。
 */
class FakeHTMLHandler extends HTMLHandler {

    private final Map<String, String> titles = new HashMap<>();
    private final Map<String, String> bodies = new HashMap<>();
    private final Map<String, List<String>> links = new HashMap<>();
    final List<String> fetched = new ArrayList<>();

    /** 新增一個假網頁：網址、標題、內文、子頁連結。 */
    FakeHTMLHandler page(String url, String title, String body, String... subLinks) {
        titles.put(url, title);
        bodies.put(url, body);
        links.put(url, List.of(subLinks));
        return this;
    }

    // 用網址當作「HTML」傳下去，後面三個方法再依網址查表
    @Override
    public String getHTML(String url) {
        fetched.add(url);
        return url;
    }

    /** 開放資料：測試不連網，回傳空陣列。 */
    @Override
    public String getData(String url) {
        return "[]";
    }

    @Override
    public String getPageName(String html, String url) {
        return titles.getOrDefault(url, url);
    }

    @Override
    public String getBody(String html) {
        return bodies.getOrDefault(html, "");
    }

    @Override
    public List<String> getSubLink(String html, String baseUrl) {
        return links.getOrDefault(html, List.of());
    }

    private final Map<String, List<PageImage>> images = new HashMap<>();

    /** 替某個假網頁加上圖片，每張圖寫成「網址」或「網址|alt 文字」。 */
    FakeHTMLHandler images(String url, String... imageUrls) {
        List<PageImage> list = new ArrayList<>();
        for (String s : imageUrls) {
            String[] parts = s.split("\\|", 2);
            list.add(new PageImage(parts[0], parts.length > 1 ? parts[1] : ""));
        }
        images.put(url, list);
        return this;
    }

    @Override
    public List<PageImage> getImages(String html, String baseUrl) {
        return images.getOrDefault(html, List.of());
    }
}
