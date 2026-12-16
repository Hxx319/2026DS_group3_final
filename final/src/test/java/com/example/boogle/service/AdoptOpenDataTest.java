package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Animal;

class AdoptOpenDataTest {

    private static Map<String, String> record(String status) {
        Map<String, String> r = new HashMap<>();
        r.put("animal_status", status);
        r.put("animal_kind", "狗");
        r.put("animal_Variety", "混種狗");
        r.put("animal_colour", "黑色");
        r.put("animal_sex", "F");
        r.put("animal_age", "ADULT");
        r.put("animal_bodytype", "MEDIUM");
        r.put("animal_subid", "1152128");
        r.put("shelter_name", "臺中市動物之家南屯園區");
        r.put("shelter_address", "臺中市南屯區中台路601號");
        r.put("album_file", "https://www.pet.gov.tw/upload/pic/1.png");
        return r;
    }

    @Test
    void mapsAnOpenRecordToAnAnimal() {
        Animal a = AdoptOpenData.fromRecord(record("OPEN"));
        assertEquals("黑色混種狗（1152128）", a.getName());
        assertEquals("狗・母・成年・台中", a.getSummary());
        assertEquals(AdoptOpenData.SEARCH_PAGE, a.getLink());
        assertEquals("臺中市動物之家南屯園區", a.getSource());
        assertTrue(a.getText().contains("動物之家"));
    }

    @Test
    void skipsAnimalsThatAreNotOpenForAdoption() {
        assertNull(AdoptOpenData.fromRecord(record("ADOPTED")));
    }

    @Test
    void parsesTheApiJson() {
        String json = "[{\"animal_id\":1,\"animal_subid\":\"X1\",\"animal_kind\":\"貓\",\"animal_Variety\":\"混種貓   \","
                + "\"animal_sex\":\"M\",\"animal_age\":\"CHILD\",\"animal_status\":\"OPEN\",\"shelter_name\":\"金門縣動物收容中心\","
                + "\"shelter_address\":\"金門縣金湖鎮\",\"album_file\":\"\"},{\"animal_status\":\"NONE\"}]";
        List<Animal> animals = AdoptOpenData.parse(json);
        assertEquals(1, animals.size());
        assertEquals("混種貓（X1）", animals.get(0).getName());
        assertEquals("金門", animals.get(0).getCity());
        assertNull(animals.get(0).getPhoto());
    }

    /** 假的下載器：記下要了哪些網址，依網址回傳寫好的 JSON。 */
    static class RecordingHtml extends HTMLHandler {
        final List<String> urls = new java.util.ArrayList<>();
        final Map<String, String> replies = new HashMap<>();
        @Override
        public String getData(String url) {
            urls.add(url);
            for (Map.Entry<String, String> e : replies.entrySet()) {
                if (url.contains(e.getKey())) return e.getValue();
            }
            return "[]";
        }
    }

    private static final String TAOYUAN_DOG = "[{\"animal_status\":\"OPEN\",\"animal_kind\":\"狗\","
            + "\"shelter_name\":\"桃園市動物保護教育園區\",\"shelter_address\":\"桃園市新屋區永興里3鄰藻律26號\"}]";

    @Test
    void cityIsAskedForByItsAreaCode() {
        RecordingHtml h = new RecordingHtml();
        h.replies.put("animal_area_pkid=6", TAOYUAN_DOG);
        List<Animal> found = AdoptOpenData.fetch(h, java.util.EnumSet.of(com.example.boogle.bo.Species.DOG), "桃園");
        assertEquals(1, found.size());
        assertEquals("桃園", found.get(0).getCity());
        assertEquals(1, h.urls.size());                              // 代碼查得到就不用翻頁
        assertTrue(h.urls.get(0).contains("animal_area_pkid=6"));
    }

    @Test
    void whenTheApiDoesNotAnswerItStopsPaging() {
        RecordingHtml h = new RecordingHtml();
        h.replies.put("animal_area_pkid", "");                       // 縣市代碼那次沒回應
        h.replies.put("$skip=0", "");                                // 全國第一頁也沒回應 → 不再翻頁
        AdoptOpenData.snapshotsEnabled = false;                      // 不用備份，測真的連不上
        try {
            AdoptOpenData.fetch(h, null, "桃園");
        } finally {
            AdoptOpenData.snapshotsEnabled = true;
            AdoptOpenData.liveDownUntil = 0;
        }
        assertEquals(2, h.urls.size());
    }

