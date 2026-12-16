package com.example.boogle.bo;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.boogle.service.HtmlDom;

/**
 * AnimalFinder：從任何一個網頁裡找出「動物卡片」（不需要為每個網站寫專用程式）。
 *
 * 做法（用到的資料結構）：
 *  1. HtmlDom 用堆疊把網頁建成樹。
 *  2. 後序深度優先走訪，算出每個節點底下有幾張圖片（存在 IdentityHashMap）。
 *  3. 「卡片」= 底下剛好一張圖片的最大子樹（它的父節點底下有好幾張圖），
 *     而且文字裡看得出性別或年紀（例如「弟弟・6歲」「母、2026年出生」）。
 *  4. 用 HashMap 依「標籤＋class」把卡片分組：同一種排版重複出現 MIN_GROUP 次以上，
 *     才算是一份動物清單（避免把網頁上零星的圖片當成動物）。
 *  5. 從每張卡片取出名字、照片、連結、性別、年紀、縣市。
 * 有價格的卡片（寵物店）不算。
 */
public final class AnimalFinder {
    private AnimalFinder() {}

    /** 同一種排版至少出現幾次才算動物清單。 */
    static final int MIN_GROUP = 3;
    /** 一頁最多取幾隻。 */
    static final int MAX_PER_PAGE = 60;

    static final Pattern SEX_MALE = Pattern.compile(
            "弟弟|男生|男孩|公狗|公貓|公犬|♂|性別[:：\\s]*公|(?<![\\u4e00-\\u9fff])公(?![\\u4e00-\\u9fff司園告開立益寓館])");
    static final Pattern SEX_FEMALE = Pattern.compile(
            "妹妹|女生|女孩|母狗|母貓|母犬|♀|性別[:：\\s]*母|(?<![\\u4e00-\\u9fff])母(?![\\u4e00-\\u9fff親])");
    static final Pattern AGE = Pattern.compile(
            "\\d+(?:\\.\\d+)?\\s*(?:歲|個月|月大|週大)|\\d{4}\\s*年\\s*(?:出生|生)|\\d+\\s*年\\s*\\d+\\s*週|\\d+\\s*週"
                    + "|幼犬|幼貓|成犬|成貓|老犬|老貓");
    private static final Pattern PRICE = Pattern.compile("NT\\$|\\$\\s?\\d|\\d[\\d,]*\\s*元|售價|價格|特價");
    /** 已經被領養、或是「助養」方案（例如「3人已認養」是每月出錢支持，不是帶回家）的卡片不算。 */
    private static final Pattern NOT_AVAILABLE = Pattern.compile(
            "已認養|已領養|已送養|已送出|找到家了|找到家囉|已找到(?:家|新家|主人)|已結案|助養|認養人數|\\d+\\s*人已");
    private static final Pattern FILE_NAME = Pattern.compile("(?i).*\\.(jpe?g|png|gif|webp)$");

    /** 網址路徑裡的英文 dog(s)/puppy → 狗、cat(s)/kitten → 貓（整段比對，category 不算）。 */
    static String speciesWordsInUrl(String url) {
        if (url == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String part : url.toLowerCase(java.util.Locale.ROOT).split("[^a-z]+")) {
            switch (part) {
                case "dog", "dogs", "puppy", "puppies" -> sb.append(" 狗");
                case "cat", "cats", "kitten", "kittens" -> sb.append(" 貓");
                default -> { }
            }
        }
        return sb.toString();
    }

    /** 從一頁 HTML 找動物。pageTitle、source 會一起放進計分文字（例如「領養狗狗 - 巴克幫」）。 */
    public static List<Animal> fromPage(String html, String pageUrl, String pageTitle, String source) {
        List<Animal> result = new ArrayList<>();
        if (html == null || html.isEmpty()) return result;
        HtmlDom.Node root = HtmlDom.parse(html);
        Map<HtmlDom.Node, Integer> imgs = countImages(root);

        // 依「標籤＋class」分組
        Map<String, List<HtmlDom.Node>> groups = new LinkedHashMap<>();
        Deque<HtmlDom.Node> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {
            HtmlDom.Node n = stack.pop();
            if (n.isText()) continue;
            int count = imgs.getOrDefault(n, 0);
            boolean card = count == 1 && n.parent != null && imgs.getOrDefault(n.parent, 0) > 1;
            if (card) {
                String text = n.text();
                if (text.length() >= 4 && text.length() <= 400 && looksLikeAnimal(text)
                        && !PRICE.matcher(text).find() && !NOT_AVAILABLE.matcher(text).find()) {
                    String key = n.tag + "." + (n.attr("class") == null ? "" : n.attr("class").trim());
                    groups.computeIfAbsent(key, k -> new ArrayList<>()).add(n);
                }
                continue;   // 卡片裡面不用再找
            }
            if (count > 0) {
                for (int i = n.children.size() - 1; i >= 0; i--) stack.push(n.children.get(i));
            }
        }

        URI base = toUri(pageUrl);
        String context = (pageTitle == null ? "" : pageTitle) + " " + (source == null ? "" : source);
        // 卡片自己沒寫是狗是貓時，看這頁的標題和網址（例如 PACK 的 /dogs/、meetpets 的 /pets/cat）
        Set<Species> pageSpecies = Species.mentionedIn((pageTitle == null ? "" : pageTitle) + " " + speciesWordsInUrl(pageUrl));
        for (List<HtmlDom.Node> group : groups.values()) {
            if (group.size() < MIN_GROUP) continue;
            for (HtmlDom.Node card : group) {
                if (result.size() >= MAX_PER_PAGE) return result;
                Animal a = toAnimal(card, base, pageUrl, context, pageSpecies, source);
                if (a != null) result.add(a);
            }
        }
        return result;
    }

