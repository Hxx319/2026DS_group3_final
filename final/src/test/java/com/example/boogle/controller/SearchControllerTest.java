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
}
