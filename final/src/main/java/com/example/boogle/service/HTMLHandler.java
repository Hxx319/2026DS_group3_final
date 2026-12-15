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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
 * 下載結果放在所有搜尋共用的快取（成功保留 10 分鐘、失敗 1 分鐘），
 * 同一個網頁短時間內不會重複下載；同時有多個執行緒要同一個網址時，只下載一次。
 */
public class HTMLHandler {
    /** 每頁的連線與讀取逾時（秒）。原本 10 秒，12/15 為了縮短搜尋時間改成 5 秒。 */
    public static final int TIMEOUT_SEC = 5;
    /** 下載成功的網頁在快取保留多久（毫秒）。 */
    static final long CACHE_TTL_MS = 10 * 60 * 1000L;
    /** 下載失敗（空字串）在快取保留多久（毫秒）：短一點，網站恢復後下次搜尋就能重試。 */
    static final long FAILURE_TTL_MS = 60 * 1000L;
    /** 快取最多幾個網頁，避免記憶體無限增加。 */
    static final int CACHE_MAX = 400;

    /** 快取的一筆：下載結果（下載中的話還沒完成）與到期時間。 */
    private static final class Entry {
        final java.util.concurrent.CompletableFuture<String> html = new java.util.concurrent.CompletableFuture<>();
        volatile long expiresAt = Long.MAX_VALUE;   // 下載完成前不會到期
        boolean expired(long now) { return now > expiresAt; }
    }
    private static final ConcurrentHashMap<String, Entry> CACHE = new ConcurrentHashMap<>();