    /** 文字裡看得出性別或年紀，才像一張動物卡片。 */
    static boolean looksLikeAnimal(String text) {
        return SEX_MALE.matcher(text).find() || SEX_FEMALE.matcher(text).find() || AGE.matcher(text).find();
    }

    /** 後序走訪：每個節點底下（含自己）有幾張圖片。 */
    private static Map<HtmlDom.Node, Integer> countImages(HtmlDom.Node root) {
        Map<HtmlDom.Node, Integer> imgs = new IdentityHashMap<>();
        Deque<HtmlDom.Node> stack = new ArrayDeque<>();
        Deque<HtmlDom.Node> order = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {            // 先序放進 order，再反過來就是「子節點先於父節點」
            HtmlDom.Node n = stack.pop();
            order.push(n);
            for (HtmlDom.Node c : n.children) if (!c.isText()) stack.push(c);
        }
        while (!order.isEmpty()) {
            HtmlDom.Node n = order.pop();
            int c = "img".equals(n.tag) ? 1 : 0;
            for (HtmlDom.Node ch : n.children) c += imgs.getOrDefault(ch, 0);
            imgs.put(n, c);
        }
        return imgs;
    }

    private static Animal toAnimal(HtmlDom.Node card, URI base, String pageUrl, String context,
                                   Set<Species> pageSpecies, String source) {
        String text = card.text();
        HtmlDom.Node img = card.find("img").get(0);
        String photo = resolve(base, firstNonBlank(img.attr("data-src"), img.attr("data-original"), img.attr("src")));
        if (photo != null && photo.startsWith("data:")) photo = null;

        HtmlDom.Node a = firstLink(card);
        String link = a == null ? null : resolve(base, a.attr("href"));
        if (link == null || !(link.startsWith("http://") || link.startsWith("https://"))) link = pageUrl;

        String name = nameOf(card, a, img, text);
        Set<Species> s = Species.mentionedIn(text);
        if (s.size() != 1) s = pageSpecies;
        String species = s.size() == 1 ? (s.contains(Species.DOG) ? "狗" : "貓") : null;
        String sex = SEX_MALE.matcher(text).find() ? "公" : SEX_FEMALE.matcher(text).find() ? "母" : null;
        Matcher age = AGE.matcher(text);
        City city = City.find(text);
        if (city == null) {                              // 卡片只寫行政區（「板橋」）時，換成縣市
            String byDistrict = Place.uniqueCityOf(text);
            if (byDistrict != null) city = City.find(byDistrict);
        }
        // 計分文字補上種類（卡片上常只寫名字和年紀，補了「狗」「貓」才比對得到搜尋字）
        return new Animal(name, species, sex, age.find() ? age.group().replaceAll("\\s+", "") : null,
                city == null ? null : city.getName(), photo, link, source,
                name + " " + text + " " + context + (species == null ? "" : " " + species));
    }

    /** 名字：連結的 title → 圖片 alt（不是檔名的話）→ class 有 name 的元素 → 標題標籤 → class 有 title 的元素 → 前 20 個字。 */
    private static String nameOf(HtmlDom.Node card, HtmlDom.Node a, HtmlDom.Node img, String text) {
        if (a != null && notBlank(a.attr("title"))) return a.attr("title").trim();
        String alt = img.attr("alt");
        if (notBlank(alt) && !FILE_NAME.matcher(alt.trim()).matches() && alt.trim().length() <= 20) return alt.trim();
        String byClass = textOfClass(card, "name");
        if (byClass != null) return byClass;
        for (String h : new String[]{"h1", "h2", "h3", "h4", "h5", "h6"}) {
            for (HtmlDom.Node n : card.find(h)) {
                String t = n.text();
                if (!t.isEmpty() && t.length() <= 20) return t;
            }
        }
        String byTitle = textOfClass(card, "title");
        if (byTitle != null) return byTitle;
        return text.length() <= 20 ? text : text.substring(0, 20) + "…";
    }

    private static String textOfClass(HtmlDom.Node card, String word) {
        Deque<HtmlDom.Node> stack = new ArrayDeque<>();
        stack.push(card);
        while (!stack.isEmpty()) {
            HtmlDom.Node n = stack.pop();
            String cls = n.attr("class");
            if (cls != null && cls.toLowerCase().contains(word)) {
                String t = n.text();
                if (!t.isEmpty() && t.length() <= 30) return t;
            }
            for (int i = n.children.size() - 1; i >= 0; i--) {
                if (!n.children.get(i).isText()) stack.push(n.children.get(i));
            }
        }
        return null;
    }

    /** 卡片裡第一個有 href 的連結；卡片外面包著連結（例如 <a><div>卡片</div></a>）也算。 */
    private static HtmlDom.Node firstLink(HtmlDom.Node card) {
        for (HtmlDom.Node a : card.find("a")) {
            if (notBlank(a.attr("href")) && !a.attr("href").startsWith("#")) return a;
        }
        for (HtmlDom.Node p = card.parent; p != null; p = p.parent) {
            if ("a".equals(p.tag) && notBlank(p.attr("href"))) return p;
        }
        return null;
    }

    private static URI toUri(String url) {
        try {
            return url == null ? null : URI.create(url.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String resolve(URI base, String ref) {
        if (!notBlank(ref)) return null;
        String r = ref.strip().replace(" ", "%20");
        try {
            return base == null ? URI.create(r).toString() : base.resolve(r).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (notBlank(v)) return v;
        return null;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
