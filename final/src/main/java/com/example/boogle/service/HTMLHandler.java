package com.example.boogle.service;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * B（爬蟲）：下載 HTML、解析文字與站內連結，不執行 JavaScript。
 * 每次搜尋建立一個實體；ConcurrentHashMap 讓平行建樹共用本次下載結果。
 */
public class HTMLHandler {
    public static final int TIMEOUT_SEC = 10;
    private static final Pattern CHARSET = Pattern.compile(
            "(?i)charset\\s*=\\s*[\"']?\\s*([a-zA-Z0-9._:-]+)");
    private static final Pattern META = Pattern.compile("(?is)<meta\\b[^>]*>");
    private static final Pattern NON_TEXT = Pattern.compile(
            "(?is)<!--.*?(?:-->|$)|<(script|style|template)\\b[^>]*>.*?(?:</\\1\\s*>|$)");
    private static final Pattern FILE = Pattern.compile(
            "(?i).*\\.(?:png|jpe?g|gif|webp|svg|ico|bmp|avif|pdf|zip|rar|7z|gz|"
                    + "mp[34]|wav|ogg|webm|mov|avi|css|js|woff2?|ttf|eot|docx?|xlsx?|pptx?)$");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(TIMEOUT_SEC))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** 相同 URL 只下載一次；失敗亦快取空字串，避免反覆等待逾時。 */
    public String getHTML(String url) {
        if (url == null || url.isBlank()) return "";
        try {
            URI uri = withoutFragment(URI.create(url.strip()).normalize());
            if (!isHttp(uri) || uri.getHost() == null || uri.getUserInfo() != null) return "";
            return cache.computeIfAbsent(uri.toString(), this::download);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private String download(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(TIMEOUT_SEC))
                    .header("User-Agent", "Boogle/1.0 (adoption search crawler)")
                    .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.1")
                    .GET().build();
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) return "";
            return new String(response.body(), detectCharset(
                    response.headers().firstValue("Content-Type").orElse(""), response.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (IOException | IllegalArgumentException e) {
            return "";
        }
    }

    /** HTTP header 優先，其次 HTML meta（含 http-equiv），最後 UTF-8。 */
    private Charset detectCharset(String contentType, byte[] bytes) {
        Charset header = charsetIn(contentType);
        if (header != null) return header;
        String prefix = new String(bytes, 0, Math.min(bytes.length, 16384), StandardCharsets.ISO_8859_1);
        Matcher metas = META.matcher(prefix);
        while (metas.find()) {
            Charset meta = charsetIn(metas.group());
            if (meta != null) return meta;
        }
        return StandardCharsets.UTF_8;
    }

    private Charset charsetIn(String value) {
        Matcher matcher = CHARSET.matcher(value);
        if (matcher.find()) {
            try {
                return Charset.forName(matcher.group(1));
            } catch (IllegalArgumentException ignored) {
                // 無效宣告繼續嘗試下一種來源。
            }
        }
        return null;
    }

    /** 去除 script、style、註解與標籤，並解碼 HTML entities。 */
    public String getBody(String html) {
        StringBuilder text = new StringBuilder();
        parse(html, new HTMLEditorKit.ParserCallback() {
            private boolean head;
            @Override
            public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag == HTML.Tag.HEAD || tag == HTML.Tag.TITLE) head = true;
                if (tag.isBlock()) text.append(' ');
            }
            @Override
            public void handleEndTag(HTML.Tag tag, int pos) {
                if (tag == HTML.Tag.HEAD || tag == HTML.Tag.TITLE) head = false;
                if (tag.isBlock()) text.append(' ');
            }
            @Override
            public void handleSimpleTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag == HTML.Tag.BR || tag == HTML.Tag.HR) text.append(' ');
            }
            @Override
            public void handleText(char[] data, int pos) {
                if (!head) text.append(data);
            }
        });
        return cleanText(text.toString());
    }

    /** 取得 title，沒有就用網域名稱；無效 URL 保留原值。 */
    public String getPageName(String html, String url) {
        StringBuilder title = new StringBuilder();
        parse(html, new HTMLEditorKit.ParserCallback() {
            private boolean inTitle;
            private boolean foundTitle;
            @Override
            public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag == HTML.Tag.TITLE && !foundTitle) inTitle = true;
            }
            @Override
            public void handleEndTag(HTML.Tag tag, int pos) {
                if (tag == HTML.Tag.TITLE && inTitle) {
                    inTitle = false;
                    foundTitle = !cleanText(title.toString()).isEmpty();
                }
            }
            @Override
            public void handleText(char[] data, int pos) {
                if (inTitle) title.append(data);
            }
        });
        String name = cleanText(title.toString());
        if (!name.isEmpty()) return name;
        try {
            String host = URI.create(url).getHost();
            return host == null ? url : host;
        } catch (IllegalArgumentException | NullPointerException e) {
            return url;
        }
    }

    /** 依出現順序回傳同網域絕對網址，去重、去錨點並排除附件。 */
    public List<String> getSubLink(String html, String baseUrl) {
        final URI base;
        try {
            base = URI.create(baseUrl);
            if (!isHttp(base) || base.getHost() == null) return List.of();
        } catch (IllegalArgumentException | NullPointerException e) {
            return List.of();
        }
        Set<URI> links = new LinkedHashSet<>();
        parse(html, new HTMLEditorKit.ParserCallback() {
            @Override
            public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag != HTML.Tag.A) return;
                Object value = attrs.getAttribute(HTML.Attribute.HREF);
                if (value == null) return;
                String href = value.toString().strip();
                if (href.isEmpty() || href.startsWith("#")) return;
                try {
                    // URI.resolve("?page=2") 會丟失檔名，查詢字串需沿用目前路徑。
                    URI resolved = href.startsWith("?")
                            ? URI.create(base.toString().split("[?#]", 2)[0] + href)
                            : base.resolve(href);
                    URI target = withoutFragment(resolved.normalize());
                    if (!isHttp(target) || !base.getHost().equalsIgnoreCase(target.getHost())
                            || target.getUserInfo() != null) return;
                    if (target.getPath() != null && FILE.matcher(target.getPath()).matches()) return;
                    links.add(target);
                } catch (IllegalArgumentException ignored) {
                    // 單一破損的 href 不影響其餘連結。
                }
            }
        });
        return links.stream().map(URI::toString).toList();
    }

    /** Google 自動完成；保留順序、去重，最多十個，失敗回傳空清單。 */
    public List<String> deriveRelativeKeywords(String query) {
        if (query == null || query.isBlank()) return List.of();
        String response = getHTML("https://suggestqueries.google.com/complete/search?client=firefox&hl=zh-TW&q="
                + URLEncoder.encode(query.strip(), StandardCharsets.UTF_8));
        if (response.isBlank()) return List.of();
        try {
            JsonNode root = JSON.readTree(response);
            if (root == null || !root.isArray() || root.size() < 2 || !root.get(1).isArray()) return List.of();
            Set<String> terms = new LinkedHashSet<>();
            for (JsonNode item : root.get(1)) {
                if (item.isString() && !item.asString().isBlank()) terms.add(item.asString().strip());
                if (terms.size() == 10) break;
            }
            return new ArrayList<>(terms);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private void parse(String html, HTMLEditorKit.ParserCallback callback) {
        if (html == null || html.isBlank()) return;
        try {
            new ParserDelegator().parse(new StringReader(NON_TEXT.matcher(html).replaceAll("")), callback, true);
        } catch (IOException ignored) {
            // StringReader 無外部 I/O；保留已解析的結果。
        }
    }

    private static String cleanText(String text) {
        return text.replace('\u00a0', ' ').replaceAll("\\s+", " ").strip();
    }

    private static boolean isHttp(URI uri) {
        return "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
    }

    private static URI withoutFragment(URI uri) {
        String value = uri.toString();
        int fragment = value.indexOf('#');
        return fragment < 0 ? uri : URI.create(value.substring(0, fragment));
    }
}
