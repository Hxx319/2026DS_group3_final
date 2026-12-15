package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.Test;

/** A 的驗收測試：Node、Tree。用 FakeHTMLHandler，不需要網路、也不用等 B。 */

class TreeTest {

    private static final List<Keyword> KWS = List.of(new Keyword("送養", 2.0));

    @Test
    void childScoreIsDiscountedByHalf() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "送養", "http://s/a")   // 本頁 2 分
                .page("http://s/a", "子頁", "送養 送養");          // 本頁 4 分
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        assertEquals(2 + 0.5 * 4, t.getScore(), 1e-9);
    }

    @Test
    void childrenCanAddAtMostTheHomePageScore() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "送養", "http://s/a", "http://s/b")   // 本頁 2 分
                .page("http://s/a", "子頁", "送養 送養 送養")                     // 6 分
                .page("http://s/b", "子頁", "送養 送養 送養");                    // 6 分
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        assertEquals(2 + 2, t.getScore(), 1e-9);          // 子頁本來可加 6 分，只能加到 2 分

        FakeHTMLHandler shop = new FakeHTMLHandler()
                .page("http://p/", "寵物店", "價格", "http://p/a")
                .page("http://p/a", "子頁", "送養 送養 送養");
        Tree p = new Tree("店", "http://p/", List.of(new Keyword("送養", 2.0), new Keyword("價格", -2.0)));
        p.buildTree(shop);
        assertEquals(-2, p.getScore(), 1e-9);             // 首頁負分：子頁加不了分
    }

    @Test
    void pageMostlyAboutTheOtherSpeciesIsDiscounted() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://cat/", "貓咪送養", "貓 貓 貓 狗 送養 送養 送養 送養 送養");
        List<Keyword> dogSearch = List.of(new Keyword("狗", 1.0), new Keyword("送養", 2.0));
        Tree t = new Tree("貓站", "http://cat/", dogSearch);
        t.buildTree(h);
        assertTrue(t.getRoot().isOffTopic());
        assertEquals((1 + 10) * Node.OFF_TOPIC_FACTOR, t.getScore(), 1e-9);   // 本來 11 分，打 2 折

        Tree both = new Tree("貓站", "http://cat/", List.of(new Keyword("送養", 2.0), new Keyword("狗", 1.0),
                new Keyword("貓", 1.0)));
        both.buildTree(h);
        assertFalse(both.getRoot().isOffTopic());                                // 狗貓都找：不打折
    }

    @Test
    void adoptionListingGetsBonusAndArticleGetsPenalty() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/adopt", "待認養動物",
                        "待認養 小黑 性別 公 年齡 2 毛色 黑 品種 米克斯 體型 中 認養申請 送養")
                .page("http://s/blog/1", "領養狗懶人包", "送養");
        Tree listing = new Tree("站", "http://s/adopt", KWS);
        listing.buildTree(h);
        assertEquals(3, listing.getAdoptionLevel());
        assertEquals(2 + Node.ANIMAL_BONUS, listing.getScore(), 1e-9);   // 送養 1 次 × 2，再加 60

        Tree article = new Tree("站", "http://s/blog/1", KWS);
        article.buildTree(h);
        assertTrue(article.getRoot().isArticle());
        assertEquals(2 * Node.ARTICLE_FACTOR, article.getScore(), 1e-9);  // 文章打 4 折
    }

    @Test
    void mentionCountAddsUpAllPages() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "柴柴 送養", "http://s/a")
                .page("http://s/a", "子頁", "柴犬 柴犬 shiba");
        Tree t = new Tree("站", "http://s/", List.of(Keyword.breed(Breed.find("柴犬"), 4.0)));
        t.buildTree(h);
        assertEquals(4, t.mentionCount("柴犬"));
        assertEquals(0, t.mentionCount("柯基"));
    }

    @Test
    void buildTreeStopsAtSixPagesAndOneLevel() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "",
                        "http://s/1", "http://s/2", "http://s/3", "http://s/4",
                        "http://s/5", "http://s/6", "http://s/7")
                .page("http://s/1", "一", "", "http://s/deep");   // 第二層，不該被抓
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        assertEquals(6, t.toList().size());
        assertFalse(h.fetched.contains("http://s/deep"));
        assertFalse(h.fetched.contains("http://s/6"));
    }

    @Test
    void duplicateAndHomeLinksAreSkipped() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "", "http://s/a", "http://s/a", "http://s/");
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        assertEquals(2, t.toList().size());
    }

    @Test
    void appendRejectsUrlAlreadyInTree() {
        Tree t = new Tree("站", "http://s/", KWS);
        Node root = t.getRoot();
        assertTrue(t.append(root, new Node("http://s/a", root, KWS)));
        assertFalse(t.append(root, new Node("http://s/a", root, KWS)));
    }

    @Test
    void toListIsPreOrderAndBestPageHasHighestOwnScore() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "送養", "http://s/a", "http://s/b")
                .page("http://s/a", "A", "")
                .page("http://s/b", "B", "送養 送養 送養");
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        List<Node> pages = t.toList();
        assertEquals("http://s/", pages.get(0).getUrl());
        assertEquals("http://s/b", t.bestPage().getUrl());
        assertEquals(1, t.bestPage().getLevel());
    }

    @Test
    void previewImagesStartFromBestPageAndStopAtFour() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "送養", "http://s/a", "http://s/b")
                .page("http://s/a", "A", "")
                .page("http://s/b", "B", "送養 送養 送養")
                .images("http://s/", "home1.jpg", "dup.jpg")
                .images("http://s/a", "a1.jpg", "a2.jpg")
                .images("http://s/b", "b1.jpg", "dup.jpg");
        Tree t = new Tree("站", "http://s/", KWS);
        t.buildTree(h);
        // 先拿 bestPage（B）的圖，再依前序補首頁、A；重複的只留一張
        assertEquals(List.of("b1.jpg", "dup.jpg", "home1.jpg", "a1.jpg"), t.getPreviewImages());
        assertTrue(new Tree("空", "http://x/", KWS).getPreviewImages().isEmpty());   // 沒圖就是空清單
    }

    @Test
    void previewImagesFollowTheSpeciesBeingSearched() {
        FakeHTMLHandler h = new FakeHTMLHandler()
                .page("http://s/", "首頁", "送養")
                .images("http://s/", "p1.jpg|可愛狗狗小黑", "p2.jpg", "pets/cat_03.jpg", "p4.jpg|橘貓咪咪",
                        "category.jpg");
        Tree cats = new Tree("站", "http://s/", List.of(new Keyword("貓", 1.0)));
        cats.buildTree(h);
        // 找貓：先放看得出是貓的，再放看不出物種的；alt 寫狗的不放；category 不是 cat
        assertEquals(List.of("pets/cat_03.jpg", "p4.jpg", "p2.jpg", "category.jpg"), cats.getPreviewImages());

        Tree dogs = new Tree("站", "http://s/", List.of(new Keyword("狗", 1.0)));
        dogs.buildTree(h);
        assertEquals(List.of("p1.jpg", "p2.jpg", "category.jpg"), dogs.getPreviewImages());
    }
}
