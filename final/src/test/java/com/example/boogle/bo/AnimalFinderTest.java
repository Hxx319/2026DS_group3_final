package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 用幾種真實網站的排版（簡化過）測試動物卡片辨識。 */
class AnimalFinderTest {

    /** PACK 的排版：<a> 包住整張卡片，名字在 title、性別年紀在 <p>。 */
    private static String packCard(String slug, String name, String sexAge) {
        return "<div class=\"col-6\"><a href=\"/dogs/" + slug + "\" title=\"" + name + "\" class=\"no-link\">"
                + "<div class=\"gbox\"><picture><img src=\"/images/dogs/m_" + slug + ".jpg\" alt=\"" + name + "\" width=\"80\"></picture>"
                + "<h5 class=\"item-nickname\">反差萌暖男</h5><h3 class=\"item-title\">" + name + "</h3>"
                + "<p>" + sexAge + " &#8226; 白底紅棕虎斑 &#8226; 22kg</p></div></a></div>";
    }

    @Test
    void findsPackStyleCards() {
        String html = "<html><body><header><img src=/logo.png><a href=/>首頁</a></header><div class=\"grid\">"
                + packCard("Jinbao", "金寶", "弟弟 &#8226; 6歲") + packCard("xiaogou", "小狗", "妹妹 &#8226; 1歲")
                + packCard("ludou", "綠豆", "弟弟 &#8226; 1歲") + "</div></body></html>";
        List<Animal> animals = AnimalFinder.fromPage(html, "https://packtw.org/find-a-dog", "領養狗狗 - 巴克幫", "PACK");
        assertEquals(3, animals.size());
        Animal a = animals.get(0);
        assertEquals("金寶", a.getName());
        assertEquals("狗", a.getSpecies());                     // 從網頁標題看出是狗
        assertEquals("公", a.getSex());
        assertEquals("6歲", a.getAge());
        assertEquals("https://packtw.org/dogs/Jinbao", a.getLink());
        assertEquals("https://packtw.org/images/dogs/m_Jinbao.jpg", a.getPhoto());
    }

    /** 台灣認養地圖的排版：<li> 一筆，欄位用 class 標示。 */
    private static String meetpetsItem(int id, String title, String city, String name, String age, String look) {
        return "<li><div class='view-item'><div class='view-data-node-title'><a href=\"/content/" + id + "\">" + title + "</a></div>"
                + "<div><a href=\"/content/" + id + "\"><img src=\"https://www.meetpets.org.tw/files/" + id + ".jpg\" alt=\"" + id + ".jpg\"></a></div>"
                + "<div class='view-data-node-data-field-county-field-county-value'>" + city + "</div>"
                + "<div class='view-data-node-data-field-pet-name-field-pet-name-value'>" + name + "</div>"
                + "<div class='view-data-node-data-field-pet-age-field-pet-age-value'>" + age + "</div>"
                + "<div class='look'>" + look + "</div></div></li>";
    }

    @Test
    void findsMeetpetsStyleItems() {
        String html = "<ul>" + meetpetsItem(82413, "（已送出）台灣大型高山犬", "新北市", "小高", "4 年 35 週 了", "溫馴")
                + meetpetsItem(82568, "超黏人撒嬌的阿橘弟弟~找一個家", "台中市", "阿橘", "1 年 2 週 了", "黏人、撒嬌")
                + meetpetsItem(82567, "大眼睛黑貓~找家", "台中市", "歐密碼", "15 週 9 小時 了", "愛吃、親人")   // 只有「15 週」也算年紀
                + meetpetsItem(82566, "海豚灣小七-灣灣等待一個家", "高雄市", "灣灣", "1 年 1 週 了", "親人的貓咪") + "</ul>";
        List<Animal> animals = AnimalFinder.fromPage(html, "https://www.meetpets.org.tw/pets/cat", "遇見百分百的喵", "台灣認養地圖");
        assertEquals(3, animals.size());                        // 「（已送出）」那隻不算
        Animal a = animals.get(0);
        assertEquals("阿橘", a.getName());                      // 檔名 alt 不當名字，改用 class 有 name 的欄位
        assertEquals("貓", a.getSpecies());
        assertEquals("台中", a.getCity());
        assertEquals("https://www.meetpets.org.tw/content/82568", a.getLink());
        assertEquals("高雄", animals.get(2).getCity());
    }

    @Test
    void ignoresMenusSponsorshipAndShops() {
        String menu = "<nav>" + "<a href=/a><img src=a.png>關於我們</a>".repeat(4) + "</nav>";
        String sponsor = "<div class=g>" + "<div class=c><img src=d.jpg><p>恩典 母、2026年出生 3人已認養 我要認養</p></div>".repeat(3) + "</div>";
        String shop = "<div class=g>" + "<div class=c><img src=d.jpg><p>柯基 弟弟 2個月 售價 23000 元</p></div>".repeat(3) + "</div>";
        String few = "<div class=g>" + "<div class=c><img src=d.jpg><p>小黑 弟弟 2歲</p></div>".repeat(2) + "<img src=x.jpg></div>";
        for (String html : List.of(menu, sponsor, shop, few)) {
            assertTrue(AnimalFinder.fromPage(html, "https://x.org/", "領養", "x").isEmpty(), html);
        }
    }

    @Test
    void speciesComesFromThePageAddressWhenTheCardDoesNotSay() {
        assertEquals(" 狗", AnimalFinder.speciesWordsInUrl("https://www.pack.org.tw/dogs/brook"));
        assertEquals(" 貓", AnimalFinder.speciesWordsInUrl("https://www.meetpets.org.tw/pets/cat"));
        assertEquals("", AnimalFinder.speciesWordsInUrl("https://example.com/category/catalog"));
    }
}
