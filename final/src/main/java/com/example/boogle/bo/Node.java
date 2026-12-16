package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.List;

import com.example.boogle.service.HTMLHandler;

/**
 * Node：一個 Node 就是一個網頁。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › Node
 *
 * TODO(A)
 *  [x] calculateSum()：sum = ownScore() + 0.5 × 各子頁 sum（子頁合計最多加到 ownScore）
 *  [ ] （加分）子頁連結排序：連結文字含關鍵字的子頁排前面，選單連結排後面
 *  [x] （可考慮）子頁的貢獻不超過本頁 ownScore，避免網站只靠子頁數量取勝
 *
 * fixture() 只給 mock 模式和測試用，請不要刪。
 */
public class Node {
    /** 子頁分數加回父節點時的折扣。 */
    public static final double CHILD_DISCOUNT = 0.5;
    /** 頁面主要在講「另一種」動物時（例如搜狗卻是貓的送養頁），正分打 2 折。 */
    public static final double OFF_TOPIC_FACTOR = 0.2;
    /** 認養專區或待認養列表（AdoptionClassifier 第 2 級）的加分。 */
    public static final double LISTING_BONUS = 30;
    /** 有個別待認養動物資料（第 3 級）的加分。 */
    public static final double ANIMAL_BONUS = 60;
    /**
     * 文章（部落格、懶人包、指南、新聞、新聞網站的標籤頁…）的關鍵字分數只算 4 成。
     * 原本是固定扣 30 分，但新聞標籤頁一頁就能拿到上百分，扣 30 分壓不下來，所以改成打折。
     */
    public static final double ARTICLE_FACTOR = 0.4;

    // 網頁名稱，取自網頁標題
    private String name;
    // 網址
    private final String url;
    // 父節點，首頁為 null
    private final Node parent;
    // 子頁
    private final List<Node> children = new ArrayList<>();
    // 本頁的各個關鍵字與次數
    private final List<Keyword> keywords = new ArrayList<>();
    // 本頁找到的子頁連結，交給 Tree 展開
    private List<String> subLinks = new ArrayList<>();
    // 本頁可能是動物照片的圖片網址（只顯示，不計分）
    private List<HTMLHandler.PageImage> images = new ArrayList<>();
    // 本頁找到的可以領養的動物（見 AnimalFinder）；文章、沒提到領養的頁面不找
    private List<Animal> animals = new ArrayList<>();
    // 本頁提到「別的物種」的次數比「要找的物種」多：例如搜狗時，這頁大多在講貓
    private boolean offTopic;
    // 本頁的領養等級 0～3（見 AdoptionClassifier），以及是不是文章
    private int adoptionLevel;
    private boolean article;
    // 本頁加上子頁的加權總分
    private double sum;

    /** 建構子；複製一份 keywords 給本頁計數。 */
    public Node(String url, Node parent, List<Keyword> keywords) {
        this.url = url;
        this.parent = parent;
        for (Keyword k : keywords) this.keywords.add(k.copy());
    }

    /** 呼叫 HTMLHandler 下載本頁，取得 name 與 subLinks，並計算各關鍵字次數。 */
    public void buildKeywords(HTMLHandler h) {
        String html = h.getHTML(url);
        name = h.getPageName(html, url);
        String body = h.getBody(html);
        for (Keyword k : keywords) k.countIn(body);
        offTopic = isAboutOtherSpecies(body);
        adoptionLevel = AdoptionClassifier.classify(name, url, body);
        article = AdoptionClassifier.isArticle(name, url);
        subLinks = h.getSubLink(html, url);
        images = h.getImages(html, url);
        // 順便找動物卡片：這時網頁已經在手上，不用再下載或再讀一次
        if (adoptionLevel >= 1 && !isDiscountedArticle()) {
            try {
                animals = AnimalFinder.fromPage(html, url, name, null);
            } catch (RuntimeException e) {
                animals = new ArrayList<>();   // 找動物出錯不影響計分
            }
        }
    }

    /** 本頁各關鍵字分數加總。 */
    public double ownScore() {
        double s = 0;
        for (Keyword k : keywords) s += k.getScore();
        s *= topicFactor(keywords);
        // 文章的關鍵字分數打 4 折（扣分照扣）
        if (isDiscountedArticle() && s > 0) s *= ARTICLE_FACTOR;
        // 待認養列表加分
        s += adoptionBonus();
        // 只打折正分；負分（例如寵物店被扣的分）照扣
        return (offTopic && s > 0) ? s * OFF_TOPIC_FACTOR : s;
    }

