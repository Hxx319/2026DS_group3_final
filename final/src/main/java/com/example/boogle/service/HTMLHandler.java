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
    /** 下載成功的網頁在快取保留多久（毫秒）。12/16 從 10 分鐘改成 30 分鐘，搭配 Warmup 每 20 分鐘預先抓一次。 */
    static final long CACHE_TTL_MS = 30 * 60 * 1000L;
    /** 下載失敗（空字串）在快取保留多久（毫秒）：短一點，網站恢復後下次搜尋就能重試。 */
    static final long FAILURE_TTL_MS = 60 * 1000L;
    /** 快取最多幾個網頁，避免記憶體無限增加。 */
    static final int CACHE_MAX = 500;
    /** 每頁最多讀多少位元組；超過就截斷，避免巨大檔案把記憶體吃光。 */
    static final int MAX_BYTES = 1_000_000;
    /** 開放資料（JSON）比網頁大、也比較慢：另外給比較寬的逾時和大小上限，見 getData()。 */
    public static final int DATA_TIMEOUT_SEC = 12;
    static final int DATA_MAX_BYTES = 5_000_000;
    /** 最多跟隨幾次轉址。 */
    static final int MAX_REDIRECTS = 5;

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
    // 轉址自己處理（見 download），每一次都檢查目標是不是內部網路
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(TIMEOUT_SEC))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    /**
     * 是否拒絕抓內部網路（127.0.0.1、192.168.x.x、雲端主機的 169.254.169.254…）。
     * 部署到網路上時一定要開（Dockerfile 設定了 BOOGLE_BLOCK_PRIVATE_HOSTS=true），
     * 否則搜尋結果裡的網頁可以把爬蟲轉址去讀主機內部的資料。本機開發時預設不擋，方便測試。
     */
    private final boolean blockPrivateHosts;

    public HTMLHandler() {
        this("true".equalsIgnoreCase(System.getenv("BOOGLE_BLOCK_PRIVATE_HOSTS"))
                || Boolean.getBoolean("boogle.blockPrivateHosts"));
    }

    public HTMLHandler(boolean blockPrivateHosts) {
        this.blockPrivateHosts = blockPrivateHosts;
    }

    /** 這個主機名稱對應的每一個 IP 都是公開網路的位址才放行；查不到也不放行。 */
    static boolean isPublicHost(String host) {
        if (host == null || host.isBlank()) return false;
        try {
            java.net.InetAddress[] all = java.net.InetAddress.getAllByName(
                    host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host);
            for (java.net.InetAddress a : all) {
                if (!isPublicAddress(a)) return false;
            }
            return all.length > 0;
        } catch (java.net.UnknownHostException | SecurityException e) {
            return false;
        }
    }

    /** 本機、區域網路、連結本地（含雲端主機的 metadata 位址）、電信 NAT、多播等都不算公開位址。 */
    static boolean isPublicAddress(java.net.InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int b0 = b[0] & 0xff, b1 = b[1] & 0xff;
            if (b0 == 0) return false;                                  // 0.0.0.0/8
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return false;       // 100.64.0.0/10 電信 NAT
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return false;      // 198.18.0.0/15 測試用
            if (b0 >= 240) return false;                                // 保留位址
        } else if (b.length == 16) {
            if ((b[0] & 0xfe) == 0xfc) return false;                    // fc00::/7 IPv6 私有位址
        }
        return true;
    }

    private boolean allowed(URI uri) {
        return isHttp(uri) && uri.getHost() != null && uri.getUserInfo() == null
                && (!blockPrivateHosts || isPublicHost(uri.getHost()));
    }

    /** 相同 URL 在快取有效期間只下載一次；失敗也快取 1 分鐘，避免同一次搜尋反覆等待逾時。 */
    public String getHTML(String url) {
        return get(url, TIMEOUT_SEC, MAX_BYTES);
    }

    /** 下載開放資料這類比較大的 JSON：逾時 DATA_TIMEOUT_SEC 秒、最多 DATA_MAX_BYTES；一樣有快取和安全檢查。 */
    public String getData(String url) {
        return get(url, DATA_TIMEOUT_SEC, DATA_MAX_BYTES);
    }

    private String get(String url, int timeoutSec, int maxBytes) {
        if (url == null || url.isBlank()) return "";
        final String key;
        try {
            URI uri = withoutFragment(URI.create(url.strip()).normalize());
            if (!allowed(uri)) return "";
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
                html = download(key, timeoutSec, maxBytes);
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

    private String download(String url, int timeoutSec, int maxBytes) {
        try {
            URI target = URI.create(url);
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                HttpRequest request = HttpRequest.newBuilder(target)
                        .timeout(Duration.ofSeconds(timeoutSec))
                        .header("User-Agent", "Boogle/1.0 (adoption search crawler)")
                        .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.1")
                        .GET().build();
                HttpResponse<java.io.InputStream> response =
                        client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (java.io.InputStream body = response.body()) {
                    int status = response.statusCode();
                    if (status >= 300 && status < 400) {
                        // 轉址：目標一樣要是 http(s)，而且（部署時）不能是內部網路
                        String location = response.headers().firstValue("Location").orElse(null);
                        if (location == null) return fail(url, "轉址沒有目的地 " + status);
                        target = target.resolve(location.strip());
                        if (!allowed(target)) return fail(url, "轉到不允許的網址 " + target);
                        continue;
                    }
                    if (status < 200 || status >= 300) return fail(url, "HTTP " + status + (status == 403 ? "（被網站擋）" : ""));
                    String contentType = response.headers().firstValue("Content-Type").orElse("");
                    if (!isTextType(contentType)) return "";            // 圖片、影片、壓縮檔…不讀（不算失敗）
                    byte[] bytes = body.readNBytes(maxBytes);             // 最多讀 maxBytes
                    return new String(bytes, detectCharset(contentType, bytes));
                }
            }
            return fail(url, "轉址太多次");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (java.net.http.HttpTimeoutException e) {
            return fail(url, "逾時（" + timeoutSec + " 秒）");
        } catch (IOException | IllegalArgumentException e) {
            return fail(url, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : "：" + e.getMessage()));
        }
    }

    /** 下載失敗：在終端機（Render 的 Logs）留一行原因，回傳空字串。 */
    private static String fail(String url, String reason) {
        System.err.println("[下載失敗] " + reason + "：" + url);
        return "";
    }

    /** HTTP header 優先，其次 HTML meta（含 http-equiv），最後 UTF-8。 */
    /** 沒寫類型、或是網頁、純文字、JSON 才讀（相關搜尋會用到 JSON）。 */
    static boolean isTextType(String contentType) {
        if (contentType == null || contentType.isBlank()) return true;
        String t = contentType.toLowerCase();
        return t.contains("html") || t.contains("xml") || t.contains("text/") || t.contains("json");
    }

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
