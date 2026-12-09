package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** A 的驗收測試：Node、Tree。用 FakeHTMLHandler，不需要網路、也不用等 B。 */
@Disabled("A：完成 Node、Tree 後刪掉這行")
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
}
