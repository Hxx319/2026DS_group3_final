package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** AdoptionClassifier 的規則測試（改寫自組員提供的測試）。 */
class AdoptionClassifierTest {

    @Test
    void animalListingIsLevelThree() {
        assertEquals(3, AdoptionClassifier.classify("小黑待認養", "https://example.org/pets/123",
                "狗狗待認養，性別：公，年齡：2歲，毛色：黑，品種：米克斯，體型：中，可填寫認養申請表。"));
    }

    @Test
    void directoryIsLevelTwo() {
        assertEquals(2, AdoptionClassifier.classify("狗狗認養專區", "https://example.org/adopt",
                "待認養動物列表，查看動物資料。"));
    }

    @Test
    void newsAndClosedListingsAreLevelOne() {
        assertEquals(1, AdoptionClassifier.classify("認養政策", "https://example.org/policy",
                "狗狗認養政策說明"));
        assertEquals(1, AdoptionClassifier.classify("小黑已認養", "https://example.org/pet/5",
                "小黑已認養，狗狗，性別：公，年齡 2 歲，毛色黑，品種米克斯，體型中"));
    }

    @Test
    void articlesNeverCountAsListings() {
        // 指南裡也會寫年齡、品種、認養申請，但它是文章，最多 1 級
        String guide = "待認養的狗狗要注意年齡、性別、品種、體型、毛色，再填認養申請";
        assertEquals(1, AdoptionClassifier.classify("領養狗懶人包", "https://example.org/x", guide));
        assertEquals(1, AdoptionClassifier.classify("狗狗", "https://example.org/blog/dog-adoption", guide));
        assertTrue(AdoptionClassifier.isArticle("新手領養須知", "https://example.org/"));
        assertFalse(AdoptionClassifier.isArticle("臺北市動物保護處", "https://www.tcapo.gov.taipei/"));
        // 新聞標籤頁、新聞網站
        assertTrue(AdoptionClassifier.isArticle("動物之家 關鍵字 - 風傳媒", "https://www.storm.mg/keyword/x"));
        assertTrue(AdoptionClassifier.isArticle("動物之家｜搜尋標籤", "http://udn.com/search/tagging/2/x"));
        assertTrue(AdoptionClassifier.isArticle("毛孩出嫁", "https://pets.ettoday.net/news/2245469"));
        assertFalse(AdoptionClassifier.isArticle("PACK 台灣認養地圖", "https://packtw.org/find-a-dog"));
        assertFalse(AdoptionClassifier.isArticle("高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));
    }

    @Test
    void emptyPagesAndPetShopsAreLevelZero() {
        assertEquals(0, AdoptionClassifier.classify("狗狗認養", "https://example.org/adopt", ""));
        assertEquals(0, AdoptionClassifier.classify("幼犬買賣", "https://example.org/shop",
                "狗狗出售，也有文章介紹認養"));
        assertEquals(0, AdoptionClassifier.classify("狗狗用品", "https://example.org/", "飼料 玩具"));
    }

    @Test
    void topicWordsAreTheOnesUnrelatedToPetsAndAdoption() {
        java.util.List<Keyword> kws = java.util.List.of(new Keyword("咖啡", 1), new Keyword("領養", 1), new Keyword("柴犬", 1),
                new Keyword("台北", 1), new Keyword("指南", 1), new Keyword("狗", 1), new Keyword("iPhone", -1));
        assertEquals(java.util.List.of("咖啡"), AdoptionClassifier.topicWords(kws));
    }

    @Test
    void topicOnlyWhenThereIsNoAdoptionWord() {
        assertTrue(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("咖啡", 1))));
        assertTrue(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("疫苗", 1), new Keyword("貓", 1))));
        assertFalse(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("咖啡", 1), new Keyword("領養", 1))));
        assertFalse(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("狗", 1))));
        assertFalse(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("柴犬", 1))));
    }

    @Test
    void coatColoursAreNotTopicWords() {
        assertFalse(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("黑色", 1), new Keyword("貓", 1))));
        assertFalse(AdoptionClassifier.topicOnly(java.util.List.of(new Keyword("橘色", 1))));
    }
}