    @Test
    void whenTheAreaCodeFindsNothingItPagesThroughAllData() {
        RecordingHtml h = new RecordingHtml();                     // 代碼查回空的
        AdoptOpenData.fetch(h, java.util.EnumSet.of(com.example.boogle.bo.Species.DOG), "桃園");
        assertEquals(1 + AdoptOpenData.MAX_PAGES, h.urls.size());
        assertTrue(h.urls.get(1).contains("$skip=0"));
        assertTrue(h.urls.get(AdoptOpenData.MAX_PAGES).contains("$skip=" + (AdoptOpenData.MAX_PAGES - 1) * AdoptOpenData.TOP));
    }

    @Test
    void hsinchuAndChiayiAskForCountyAndCity() {
        RecordingHtml h = new RecordingHtml();
        AdoptOpenData.fetch(h, null, "新竹");
        assertTrue(h.urls.get(0).contains("animal_area_pkid=7"));
        assertTrue(h.urls.get(1).contains("animal_area_pkid=8"));
    }

    @Test
    void onlyAnimalsInTheCityAreKept() {
        Animal taichung = AdoptOpenData.fromRecord(record("OPEN"));
        assertEquals(List.of(taichung), AdoptOpenData.inCity(List.of(taichung), "台中"));
        assertTrue(AdoptOpenData.inCity(List.of(taichung), "桃園").isEmpty());
    }

    @Test
    void noCityMeansOneRequest() {
        RecordingHtml h = new RecordingHtml();
        AdoptOpenData.fetch(h, null);
        assertEquals(1, h.urls.size());
        assertTrue(!h.urls.get(0).contains("animal_area_pkid"));
    }

    @Test
    void warmUrlsAreExactlyTheUrlsSearchesUse() {
        List<String> warm = AdoptOpenData.warmUrls();
        assertEquals(1 + 22, warm.size());                          // 全國＋22 個縣市代碼（新竹、嘉義各兩個）
        assertEquals(warm.size(), new java.util.HashSet<>(warm).size());
        RecordingHtml h = new RecordingHtml();
        AdoptOpenData.fetch(h, java.util.EnumSet.of(com.example.boogle.bo.Species.CAT), "台北");
        assertTrue(warm.contains(h.urls.get(0)), "搜尋用的網址要在預先抓取的清單裡，才會從快取拿");
        h.urls.clear();
        AdoptOpenData.fetch(h, java.util.EnumSet.of(com.example.boogle.bo.Species.DOG));
        assertTrue(warm.contains(h.urls.get(0)));
    }

    @Test
    void severalCitiesAskEachCountyCode() {
        RecordingHtml h = new RecordingHtml();
        AdoptOpenData.fetch(h, null, List.of("台北", "新北"));
        assertTrue(h.urls.get(0).contains("animal_area_pkid=2"));
        assertTrue(h.urls.get(1).contains("animal_area_pkid=3"));
    }

    @Test
    void snapshotFilesMatchTheUrlsSearchesUse() {
        for (String url : AdoptOpenData.warmUrls()) {
            assertTrue(AdoptOpenData.snapshotFile(url) != null, "每個預先抓取的網址都要有備份檔名：" + url);
        }
        assertEquals("all.json", AdoptOpenData.snapshotFile(AdoptOpenData.BASE));
        assertEquals("area-6.json", AdoptOpenData.snapshotFile(AdoptOpenData.BASE + "&animal_area_pkid=6"));
        assertEquals(null, AdoptOpenData.snapshotFile(AdoptOpenData.BASE + "&$skip=100"));
    }

    @Test
    void noSnapshotMeansEmpty() {
        assertEquals("", AdoptOpenData.snapshot("https://example.com/"));
    }

    @Test
    void backupIsUsedWhenTheApiDoesNotAnswer() {
        RecordingHtml h = new RecordingHtml();
        h.replies.put("animal_area_pkid", "");                       // 即時查詢沒回應
        List<Animal> got;
        try {
            got = AdoptOpenData.fetch(h, null, "桃園");
        } finally {
            AdoptOpenData.liveDownUntil = 0;
        }
        // 有備份檔（tools/opendata-snapshot.sh 下載過）時，卡片來源標「（備份）」；沒有備份檔時就是空的
        for (Animal a : got) assertTrue(a.getSource().endsWith("（備份）"));
    }

    @Test
    void afterAFailureTheBackupIsUsedWithoutWaiting() {
        AdoptOpenData.liveDownUntil = System.currentTimeMillis() + 60_000;   // 剛剛才連不上
        try {
            RecordingHtml h = new RecordingHtml();
            AdoptOpenData.fetch(h, null, "桃園");
            // 有備份檔時完全不連線；沒有備份檔時照常連
            assertTrue(h.urls.isEmpty() || AdoptOpenData.snapshot(AdoptOpenData.BASE + "&animal_area_pkid=6").isEmpty());
        } finally {
            AdoptOpenData.liveDownUntil = 0;
        }
    }
}
