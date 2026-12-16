package com.example.boogle.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Breed;
import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Tree;
import com.example.boogle.logic.Report;
import com.example.boogle.service.HTMLHandler;
import com.example.boogle.logic.Facade;
import com.example.boogle.service.TavilySearchService;

/** D 的驗收測試：SearchController.parseInput()。 */
class SearchControllerTest {

    private final SearchController c = new SearchController(new Facade(new TavilySearchService()));

    /** 假爬蟲：每個網址的內文就是網址後面接的文字。 */
    private static final HTMLHandler PAGES = new HTMLHandler() {
        @Override public String getHTML(String url) { return url; }
        @Override public String getBody(String html) { return html; }
        @Override public String getPageName(String html, String url) { return url; }
        @Override public List<String> getSubLink(String html, String baseUrl) { return new ArrayList<>(); }
        @Override public List<HTMLHandler.PageImage> getImages(String html, String baseUrl) { return List.of(); }
    };

    private static Tree site(String url, List<Keyword> kws) {
        Tree t = new Tree(url, url, kws);
        t.buildTree(PAGES);
        return t;
    }

    @Test
    void onlyBreedShowsSitesThatMentionTheBreed() {
        List<Keyword> kws = List.of(Keyword.breed(Breed.find("柴犬"), 4.0), new Keyword("送養", 2));
        List<Tree> ranking = List.of(site("http://a/柴柴送養", kws), site("http://b/送養", kws));
        Report r = new Report(ranking, List.of(), "測試", kws, 0, List.of());
        List<String> breeds = SearchController.breedNames(r);
        assertEquals(List.of("柴犬"), breeds);
        assertEquals(1, SearchController.visibleRanking(r, breeds, true).size());
        assertEquals(2, SearchController.visibleRanking(r, breeds, false).size());   // 沒勾選：全部顯示
        assertEquals(2, SearchController.visibleRanking(r, List.of(), true).size()); // 沒有品種：全部顯示
    }

    @Test
    void onlyAdoptionPlatformsAreShownByDefault() {
        List<Keyword> kws = List.of(new Keyword("送養", 2));
        Tree article = site("http://a/blog/送養", kws);                                  // 文章
        Tree trusted = site("https://packtw.org/find-a-dog", kws);                       // 常用領養網站
        Tree listing = site("http://c/待認養動物 性別 年齡 毛色 品種 體型 認養申請", kws); // 待認養清單
        Tree plain = site("http://d/送養", kws);                                         // 看不出是平台
        List<Tree> all = List.of(article, trusted, listing, plain);
        assertEquals(List.of(trusted, listing), SearchController.adoptionPlatforms(all, false));
        assertEquals(all, SearchController.adoptionPlatforms(all, true));             // 顯示全部

        // 搜尋「領養 指南」：文章不打折、也會顯示
        List<Keyword> guideKws = List.of(new Keyword("指南", 1), new Keyword("送養", 2));
        Tree guideArticle = site("http://a/blog/送養", guideKws);
        assertEquals(List.of(guideArticle), SearchController.adoptionPlatforms(List.of(guideArticle), false, true));
        assertEquals(false, guideArticle.getRoot().isDiscountedArticle());
    }

    @Test
    void quotedPhraseIsOneKeyword() {
        Keyword[] ks = c.parseInput("\"流浪 動物\" 狗");
        assertEquals(2, ks.length);
        assertEquals("流浪 動物", ks[0].getName());
        assertEquals("狗", ks[1].getName());
    }

    @Test
    void fullWidthQuotesAndCornerBracketsWork() {
        assertEquals("流浪 動物", c.parseInput("「流浪 動物」")[0].getName());
        assertEquals("流浪 動物", c.parseInput("“流浪 動物”")[0].getName());
    }

    @Test
    void repeatedKeywordAppearsOnce() {
        assertEquals(2, c.parseInput("狗 送養 狗").length);
    }

    @Test
    void blankInputGivesNoKeywords() {
        assertEquals(0, c.parseInput("   ").length);
    }

    @Test
    void foreignSearchWordsBecomeTheSameKeywords() {
        List<String> zh = names(c.parseInput("領養 狗"));
        assertEquals(zh, names(c.parseInput("adopt dog")));      // 英文
        assertEquals(zh, names(c.parseInput("领养 狗")));         // 簡體
        assertEquals(zh, names(c.parseInput("입양 강아지")));     // 韓文
        assertEquals(3.0, c.parseInput("adopt:3 dog")[0].getWeight());
    }

    private static List<String> names(Keyword[] ks) {
        List<String> out = new java.util.ArrayList<>();
        for (Keyword k : ks) out.add(k.getName());
        return out;
    }

    @Test
    void wordsMissingFromEverySiteAreReported() {
        List<Keyword> kws = List.of(new Keyword("咖啡", 3));
        Tree cafe = site("http://a/貓咪咖啡", kws);
        Tree other = site("http://b/送養", kws);
        assertEquals(List.of(), SearchController.missingEverywhere(List.of(cafe, other), List.of("咖啡")));
        assertEquals(List.of("咖啡"), SearchController.missingEverywhere(List.of(other), List.of("咖啡")));
    }

    @Test
    void buySitesMentionTheBreedAndSelling() {
        List<Keyword> kws = List.of(new Keyword("柴犬", 4), new Keyword("犬舍", 0), new Keyword("送養", 2));
        Tree shop = site("http://shop/柴犬犬舍柴犬犬舍", kws);
        Tree noBreed = site("http://other/犬舍犬舍", kws);
        Tree once = site("http://once/柴犬犬舍", kws);                       // 只出現一次「犬舍」不夠
        Tree guide = site("http://guide/柴犬飼養指南犬舍犬舍", kws);         // 標題像飼養指南
        Tree news = site("http://news.example/柴犬犬舍犬舍", kws);           // 新聞
        assertEquals(List.of(shop), SearchController.buySites(List.of(shop, noBreed, once, guide, news), List.of("柴犬")));
        Tree cmsShop = site("http://shop2/page/article_index.php/柴犬柴犬專業犬舍犬舍", kws);   // 網址有 article 的店家
        assertEquals(List.of(cmsShop), SearchController.buySites(List.of(cmsShop), List.of("柴犬")));
    }
}
