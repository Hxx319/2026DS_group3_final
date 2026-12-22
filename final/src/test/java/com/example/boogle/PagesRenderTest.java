package com.example.boogle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 真的啟動網站（mock 模式，不連網），打開每一頁，確認畫面（Thymeleaf 範本）沒有寫錯。
 * 範本寫錯時網頁會回 500，這個測試就會失敗。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("mock")
class PagesRenderTest {

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private String get(String path) throws Exception {
        HttpResponse<String> r = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, r.statusCode(), path + " 回應 " + r.statusCode() + "：" + r.body());
        return r.body();
    }

    private static String q(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    @Test
    void homePage() throws Exception {
        String html = get("/");
        assertTrue(html.contains("Boogle"));
        assertTrue(html.contains("class=\"puppy"), "首頁要有 Q 版小狗");
        assertTrue(html.contains("搜尋小技巧"));
        assertTrue(!html.contains("指定網站") && !html.contains("name=\"mode\""), "只剩一種搜尋，不需要選模式");
    }

    @Test
    void resultPageWithAnimalCards() throws Exception {
        String html = get("/search?q=" + q("領養 狗"));
        assertTrue(html.contains("可以領養的毛孩"));
        assertTrue(html.contains("〔假資料〕黑糖"));
        assertTrue(html.contains("網站排名"));
    }

    @Test
    void moreThanTenAnimalsComeInBatches() throws Exception {
        String html = get("/search?q=" + q("領養"));               // 狗貓都找：假資料共 14 隻
        assertTrue(html.contains("id=\"nextBatch\""), "超過 10 隻要有「換一批」按鈕");
        assertTrue(html.contains("class=\"animal later\""), "第 11 隻以後先藏起來");
    }

    @Test
    void tenOrFewerAnimalsHaveNoBatchButton() throws Exception {
        String html = get("/search?q=" + q("領養 狗"));            // 只找狗：假資料 7 隻
        assertTrue(!html.contains("id=\"nextBatch\""), "10 隻以內不需要「換一批」");
    }

    @Test
    void foreignSearchShowsWhatWasSearched() throws Exception {
        String html = get("/search?q=" + q("adopt cat"));
        assertTrue(html.contains("領養 貓"), "要提示 adopt cat 被當成 領養 貓 搜尋");
    }

    @Test
    void emptySearchGoesBackHome() throws Exception {
        String html = get("/search?q=");
        assertTrue(html.contains("請先輸入關鍵字"));
    }

    @Test
    void comparePage() throws Exception {
        String html = get("/compare?q=" + q("領養 狗"));
        assertTrue(html.contains("Boogle 的排名"));
    }

    @Test
    void unrelatedWordSearchesForItWithCatsAndDogs() throws Exception {
        String html = get("/search?q=" + q("咖啡"));
        assertTrue(html.contains("這些網站都沒有提到") || html.contains("跟領養沒有直接關係"), "要說明有沒有找到咖啡＋貓狗");
    }

    @Test
    void emojiSearches() throws Exception {
        assertTrue(get("/search?q=" + q("🐶 領養")).contains("〔假資料〕黑糖"), "🐶 要當成狗");
        assertTrue(get("/search?q=" + q("❤️")).contains("看不懂這些符號"));
    }

    @Test
    void ageMenuFiltersAnimalCards() throws Exception {
        String html = get("/search?q=" + q("領養") + "&age=young");        // 假資料裡幼年的只有小橘、柴柴
        assertTrue(html.contains("〔假資料〕柴柴"));
        assertTrue(!html.contains("〔假資料〕黑糖"), "成年的黑糖不該出現");
        assertTrue(html.contains("value=\"young\" selected=\"selected\""), "選單要記住選了幼年");
    }

    @Test
    void nearMeButtonIsOnBothForms() throws Exception {
        assertTrue(get("/").contains("boogleNearMe(this)"));
        assertTrue(get("/search?q=" + q("領養")).contains("boogleNearMe(this)"));
    }

    @Test
    void breedWithAdoptableAnimalsShowsCards() throws Exception {
        String html = get("/search?q=" + q("柴犬"));               // 假資料有一隻柴柴
        assertTrue(html.contains("〔假資料〕柴柴"));
        assertTrue(!html.contains("目前沒有找到可以領養的"));
    }

    @Test
    void breedWithoutAdoptableAnimalsSuggestsMixedBreeds() throws Exception {
        String html = get("/search?q=" + q("英短"));               // 假資料沒有英短
        assertTrue(html.contains("目前沒有找到可以領養的"));
        assertTrue(html.contains("米克斯"));
        assertTrue(!html.contains("可以購買的網站"));
    }
}
