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
import org.springframework.web.bind.annotation.ResponseBody;

import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Tree;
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
                         @RequestParam(required = false) String only,
                         @RequestParam(required = false) String all,
                         @RequestParam(required = false) String age,
                         HttpSession session,
                         Model model) {
        boolean onlyBreed = "breed".equals(only);
        model.addAttribute("age", age);
        boolean showAll = "1".equals(all);
        model.addAttribute("q", q);
        model.addAttribute("mode", mode);
        model.addAttribute("only", onlyBreed);
        model.addAttribute("showAll", showAll);
        if (q.isBlank()) {
            model.addAttribute("error", "請先輸入關鍵字，再按搜尋。");
            return "index";
        }
        // 英文、簡體、日文、韓文先轉成繁體中文（adopt dog → 領養 狗），結果頁會提示
        if (com.example.boogle.bo.Lang.changes(q)) model.addAttribute("translated", com.example.boogle.bo.Lang.toChinese(q));
        // 「年齡」選單：在搜尋字後面補上「幼年」「成年」「老年」，之後跟直接打這些字一樣（見 bo/Age.java）
        String ageWord = com.example.boogle.bo.Age.wordFor(age);
        String query = ageWord == null || q.contains(ageWord) ? q : q + " " + ageWord;
        Keyword[] keywords = parseInput(query);
        if (keywords.length == 0) {
            model.addAttribute("error", com.example.boogle.bo.Lang.toChinese(q).isBlank()
                    ? "看不懂這些符號，請輸入文字；emoji 可以用 🐶 🐱 🐾 🏠"
                    : "看不出任何關鍵字，請檢查引號有沒有成對，例如：\"流浪 動物\" 狗");
            return "index";
        }
        try {
            Report report = runSearch(query, mode, keywords, session);
            model.addAttribute("report", report);
            addView(report, onlyBreed, showAll, model);
        } catch (Exception e) {
            model.addAttribute("error", describe(e));
        }
        return "result";
    }

    /** 給雲端主機確認網站是否正常（不需要密碼）。 */
    @GetMapping("/healthz")
    @ResponseBody
    public String health() {
        return "ok";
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

    /** 搜尋字裡的品種（正權重的品種關鍵字名稱）。 */
    static List<String> breedNames(Report report) {
        List<String> names = new ArrayList<>();
        if (report.getKeywords() == null) return names;
        for (Keyword k : report.getKeywords()) {
            if (k.isBreed() && k.getWeight() > 0) names.add(k.getName());
        }
        return names;
    }

    /**
     * 結果頁要顯示的排名：勾選「只看提到品種的網站」而且搜尋字有品種時，
     * 只留下至少提到其中一個品種的網站，並記下藏了幾個。
     */
    static List<Tree> visibleRanking(Report report, List<String> breeds, boolean onlyBreed) {
        return withBreeds(report.getRanking() == null ? new ArrayList<>() : report.getRanking(), breeds, onlyBreed);
    }

    private static List<Tree> withBreeds(List<Tree> all, List<String> breeds, boolean onlyBreed) {
        if (!onlyBreed || breeds.isEmpty()) return all;
        List<Tree> shown = new ArrayList<>();
        for (Tree t : all) {
            for (String b : breeds) {
                if (t.mentionCount(b) > 0) {
                    shown.add(t);
                    break;
                }
            }
        }
        return shown;
    }

    /** 常用的領養網站（不管判斷結果都算領養平台）。 */
    private static final java.util.Set<String> TRUSTED_URLS = new java.util.HashSet<>();
    static {
        for (Seed s : com.example.boogle.logic.SearchKeywordCommand.ADOPTION_SITES) TRUSTED_URLS.add(s.getUrl());
        for (Seed s : com.example.boogle.logic.SearchKeywordCommand.CAT_ADOPTION_SITES) TRUSTED_URLS.add(s.getUrl());
    }

    /**
     * 這個網站是不是「可以領養的平台」：首頁不是文章或新聞，而且
     * 是常用領養網站，或網站裡找得到認養專區／待認養清單（領養等級 ≥ 2）。
     */
    static boolean isAdoptionPlatform(Tree t) {
        if (t.getRoot().isDiscountedArticle()) return false;
        return TRUSTED_URLS.contains(t.getRoot().getUrl()) || t.getAdoptionLevel() >= 2;
    }

    /** 預設只留領養平台；勾選「顯示全部網站」就全部顯示。 */
    static List<Tree> adoptionPlatforms(List<Tree> all, boolean showAll) {
        return adoptionPlatforms(all, showAll, false);
    }

    /** 想看教學文章（搜尋字有指南、教學…）時，文章也顯示；其他非領養網站一樣藏起來。 */
    static List<Tree> adoptionPlatforms(List<Tree> all, boolean showAll, boolean guide) {
        if (showAll) return all;
        List<Tree> shown = new ArrayList<>();
        for (Tree t : all) {
            if (isAdoptionPlatform(t) || (guide && t.getRoot().isArticle())) shown.add(t);
        }
        return shown;
    }

    /** 結果頁要顯示的排名：先篩領養平台，再篩品種；記下各藏了幾個。 */
    /** 買賣的詞（和 AbstractCommand.COMMERCE_KEYWORDS 相同，不含負面意思的「價格」以外的詞）。 */
    static final List<String> SHOP_WORDS = List.of("購買", "買賣", "出售", "販售", "價格", "寵物店", "犬舍", "貓舍");

    /** 真的在做買賣才會一直出現的詞（「價格」「購買」飼養指南也常寫，不算）。 */
    static final List<String> STRONG_SHOP_WORDS = List.of("寵物店", "犬舍", "貓舍", "出售", "販售");
    /** 標題像文章：飼養指南、介紹、心得。 */
    static final java.util.regex.Pattern GUIDE_TITLE = java.util.regex.Pattern.compile(
            "指南|教學|流程|須知|懶人包|攻略|如何|怎麼|好養|優缺點|缺點|新手|分析|介紹|心得|個性|飼養|百科|知識");
    /** 新聞、論壇、部落格。 */
    static final java.util.regex.Pattern NEWS_OR_FORUM = java.util.regex.Pattern.compile(
            "news|/bbs/|ptt|dcard|blog|新聞|論壇|討論|部落格", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** 至少要出現幾次 STRONG_SHOP_WORDS。 */
    static final int MIN_SHOP_HITS = 2;

    /**
     * 有賣這些品種的網站：不是領養平台、不是文章／新聞／論壇、有提到品種、
     * 而且「寵物店、犬舍、貓舍、出售、販售」合計至少 MIN_SHOP_HITS 次。
     * 依「提到品種的次數」由多到少排（品種提到越多，越可能真的在賣這個品種）。
     */
    static List<Tree> buySites(List<Tree> all, List<String> breeds) {
        List<Tree> shops = new ArrayList<>();
        Map<Tree, Integer> breedHits = new HashMap<>();
        for (Tree t : all) {
            // 不看 isArticle()：很多店家網站的網址也有 article（例如 /page/article_index.php），會誤判
            if (isAdoptionPlatform(t)) continue;
            String name = t.getName() == null ? "" : t.getName();
            if (GUIDE_TITLE.matcher(name).find()) continue;
            if (NEWS_OR_FORUM.matcher(t.getRoot().getUrl() + " " + name).find()) continue;
            int b = 0, shop = 0;
            for (String n : breeds) b += t.mentionCount(n);
            for (String w : STRONG_SHOP_WORDS) shop += t.mentionCount(w);
            if (b > 0 && shop >= MIN_SHOP_HITS) {
                shops.add(t);
                breedHits.put(t, b);
            }
        }
        shops.sort((x, y) -> breedHits.get(y) - breedHits.get(x));
        return shops;
    }

    /** 有沒有網站同時提到題目字和貓狗。 */
    static boolean mentionedTogether(List<Tree> trees, List<String> words) {
        for (Tree t : trees) {
            int pets = t.mentionCount("狗") + t.mentionCount("犬") + t.mentionCount("貓");
            if (pets == 0) continue;
            for (String w : words) if (t.mentionCount(w) > 0) return true;
        }
        return false;
    }

    /** 哪些詞在所有網站都沒出現（「指定網站」裡找不到時，提示改用 Tavily）。 */
    static List<String> missingEverywhere(List<Tree> trees, List<String> words) {
        List<String> missing = new ArrayList<>();
        for (String w : words) {
            boolean found = false;
            for (Tree t : trees) {
                if (t.mentionCount(w) > 0) { found = true; break; }
            }
            if (!found) missing.add(w);
        }
        return missing;
    }

    private static void addView(Report report, boolean onlyBreed, boolean showAll, Model model) {
        List<Tree> all = report.getRanking() == null ? new ArrayList<>() : report.getRanking();
        boolean guide = report.getKeywords() != null
                && com.example.boogle.bo.AdoptionClassifier.wantsGuide(report.getKeywords());
        model.addAttribute("guide", guide);
        // 搜尋領養卻沒有毛孩卡片時，結果頁提示可以去哪裡查
        model.addAttribute("noAnimals", report.getAnimals().isEmpty() && report.getKeywords() != null
                && report.getKeywords().stream().anyMatch(k -> k.getWeight() > 0
                        && k.getName().matches(".*(領養|認養|送養|收養|流浪|中途).*")));
        // 搜「咖啡」這類跟領養無關的題目字：找「同時提到咖啡和貓狗」的網站，全部顯示、不藏，也不顯示毛孩卡片
        boolean topic = report.getKeywords() != null
                && com.example.boogle.bo.AdoptionClassifier.topicOnly(report.getKeywords());
        List<String> topicWords = topic ? com.example.boogle.bo.AdoptionClassifier.topicWords(report.getKeywords()) : List.of();
        model.addAttribute("topic", topic);
        model.addAttribute("topicWords", topicWords);
        model.addAttribute("topicMissing", topic ? missingEverywhere(all, topicWords) : List.of());
        model.addAttribute("topicQuery", String.join(" ", topicWords) + " 寵物 狗 貓");
        model.addAttribute("topicTogether", topic && mentionedTogether(all, topicWords));
        List<Tree> platforms = adoptionPlatforms(all, showAll || topic, guide);
        boolean noPlatform = platforms.isEmpty() && !all.isEmpty();
        if (noPlatform) platforms = all;                 // 一個都找不到：改成全部顯示，並在畫面上說明
        List<String> breeds = breedNames(report);
        List<Tree> ranking = withBreeds(platforms, breeds, onlyBreed);
        model.addAttribute("breeds", breeds);
        // 搜品種卻沒有可以領養的：改列出有賣這個品種的網站（寵物店、犬舍、貓舍）
        boolean breedNoAdopt = !breeds.isEmpty() && report.getAnimals().isEmpty() && !topic;
        model.addAttribute("breedNoAdopt", breedNoAdopt);
        model.addAttribute("buySites", breedNoAdopt ? buySites(all, breeds) : List.of());
        model.addAttribute("buyQuery", String.join(" ", breeds) + " 購買 寵物店");
        if (breedNoAdopt) model.addAttribute("noAnimals", false);    // 改顯示購買的說明
        model.addAttribute("ranking", ranking);
        model.addAttribute("noPlatform", noPlatform);
        model.addAttribute("hiddenNonAdoption", all.size() - platforms.size());
        model.addAttribute("hiddenCount", platforms.size() - ranking.size());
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
     * 切出關鍵字：先把外文、簡體轉成繁體中文（見 Lang）；空白分隔；引號（半形、全形、「」）內的空白不切開；
     * 「詞:權重」交給 Keyword.parse() 處理；同一個詞重複出現時，以後面的為準。
     */
    Keyword[] parseInput(String text) {
        Map<String, Keyword> byName = new LinkedHashMap<>();
        for (String token : tokenize(com.example.boogle.bo.Lang.toChinese(text))) {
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
