package com.example.boogle.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.example.boogle.bo.Keyword;
import com.example.boogle.logic.Facade;
import com.example.boogle.logic.Report;

/**
 * SearchController：網頁版的前端控制器，取代報告裡 Swing 版的 ViewControl＋Mediator。
 * 取得使用者輸入的關鍵字與模式（signal），交給 Facade，再把 Report 放進網頁。
 *
 * 負責：D（前端）    對應報告：3.5 Presentation Layer
 *
 * TODO(D)
 *  [ ] parseInput()：引號內視為同一個關鍵字（含全形引號、「」）；同一個詞重複時以後面的為準
 *      提示：先自己去掉引號，例如「"流浪 動物":2」變成「流浪 動物:2」，再交給 Keyword.parse() 拆權重
 *  [ ] 輸入為空或格式錯誤時，在頁面上顯示提示，而不是錯誤頁
 *  [ ] result.html：各頁明細可展開收合、相關搜尋可點、整體排版
 *  [ ] 對照頁 compare.html：左邊 report.originalOrder（搜尋引擎原本的順序），右邊 report.ranking（我們的排名）
 *  [ ] 例外狀況的畫面：搜尋服務掛掉、查無結果；按下搜尋後要讓使用者知道正在處理，不要看起來像當機
 *
 * 做畫面時用假資料啟動（不需要金鑰）：./mvnw spring-boot:run -Dspring-boot.run.profiles=mock
 */
@Controller
public class SearchController {

    private final Facade facade;

    public SearchController(Facade facade) {
        this.facade = facade;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/search")
    public String search(@RequestParam(defaultValue = "") String q,
                         @RequestParam(defaultValue = Facade.SIGNAL_SITES) String mode,
                         Model model) {
        model.addAttribute("q", q);
        model.addAttribute("mode", mode);
        if (q.isBlank()) {
            return "index";
        }
        try {
            Report report = facade.execute(mode, parseInput(q));
            model.addAttribute("report", report);
        } catch (Exception e) {
            model.addAttribute("error", "搜尋時發生問題：" + e.getMessage());
        }
        return "result";
    }

    /** 切出關鍵字：空白分隔；「詞:權重」交給 Keyword.parse() 處理。 */
    Keyword[] parseInput(String text) {
        // TODO(D)：處理引號片語、全形引號、重複的詞
        List<Keyword> list = new ArrayList<>();
        for (String token : text.trim().split("\\s+")) {
            if (!token.isEmpty()) list.add(Keyword.parse(token));
        }
        return list.toArray(new Keyword[0]);
    }
}
