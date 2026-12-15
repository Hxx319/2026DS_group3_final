package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 用堆疊建 HTML 樹。 */
class HtmlDomTest {

    @Test
    void buildsNestedTreeWithVoidElements() {
        HtmlDom.Node root = HtmlDom.parse("<div class='a'><a href=\"/x\"><img src=1.jpg><b>金寶</b></a><br>弟弟</div>");
        HtmlDom.Node div = root.children.get(0);
        assertEquals("div", div.tag);
        assertEquals("a", div.attr("class"));
        assertEquals(3, div.children.size());                  // a、br、文字
        HtmlDom.Node a = div.children.get(0);
        assertEquals(List.of("img", "b"), List.of(a.children.get(0).tag, a.children.get(1).tag));
        assertEquals("金寶 弟弟", div.text());
    }

    @Test
    void toleratesBrokenHtml() {
        HtmlDom.Node root = HtmlDom.parse("<ul><li>一<li>二</ul></span><p>三<p>四");
        HtmlDom.Node ul = root.children.get(0);
        assertEquals(2, ul.children.size());                   // 沒關的 <li> 自動關掉
        assertEquals("二", ul.children.get(1).text());
        assertEquals(3, root.children.size());                 // ul、p、p（多出來的 </span> 被忽略）
    }

    @Test
    void skipsScriptsCommentsAndDecodesEntities() {
        HtmlDom.Node root = HtmlDom.parse("<p>弟弟 &#8226; 6歲 &amp; 親人<!-- 註解 --></p><script>var s='<p>不要</p>';</script>");
        assertEquals("弟弟 • 6歲 & 親人", root.text());
        assertEquals(1, root.find("p").size());
    }
}
