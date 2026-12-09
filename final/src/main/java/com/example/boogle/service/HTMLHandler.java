package com.example.boogle.service;

import java.util.ArrayList;
import java.util.List;

/**
 * HTMLHandler：從 Node 取得 URL，連上網頁並讀取 HTML，取得所需資訊。
 *
 * 負責：B（爬蟲）    對應報告：3.4 Task › HTMLHandler
 *
 * TODO(B)
 *  [ ] getHTML()：用 java.net.http.HttpClient 下載；10 秒逾時；失敗回傳 ""，不能讓整次搜尋當掉
 *  [ ] detectCharset()：先看 HTTP header，再看 meta charset，預設 UTF-8（舊網站可能是 Big5）
 *  [ ] getBody()：去除 script、style、註解與標籤，只留可見文字
 *  [ ] getPageName()：取 <title>，沒有就用網域名稱
 *  [ ] getSubLink()：取同網域的 href 並轉成絕對網址，略過圖片、PDF、外站、#、javascript:
 *  [ ] cache：同一次搜尋內已下載的網址直接取用（多執行緒共用，用 ConcurrentHashMap）
 *  [ ] deriveRelativeKeywords()：相關搜尋（Tavily 不提供，例如可用 Google 自動完成：
 *      https://suggestqueries.google.com/complete/search?client=firefox&hl=zh-TW&q=查詢字）
 *  [ ] 對 5 個指定網站實測，記錄哪些網站內容是 JavaScript 動態載入的
 */
public class HTMLHandler {

    // 下載逾時秒數
    public static final int TIMEOUT_SEC = 10;

    /** 下載網頁原始碼；失敗回傳空字串。 */
    public String getHTML(String url) {
        // TODO(B)
        return "";
    }

    /** 去除 script、style、註解與標籤，取得可見文字。 */
    public String getBody(String html) {
        // TODO(B)
        return "";
    }

    /** 取得網頁標題，沒有就用網域名稱。 */
    public String getPageName(String html, String url) {
        // TODO(B)
        return url;
    }

    /** 以 href 取得同網域子頁連結並轉成絕對網址。 */
    public List<String> getSubLink(String html, String baseUrl) {
        // TODO(B)
        return new ArrayList<>();
    }

    /** 取得相關搜尋關鍵字，最多 10 個。 */
    public List<String> deriveRelativeKeywords(String query) {
        // TODO(B)
        return new ArrayList<>();
    }
}
