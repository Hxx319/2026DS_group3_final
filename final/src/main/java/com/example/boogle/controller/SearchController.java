package com.example.boogle.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.example.boogle.bo.Keyword;
import com.example.boogle.logic.Facade;
import com.example.boogle.logic.Report;
import com.example.boogle.logic.Seed;

import jakarta.servlet.http.HttpSession;

/**
 * SearchController：網頁版的前端控制器，取代報告裡 Swing 版的 ViewControl＋Mediator。
 * 取得使用者輸入的關鍵字與模式（signal），交給 Facade，再把 Report 放進網頁。
 *
 * 負責：D（前端）    對應報告：3.5 Presentation Layer
 */
@Controller
public class SearchController {

    /** 引號的開頭與結尾，兩個字串的位置一一對應：" “” 「」 『』 */
    private static final String OPEN_QUOTES  = "\"“「『";
    private static final String CLOSE_QUOTES = "\"”」』";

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
                         HttpSession session,
                         Model model) {
        model.addAttribute("q", q);
        model.addAttribute("mode", mode);
        if (q.isBlank()) {
            model.addAttribute("error", "請先輸入關鍵字，再按搜尋。");
            return "index";
        }
        Keyword[] keywords = parseInput(q);
        if (keywords.length == 0) {
            model.addAttribute("error", "看不出任何關鍵字，請檢查引號有沒有成對，例如：\"流浪 動物\" 狗");
            return "index";
        }
        try {
            Report report = runSearch(q, mode, keywords, session);
            model.addAttribute("report", report);
        } catch (Exception e) {
            model.addAttribute("error", describe(e));
        }
        return "result";
    }

    /** 對照頁：左邊是搜尋引擎原本的順序，右邊是我們的排名。 */
    @GetMapping("/compare")
    public String compare(@RequestParam(defaultValue = "") String q,
                          @RequestParam(defaultValue = Facade.SIGNAL_SITES) String mode,
                          HttpSession session,
                          Model model) {
        model.addAttribute("q", q);
        model.addAttribute("mode", mode);
        Keyword[] keywords = parseInput(q);
        if (keywords.length == 0) {
            return "redirect:/";
        }
        try {
            Report report = runSearch(q, mode, keywords, session);
            model.addAttribute("report", report);
            model.addAttribute("originalRank", originalRanks(report));
        } catch (Exception e) {
            model.addAttribute("error", describe(e));
        }
        return "compare";
    }

    /**
     * 執行搜尋。同一個瀏覽器剛搜過一模一樣的 q 和 mode 時，直接用上次的結果，
     * 這樣從結果頁切到對照頁不會再打一次 Tavily（省額度、也不用再等）。
     */
    private Report runSearch(String q, String mode, Keyword[] keywords, HttpSession session) {
        Report cached = (Report) session.getAttribute("lastReport");
        if (cached != null && q.equals(session.getAttribute("lastQ"))
                && mode.equals(session.getAttribute("lastMode"))) {
            return cached;
        }
        Report report = facade.execute(mode, keywords);
        // 只記住有結果的搜尋；失敗或查無結果時不記，使用者再按一次搜尋就會重試
        if (report.getRanking() != null && !report.getRanking().isEmpty()) {
            session.setAttribute("lastReport", report);
            session.setAttribute("lastQ", q);
            session.setAttribute("lastMode", mode);
        } else {
            session.removeAttribute("lastReport");
        }
        return report;
    }

    /** 網址 → 搜尋引擎原本的名次（從 1 開始），給對照頁算名次升降。 */
    private static Map<String, Integer> originalRanks(Report report) {
        Map<String, Integer> ranks = new HashMap<>();
        List<Seed> original = report.getOriginalOrder();
        if (original != null) {
            for (int i = 0; i < original.size(); i++) {
                ranks.putIfAbsent(original.get(i).getUrl(), i + 1);
            }
        }
        return ranks;
    }

    /** 把例外轉成給使用者看的一句話。 */
    private static String describe(Exception e) {
        if (e instanceof IllegalArgumentException) {
            return "搜尋模式不正確，請回首頁重新選擇。";
        }
        String msg = e.getMessage();
        return "搜尋服務暫時無法使用，請稍後再試。"
                + (msg == null || msg.isBlank() ? "" : "（" + msg + "）");
    }

    /**
     * 切出關鍵字：空白分隔；引號（半形、全形、「」）內的空白不切開；
     * 「詞:權重」交給 Keyword.parse() 處理；同一個詞重複出現時，以後面的為準。
     */
    Keyword[] parseInput(String text) {
        Map<String, Keyword> byName = new LinkedHashMap<>();
        for (String token : tokenize(text)) {
            Keyword k = Keyword.parse(token);
            byName.remove(k.getName());   // 先移除再放入：後面的覆蓋前面的
            byName.put(k.getName(), k);
        }
        return byName.values().toArray(new Keyword[0]);
    }

    /**
     * 逐字掃描：不在引號內遇到空白就切一刀；在引號內的字全部收進同一個 token。
     * 引號本身不收進 token，所以 "流浪 動物":2 會變成「流浪 動物:2」。
     */
    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char closer = 0;                 // 0 代表目前不在引號內
        for (char c : text.toCharArray()) {
            if (closer != 0) {
                if (c == closer) closer = 0; else cur.append(c);
            } else if (OPEN_QUOTES.indexOf(c) >= 0) {
                closer = CLOSE_QUOTES.charAt(OPEN_QUOTES.indexOf(c));
            } else if (Character.isWhitespace(c)) {
                flush(tokens, cur);
            } else {
                cur.append(c);
            }
        }
        flush(tokens, cur);              // 引號沒關也照收，不要丟掉使用者打的字
        return tokens;
    }

    private static void flush(List<String> tokens, StringBuilder cur) {
        String s = cur.toString().trim();
        if (!s.isEmpty()) tokens.add(s);
        cur.setLength(0);
    }
}