    /** 同時下載子頁用的執行緒（daemon，不會讓程式關不掉）。 */
    private static final java.util.concurrent.ExecutorService FETCH =
            java.util.concurrent.Executors.newFixedThreadPool(32, r -> {
                Thread t = new Thread(r, "boogle-fetch");
                t.setDaemon(true);
                return t;
            });
    private static final Pattern CHARSET = Pattern.compile(
            "(?i)charset\\s*=\\s*[\"']?\\s*([a-zA-Z0-9._:-]+)");
    private static final Pattern META = Pattern.compile("(?is)<meta\\b[^>]*>");
    private static final Pattern NON_TEXT = Pattern.compile(
            "(?is)<!--.*?(?:-->|$)|<(script|style|template)\\b[^>]*>.*?(?:</\\1\\s*>|$)");
    private static final Pattern FILE = Pattern.compile(
            "(?i).*\\.(?:png|jpe?g|gif|webp|svg|ico|bmp|avif|pdf|zip|rar|7z|gz|"
                    + "mp[34]|wav|ogg|webm|mov|avi|css|js|woff2?|ttf|eot|docx?|xlsx?|pptx?)$");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(TIMEOUT_SEC))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** 相同 URL 在快取有效期間只下載一次；失敗也快取 1 分鐘，避免同一次搜尋反覆等待逾時。 */
    public String getHTML(String url) {
        if (url == null || url.isBlank()) return "";
        final String key;
        try {
            URI uri = withoutFragment(URI.create(url.strip()).normalize());
            if (!isHttp(uri) || uri.getHost() == null || uri.getUserInfo() != null) return "";
            key = uri.toString();
        } catch (IllegalArgumentException e) {
            return "";
        }
        long now = System.currentTimeMillis();
        Entry mine = new Entry();
        Entry entry = CACHE.compute(key, (k, old) -> (old != null && !old.expired(now)) ? old : mine);
        if (entry == mine) {
            // 由這個執行緒負責下載；其他要同一網址的執行緒等它的結果
            String html = "";
            try {
                html = download(key);
            } finally {
                mine.expiresAt = System.currentTimeMillis() + (html.isEmpty() ? FAILURE_TTL_MS : CACHE_TTL_MS);
                mine.html.complete(html);
                trimCache();
            }
            return html;
        }
        try {
            return entry.html.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (java.util.concurrent.ExecutionException e) {
            return "";
        }
    }

    /**
     * 同時下載多個網址並放進快取（例如一個網站的子頁），之後 getHTML 直接從快取拿。
     * 等全部下載完才回傳；每個網址本身最多等 TIMEOUT_SEC 秒。
     */
    public void prefetch(java.util.Collection<String> urls) {
        if (urls == null || urls.size() < 2) return;   // 只有一頁就不用另外開執行緒
        List<java.util.concurrent.Future<String>> jobs = new ArrayList<>();
        for (String u : urls) jobs.add(FETCH.submit(() -> getHTML(u)));
        for (java.util.concurrent.Future<String> job : jobs) {
            try {
                job.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (java.util.concurrent.ExecutionException e) {
                // 單一網址出錯不影響其他網址；之後 getHTML 會再處理
            }
        }
    }

    /** 快取太大時，先清掉到期的；還是太大就全部清空。 */
    private static void trimCache() {
        if (CACHE.size() <= CACHE_MAX) return;
        long now = System.currentTimeMillis();
        CACHE.values().removeIf(e -> e.expired(now));
        if (CACHE.size() > CACHE_MAX) CACHE.clear();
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

    /** 每頁最多收幾張圖片。 */
    public static final int MAX_IMAGES = 12;
    /** 不是動物照片的圖：向量圖、動圖、圖示、內嵌資料。 */
    private static final Pattern NOT_PHOTO_EXT = Pattern.compile("(?i).*\\.(?:svg|gif|ico|bmp)$");
    /** 網址或 alt 含這些字的多半是網站裝飾，不是動物。 */
    private static final Pattern NOT_PHOTO_WORD = Pattern.compile(
            "(?i)logo|icon|banner|btn|button|sprite|arrow|loading|spacer|blank|pixel|qrcode|qr-code"
                    + "|facebook|line_|instagram|youtube|twitter|share|social|avatar|placeholder|badge");
    /** 延遲載入的網站常把真正的網址放在這些屬性，src 只是佔位圖。 */
    private static final String[] LAZY_SRC = {"data-src", "data-original", "data-lazy-src"};

    /** 一張圖片：絕對網址與 alt 文字（沒寫 alt 時為空字串），alt 用來判斷是狗還是貓。 */
    public record PageImage(String url, String alt) {}

    /**
     * 取出網頁裡可能是動物照片的圖片（絕對網址、去重、依出現順序，最多 MAX_IMAGES 張）。
     * 圖片常放在 CDN，所以不限同網域；略過圖示、logo、svg/gif、寬或高小於 80 的圖。
     * 只能抓到原始 HTML 裡的 <img>，用 JavaScript 載入的圖片抓不到。
     */
    public List<PageImage> getImages(String html, String baseUrl) {
        final URI base;
        try {
            base = URI.create(baseUrl);
            if (!isHttp(base) || base.getHost() == null) return List.of();
        } catch (IllegalArgumentException | NullPointerException e) {
            return List.of();
        }
        Map<String, PageImage> images = new LinkedHashMap<>();   // 網址 → 圖片，同網址只留第一張
        parse(html, new HTMLEditorKit.ParserCallback() {
            @Override
            public void handleSimpleTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag == HTML.Tag.IMG) collect(attrs);
            }
            @Override
            public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                if (tag == HTML.Tag.IMG) collect(attrs);   // 寫成 <img ...></img> 時
            }
            private void collect(MutableAttributeSet attrs) {
                if (images.size() >= MAX_IMAGES) return;
                String src = null;
                for (String lazy : LAZY_SRC) {
                    Object v = attrs.getAttribute(lazy);
                    if (v != null && !v.toString().isBlank()) { src = v.toString(); break; }
                }
                if (src == null) {
                    Object v = attrs.getAttribute(HTML.Attribute.SRC);
                    if (v == null) return;
                    src = v.toString();
                }
                src = src.strip();
                if (src.isEmpty() || src.startsWith("data:")) return;
                Object alt = attrs.getAttribute(HTML.Attribute.ALT);
                if (alt != null && NOT_PHOTO_WORD.matcher(alt.toString()).find()) return;
                if (tooSmall(attrs.getAttribute(HTML.Attribute.WIDTH))
                        || tooSmall(attrs.getAttribute(HTML.Attribute.HEIGHT))) return;
                try {
                    URI target = withoutFragment(base.resolve(src.replace(" ", "%20")).normalize());
                    if (!isHttp(target) || target.getHost() == null) return;
                    String path = target.getPath() == null ? "" : target.getPath();
                    if (NOT_PHOTO_EXT.matcher(path).matches()) return;
                    if (NOT_PHOTO_WORD.matcher(target.toString()).find()) return;
                    String url = target.toString();
                    images.putIfAbsent(url, new PageImage(url, alt == null ? "" : cleanText(alt.toString())));
                } catch (IllegalArgumentException ignored) {
                    // 單一破損的 src 不影響其餘圖片。
                }
            }
        });
        return new ArrayList<>(images.values());
    }

    /** width / height 屬性是小於 80 的數字（例如 width="24"）就當作圖示。 */
    private static boolean tooSmall(Object value) {
        if (value == null) return false;
        String digits = value.toString().strip().replaceAll("(?i)px$", "");
        try {
            return Integer.parseInt(digits) < 80;
        } catch (NumberFormatException e) {
            return false;   // "100%" 之類的寫法不判斷
        }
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
