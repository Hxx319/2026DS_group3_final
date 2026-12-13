package com.example.boogle.logic;

import org.springframework.stereotype.Service;

import com.example.boogle.bo.Keyword;
import com.example.boogle.service.TavilySearchService;

/**
 * Facade：前端進入後端的唯一入口。
 * 標上 @Service 後由 Spring 管理，整個程式只會有一個實體（Spring bean 預設就是 Singleton），
 * Controller 不用 new，直接由 Spring 注入。
 *
 * 負責：C（搜尋流程）    對應報告：3.4 Task › Façade
 */
@Service
public class Facade {
    public static final String SIGNAL_SITES = "S";   // 指定網站
    public static final String SIGNAL_TAVILY = "T";  // Tavily 搜尋

    private final TavilySearchService tavily;

    public Facade(TavilySearchService tavily) {
        this.tavily = tavily;
    }

    /** 依 signal 分派 Command，並把排名結果回傳前端。 */
    public Report execute(String signal, Keyword... keywords) {
        if (signal == null || signal.isBlank()) {
            throw new IllegalArgumentException("沒有指定搜尋模式（signal）");
        }
        // 將 signal 轉成 char，丟入 switch 判斷要執行哪個 Command
        // 每次搜尋都 new 一個 Command：Command 內有本次搜尋的狀態，多人同時搜尋才不會互相干擾
        AbstractCommand command;
        switch (Character.toUpperCase(signal.charAt(0))) {
            case 'S': command = new SearchKeywordCommand();      break;  // 指定網站
            case 'T': command = new TavilySearchCommand(tavily); break;  // Tavily 搜尋
            default:  throw new IllegalArgumentException("未知的搜尋模式：" + signal);
        }
        return command.execute(keywords);
    }
}