    /** 搜題目字時，只提到題目字或只提到貓狗的網頁打幾折。 */
    static final double TOPIC_ALONE_FACTOR = 0.1;

    /**
     * 搜「iphone18」這類題目字時，要找的是「同時提到 iphone18 和貓狗」的網頁：
     * 兩邊都有提到 → 1；只有一邊 → TOPIC_ALONE_FACTOR。不是題目字搜尋 → 1。
     */
    static double topicFactor(List<Keyword> counted) {
        if (!AdoptionClassifier.topicOnly(counted)) return 1;
        java.util.Set<String> topic = new java.util.HashSet<>(AdoptionClassifier.topicWords(counted));
        int topicHits = 0, petHits = 0;
        for (Keyword k : counted) {
            if (topic.contains(k.getName())) topicHits += k.getCount();
            else if (!Species.mentionedIn(k.getName()).isEmpty()) petHits += k.getCount();
        }
        return topicHits > 0 && petHits > 0 ? 1 : TOPIC_ALONE_FACTOR;
    }

    /**
     * 只找一種動物時（例如只找狗），比較本頁提到「要找的」和「別的」物種各幾次。
     * 別的物種比較多，就當作這頁主要在講別的動物。狗貓都找時不判斷。
     */
    private boolean isAboutOtherSpecies(String body) {
        java.util.Set<Species> wanted = Species.wantedBy(keywords);
        if (wanted.size() == Species.values().length) return false;
        int wantedCount = 0, otherCount = 0;
        for (Species s : Species.values()) {
            if (wanted.contains(s)) wantedCount += s.countIn(body);
            else otherCount += s.countIn(body);
        }
        return otherCount > wantedCount;
    }

   /** sum = ownScore() + 0.5 × 各子頁 sum，回傳給 Tree。 */
    public double calculateSum() {
        double own = ownScore();
        double fromChildren = 0;
        for (Node child : children) {
            fromChildren += CHILD_DISCOUNT * child.getSum();
        }
        // 子頁加的分最多等於本頁的分數：網站要靠「首頁本身就和領養有關」拿分，
        // 不能靠選單連到一堆其他文章灌分。本頁 0 分或負分時，子頁加不了分（扣分照扣）。
        fromChildren = Math.min(fromChildren, Math.max(own, 0));
        sum = own + fromChildren;
        return sum;
    }

    /** 所在層數，首頁為 0。 */
    public int getLevel() {
        return parent == null ? 0 : parent.getLevel() + 1;
    }

    /** 是否為首頁。 */
    public boolean isRoot() {
        return parent == null;
    }

    /** 只給 mock 模式和測試用：直接建立一個已計分的節點，不連網。 */
    public static Node fixture(String name, String url, Node parent, List<Keyword> countedKeywords, double sum) {
        Node n = new Node(url, parent, List.of());
        n.name = name;
        n.keywords.addAll(countedKeywords);
        n.sum = sum;
        if (parent != null) parent.addChild(n);
        return n;
    }

    void addChild(Node child) {
        children.add(child);
    }

    public String getName()            { return name == null ? url : name; }
    public String getUrl()             { return url; }
    public Node getParent()            { return parent; }
    public List<Node> getChildren()    { return children; }
    public List<Keyword> getKeywords() { return keywords; }
    public List<String> getSubLinks()  { return subLinks; }
    public List<HTMLHandler.PageImage> getImages() { return images; }
    public List<Animal> getAnimals()   { return animals; }
    public double getSum()             { return sum; }
    public boolean isOffTopic()        { return offTopic; }
    public int getAdoptionLevel()      { return adoptionLevel; }
    public boolean isArticle()         { return article; }

    /** 依領養等級的加分（已算進 ownScore）。 */
    public double adoptionBonus() {
        if (AdoptionClassifier.topicOnly(keywords)) return 0;   // 搜「咖啡」這類題目字時，領養頁不加分
        if (adoptionLevel >= 3) return ANIMAL_BONUS;
        if (adoptionLevel == 2) return LISTING_BONUS;
        return 0;
    }

    /** 是文章、而且不是待認養清單：關鍵字分數要打折。 */
    public boolean isDiscountedArticle() {
        return article && adoptionLevel < 2 && !AdoptionClassifier.wantsGuide(keywords)   // 想看教學文章時不打折
                && !AdoptionClassifier.topicOnly(keywords);                                // 搜題目字時也不打折
    }
}
