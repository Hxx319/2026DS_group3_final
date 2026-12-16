package com.example.boogle.bo;

import java.util.regex.Matcher;
import java.util.List;
import java.util.regex.Pattern;

/**
 * AdoptionClassifier：判斷一頁是不是「真的可以去領養」的頁面，用來加分或扣分。
 *
 * 等級（只看規則，不代表網站上的動物現在一定還能領養）：
 *  0 = 跟領養無關、空白頁、買賣寵物的頁面
 *  1 = 有提到領養（一般介紹、新聞、指南）
 *  2 = 認養專區或待認養列表
 *  3 = 有個別動物的資料（性別、年齡、編號…）、而且寫著待認養和怎麼申請
 *
 * 另外判斷這頁是不是「文章」（部落格、懶人包、指南、須知…）：文章最多只算 1 級，
 * 因為指南裡也常寫「年齡」「認養申請」，不能因此當成待認養清單。
 *
 * 加減分寫在 Node.ownScore()；物種是否相符交給 Node 的「別種動物打 2 折」處理，這裡不判斷。
 * 規則改寫自組員提供的 apply_boogle_fix.py。
 */
public final class AdoptionClassifier {
    private AdoptionClassifier() {}

    private static final Pattern ADOPTION = Pattern.compile(
            "領養|認養|送養|收容|待領養|待認養|動物之家|adopt(?:ion|able)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern ACTIVE = Pattern.compile(
            "待認養|待領養|開放認養|開放領養|可認養|可領養|等待認養|尋找新家|送養中|認養中|領養中|available for adoption",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DIRECTORY = Pattern.compile(
            "認養專區|領養專區|認養列表|領養列表|認養動物|待認養動物|待領養動物|認養公告|領養公告|找狗狗|找貓咪"
                    + "|find.a.dog|pets/(?:dog|cat)|/adopt",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INDIVIDUAL = Pattern.compile(
            "收容編號|認養編號|動物編號|晶片號碼|動物名稱|性別|年齡|毛色|品種|體型|animal id", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTACT = Pattern.compile(
            "聯絡送養人|聯絡方式|認養申請|領養申請|我要認養|我要領養|認養表單|領養表單|認養聯絡|聯絡電話|申請認養|申請領養",
            Pattern.CASE_INSENSITIVE);
    /** 看標題和網址就好：很多收容所的頁尾會寫「不要購買」，不能因此當成賣寵物。 */
    private static final Pattern SOLD = Pattern.compile(
            "購買幼犬|購買幼貓|寵物買賣|幼犬買賣|幼貓買賣|幼犬出售|幼貓出售|寵物販售|售價|立即購買|加入購物車",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPIRED = Pattern.compile(
            "已認養|已領養|已送養|停止送養|認養截止|已找到主人|已找到新家|已結案|已售出", Pattern.CASE_INSENSITIVE);
    /** 文章的標題常見寫法。 */
    private static final Pattern ARTICLE_TITLE = Pattern.compile(
            "懶人包|指南|須知|攻略|注意事項|全攻略|怎麼|如何|新手|知識|總整理|整理|心得|分享|推薦|必讀|一覽|是什麼|教學"
                    + "|新聞|報導|快訊|專題|記者|關鍵字|標籤|搜尋結果|相關文章|討論",
            Pattern.CASE_INSENSITIVE);
    /** 文章的網址常見寫法。 */
    private static final Pattern ARTICLE_URL = Pattern.compile(
            "/blog|/article|/news|/post|/posts/|/zt/|/knowledge|/guide|guide-to"
                    // 新聞網站的標籤頁、關鍵字頁、搜尋頁：同一頁列出幾十則新聞標題，關鍵字一大堆，但不能領養
                    + "|/tag/|/tags/|/tagging/|/keyword/|/topic/|/search|/category/|/forum|/thread"
                    // 常見新聞網站（整個網站都算文章）
                    + "|ettoday\\.net|storm\\.mg|udn\\.com|ftvnews\\.com|cna\\.com\\.tw|ltn\\.com|chinatimes\\.com"
                    + "|setn\\.com|tvbs\\.com|nownews\\.com|ctwant\\.com|mirrormedia|newtalk\\.tw|pts\\.org\\.tw"
                    + "|news\\.yahoo|tw\\.news|businesstoday|cw\\.com\\.tw|dcard\\.tw|ptt\\.cc|mobile01",
            Pattern.CASE_INSENSITIVE);

    /** 個別動物資料的詞至少出現幾次才算（列表頁每隻動物都會寫性別、年齡…，文章通常只提一兩次）。 */
    static final int MIN_PROFILE_HITS = 5;

    /** 搜尋字有這些詞，代表使用者想看教學文章（例如「領養 指南」「領養狗 流程」）。 */
    private static final Pattern GUIDE_INTENT = Pattern.compile(
            "指南|教學|流程|須知|懶人包|攻略|注意事項|怎麼|如何|步驟|條件|準備|心得|文章|知識|新手");

    /**
     * 使用者是不是想看教學文章：正權重的關鍵字裡有「指南、教學、流程…」。
     * 這時文章不打折、結果頁也不藏文章；其他時候只顯示可以領養的平台。
     */
    public static boolean wantsGuide(java.util.Collection<Keyword> keywords) {
        for (Keyword k : keywords) {
            if (k.getWeight() > 0 && GUIDE_INTENT.matcher(k.getName()).find()) return true;
        }
        return false;
    }

    /** 跟寵物、領養有關的詞（包含這些詞的搜尋字不算「題目字」）。 */
    private static final Pattern PET_WORDS = Pattern.compile(
            "領養|認養|送養|收養|收容|流浪|動物|中途|浪浪|寵物|毛孩|毛小孩|狗|犬|貓|喵|汪|購買|買賣|出售|販售|價格|犬舍|品種"
                    // 毛色也算（「黑色 貓」「🖤」不是無關的字）
                    + "|黑色|白色|橘色|黃色|咖啡色|棕色|灰色|毛色|虎斑|三花|玳瑁|花色"
                    // 年紀也算（「幼年」「3歲以下」不是無關的字）
                    + "|幼犬|幼貓|幼年|幼齡|成犬|成貓|成年|老犬|老貓|老狗|老年|高齡|銀髮|歲|個月");
    /** 領養意圖（和 AbstractCommand.ADOPTION_INTENT 相同）。 */
    private static final Pattern ADOPTION_WORDS = Pattern.compile("領養|認養|送養|收養|收容|流浪|動物之家|中途|浪浪");

    /**
     * 題目字：使用者輸入、跟領養和貓狗都無關的詞，例如「咖啡」「iPhone」「疫苗」。
     * 不算的：品種（柴犬）、縣市（台北）、領養和貓狗的詞、指南這類詞、負權重的詞。
     */
    public static List<String> topicWords(java.util.Collection<Keyword> keywords) {
        List<String> words = new java.util.ArrayList<>();
        for (Keyword k : keywords) {
            String n = k.getName();
            if (k.getWeight() <= 0 || k.isBreed() || k.isCity()) continue;
            if (PET_WORDS.matcher(n).find() || GUIDE_INTENT.matcher(n).find()) continue;
            if (Breed.find(n) != null || City.find(n) != null || Place.isPlace(n)) continue;
            words.add(n);
        }
        return words;
    }

    /**
     * 只有題目字、沒有領養意圖（例如搜「咖啡」，不是「咖啡 領養」）：
     * 這時改找「同時提到這個字和貓狗」的網頁——不補領養詞、領養頁不加分、文章不打折、不藏非領養網站。
     */
    public static boolean topicOnly(java.util.Collection<Keyword> keywords) {
        if (topicWords(keywords).isEmpty()) return false;
        for (Keyword k : keywords) {
            if (k.getWeight() > 0 && ADOPTION_WORDS.matcher(k.getName()).find()) return false;
        }
        return true;
    }

    /** 這頁是不是文章（看標題和網址）。 */
    public static boolean isArticle(String title, String url) {
        return (title != null && ARTICLE_TITLE.matcher(title).find())
                || (url != null && ARTICLE_URL.matcher(url).find());
    }

    /** body 是網頁的可見文字（HTMLHandler.getBody 的結果）。 */
    public static int classify(String title, String url, String body) {
        String text = body == null ? "" : body;
        String heading = (title == null ? "" : title) + " " + (url == null ? "" : url);
        if (text.isBlank()) return 0;                       // 下載失敗不能當成領養頁
        boolean adoption = ADOPTION.matcher(text).find() || ADOPTION.matcher(heading).find();
        if (!adoption) return 0;
        if (SOLD.matcher(heading).find()) return 0;          // 寵物店的頁面
        if (isArticle(title, url)) return 1;                 // 文章最多 1 級

        boolean active = ACTIVE.matcher(text).find() || ACTIVE.matcher(heading).find();
        boolean directory = DIRECTORY.matcher(heading).find() || DIRECTORY.matcher(text).find();
        boolean profile = count(INDIVIDUAL, text) >= MIN_PROFILE_HITS;
        boolean contact = CONTACT.matcher(text).find();
        // 單一動物「已認養」的公告已經不能領養；列表裡有部分已認養不影響
        boolean closedDetail = EXPIRED.matcher(heading).find()
                || (EXPIRED.matcher(text).find() && !directory && profile);
        if (closedDetail) return 1;
        if (active && profile && contact) return 3;
        if (directory && (active || profile || contact)) return 2;
        return 1;
    }

    private static int count(Pattern p, String text) {
        int n = 0;
        Matcher m = p.matcher(text);
        while (m.find()) n++;
        return n;
    }
}
