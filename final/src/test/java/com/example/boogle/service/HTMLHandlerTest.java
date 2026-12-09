package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** B 的驗收測試：HTMLHandler 的解析功能（除了最後一個以外都不需要網路）。 */
@Disabled("B：完成 HTMLHandler 後刪掉這行")
class HTMLHandlerTest {

    private final HTMLHandler h = new HTMLHandler();

    @Test
    void getBodyKeepsOnlyVisibleText() {
        String html = "<html><head><title>認養</title><style>.送養{color:red}</style></head>"
                + "<body><script>var 送養 = 1;</script><p>歡迎<b>送養</b>狗</p><!-- 送養 --></body></html>";
        String body = h.getBody(html);
        assertTrue(body.contains("送養"));
        assertFalse(body.contains("<"));
        assertFalse(body.contains("var"));
        assertFalse(body.contains("color"));
        // 只剩 <p> 裡的那一個「送養」
        assertEquals(1, body.split("送養", -1).length - 1);
    }

    @Test
    void getPageNameUsesTitleOrHost() {
        assertEquals("認養專區", h.getPageName("<title> 認養專區 </title>", "https://www.example.com/a"));
        assertEquals("www.example.com", h.getPageName("", "https://www.example.com/a"));
    }

    @Test
    void getSubLinkReturnsAbsoluteSameSiteLinksOnly() {
        String html = "<a href=\"a.html\">A</a>"
                + "<a href='/b'>B</a>"
                + "<a href=\"https://www.example.com/c\">C</a>"
                + "<a href=\"https://other.com/d\">外站</a>"
                + "<a href=\"#top\">錨點</a>"
                + "<a href=\"javascript:void(0)\">JS</a>"
                + "<a href=\"mailto:x@example.com\">信</a>"
                + "<a href=\"photo.jpg\">圖</a>";
        List<String> links = h.getSubLink(html, "https://www.example.com/dir/index.html");
        assertEquals(List.of(
                "https://www.example.com/dir/a.html",
                "https://www.example.com/b",
                "https://www.example.com/c"), links);
    }

    @Test
    void getSubLinkRemovesDuplicatesAndFragments() {
        String html = "<a href=\"a.html\">A</a><a href=\"a.html#x\">A</a><a href=\"a.html\">A</a>";
        assertEquals(1, h.getSubLink(html, "https://www.example.com/").size());
    }

    @Test
    void getHTMLReturnsEmptyStringWhenSiteIsDown() {
        // 連到不存在的服務：不能丟例外，要回傳空字串
        assertEquals("", h.getHTML("http://localhost:1/"));
    }
}
