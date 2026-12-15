package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

/** B 的驗收測試：解析、下載與相關搜尋；僅使用本機 HTTP 服務與替身，不連外站。 */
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
    void getImagesKeepsPhotosAndSkipsIcons() {
        String html = "<img src='/logo.png'><img src='images/dog1.jpg' alt='小黑'>"
                + "<img src='placeholder.png' data-src='https://cdn.example.org/pets/2.webp'>"
                + "<img src='a.svg'><img src='x.jpg' width='16' height='16'>"
                + "<img src='data:image/png;base64,AAA'><img src='images/dog1.jpg'>"
                + "<img src='/f/fb.png' alt='Facebook icon'>"
                + "<script>var s = '<img src=\"no.jpg\">';</script>";
        assertEquals(List.of(
                new HTMLHandler.PageImage("https://www.example.com/adopt/images/dog1.jpg", "小黑"),
                new HTMLHandler.PageImage("https://cdn.example.org/pets/2.webp", "")),
                h.getImages(html, "https://www.example.com/adopt/list.aspx?p=1"));
        assertTrue(h.getImages("", "https://www.example.com").isEmpty());
        assertTrue(h.getImages("<img src='a.jpg'>", "not a url").isEmpty());
    }

    @Test
    void getPageNameUsesTitleOrHost() {
        assertEquals("認養專區", h.getPageName("<title> 認養專區 </title>", "https://www.example.com/a"));
        assertEquals("www.example.com", h.getPageName("", "https://www.example.com/a"));
        assertEquals("網頁標題", h.getPageName(
                "<title>網頁標題</title><body><svg><title>圖示說明</title></svg></body>",
                "https://example.com"));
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
        assertEquals(List.of("https://example.com/dir/list?page=2"), h.getSubLink(
                "<a href='?page=2#top'>下一頁</a>", "https://example.com/dir/list?page=1"));
    }

    @Test
    void getHTMLReturnsEmptyStringWhenSiteIsDown() {
        // 連到不存在的服務：不能丟例外，要回傳空字串
        assertEquals("", h.getHTML("http://localhost:1/"));
    }

    @Test
    void decodesEntitiesAndSeparatesBlocksWithoutBreakingInlineWords() {
        assertEquals("送養狗 & 貓 下一頁", h.getBody(
                "<p>送<b>養</b>狗 &amp; 貓</p><p>下一頁</p>"));
        assertEquals("狗 & 貓", h.getPageName("<title>狗 &amp; 貓</title>", "https://example.com"));
        assertEquals("", h.getBody(null));
        assertEquals(List.of(), h.getSubLink(null, "invalid"));
    }

    @Test
    void filtersAttachmentsAndInvalidLinksAndDecodesQueryEntities() {
        String html = "<script>var a='<a href=/fake>fake</a>';</script>"
                + "<a href='//example.com/adopt?a=1&amp;b=2#dog'>領養</a>"
                + "<a href='/photo.JPG?size=1'>圖</a><a href='/guide.PDF#page=1'>PDF</a>"
                + "<a href='data:text/html,hi'>data</a><a href='http://['>壞連結</a>"
                + "<a href='https://example.com.evil.org/'>外站</a>"
                + "<a href='/dir/../adopt?a=1&amp;b=2'>重複</a>";
        assertEquals(List.of("https://example.com/adopt?a=1&b=2"),
                h.getSubLink(html, "https://example.com/index"));
    }

    @Test
    void downloadsCharsetsRedirectsErrorsAndSharesConcurrentCache() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger requests = new AtomicInteger();
        server.createContext("/cached", exchange -> {
            requests.incrementAndGet();
            byte[] bytes = "<title>認養狗</title>".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.createContext("/big5", exchange -> {
            String html = "<meta charset=Big5><p>認養狗</p>";
            byte[] bytes = html.getBytes(Charset.forName("Big5"));
            exchange.sendResponseHeaders(200, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.createContext("/header", exchange -> {
            byte[] bytes = "<meta charset=UTF-8><p>認養狗</p>".getBytes(Charset.forName("Big5"));
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=Big5");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", "/big5");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/error", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        try (var workers = Executors.newFixedThreadPool(6)) {
            var jobs = IntStream.range(0, 12)
                    .mapToObj(i -> workers.submit(() -> h.getHTML(base + "/cached#fragment"))).toList();
            for (var job : jobs) assertEquals("<title>認養狗</title>", job.get());
            assertEquals(1, requests.get());
            for (String path : List.of("/big5", "/header", "/redirect")) {
                assertTrue(h.getHTML(base + path).contains("認養狗"), path);
            }
            assertEquals("", h.getHTML(base + "/error"));
            assertEquals("", h.getHTML("not a url"));
            assertEquals("", h.getHTML("file:///etc/hosts"));
            assertEquals("", h.getHTML(null));
            assertEquals("<title>認養狗</title>", new HTMLHandler().getHTML(base + "/cached"));
            assertEquals(1, requests.get(), "不同搜尋共用快取：10 分鐘內不重複下載");

            // prefetch：同時下載，之後 getHTML 直接從快取拿
            int before = requests.get();
            h.prefetch(List.of(base + "/cached?a=1", base + "/cached?a=2", base + "/cached?a=3"));
            assertEquals(before + 3, requests.get());
            assertEquals("<title>認養狗</title>", h.getHTML(base + "/cached?a=2"));
            assertEquals(before + 3, requests.get(), "prefetch 過的網址不再下載");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void privateAddressesAreBlockedWhenDeployed() throws Exception {
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("127.0.0.1")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("192.168.1.1")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("10.0.0.8")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("169.254.169.254")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("100.64.0.1")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("::1")));
        assertFalse(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("fd00::1")));
        assertTrue(HTMLHandler.isPublicAddress(java.net.InetAddress.getByName("8.8.8.8")));

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/secret", exchange -> {
            byte[] bytes = "<title>內部資料</title>".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/secret";
            assertEquals("", new HTMLHandler(true).getHTML(url));           // 部署時：擋掉
            assertTrue(new HTMLHandler(false).getHTML(url).contains("內部資料")); // 本機開發：照常
        } finally {
            server.stop(0);
        }
    }

    @Test
    void largeAndNonTextResponsesAreLimited() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/huge", exchange -> {
            byte[] chunk = "a".repeat(100_000).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, 0);                             // 長度不明的串流
            try (var body = exchange.getResponseBody()) {
                for (int i = 0; i < 30; i++) body.write(chunk);               // 3 MB
            } catch (java.io.IOException ignored) {
                // 爬蟲讀夠了就關掉連線，這裡寫不進去是正常的
            }
        });
        server.createContext("/video", exchange -> {
            byte[] bytes = new byte[1000];
            exchange.getResponseHeaders().set("Content-Type", "video/mp4");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var body = exchange.getResponseBody()) { body.write(bytes); }
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            assertEquals(HTMLHandler.MAX_BYTES, h.getHTML(base + "/huge").length());   // 截斷在 1 MB
            assertEquals("", h.getHTML(base + "/video"));
            assertTrue(HTMLHandler.isTextType("text/html; charset=Big5"));
            assertTrue(HTMLHandler.isTextType(""));
            assertFalse(HTMLHandler.isTextType("image/jpeg"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void relatedKeywordsEncodeQueriesRemoveDuplicatesAndLimitResults() {
        HTMLHandler fake = new HTMLHandler() {
            @Override
            public String getHTML(String url) {
                assertTrue(url.contains("q=%E8%AA%8D%E9%A4%8A+%26+%E7%8B%97"));
                return "[\"認養 & 狗\",[\"認養\\u72d7\",\"認養狗\",\"\",null,123,"
                        + "\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\",\"10\",\"11\"]]";
            }
        };
        assertEquals(List.of("認養狗", "2", "3", "4", "5", "6", "7", "8", "9", "10"),
                fake.deriveRelativeKeywords(" 認養 & 狗 "));
        assertEquals(List.of(), fake.deriveRelativeKeywords(" "));
        for (String response : List.of("", "<html>error</html>", "{}", "[null,{}]", "null")) {
            HTMLHandler broken = new HTMLHandler() {
                @Override public String getHTML(String url) { return response; }
            };
            assertEquals(List.of(), broken.deriveRelativeKeywords("狗"));
        }
    }
}
