package com.example.boogle.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Keyword;
import com.example.boogle.service.HTMLHandler;
import com.example.boogle.service.TavilySearchService;

/** C 的驗收測試：Facade 與 Command。用假的 Tavily 與假的 HTMLHandler，不需要 API key、不連網。 */
class CommandTest {

    /** 假的 Tavily：記下收到的查詢，回傳事先準備的結果。 */
    static class FakeTavily extends TavilySearchService {
        String lastQuery;
        RuntimeException failWith;

        @Override
        public Map<String, String> search(String query) {
            lastQuery = query;
            if (failWith != null) throw failWith;
            Map<String, String> results = new LinkedHashMap<>();   // 網址 → 標題，順序就是排名
            for (int i = 1; i <= 10; i++) results.put("http://localhost:1/" + i, "結果 " + i);
            return results;
        }
    }

    /** 假的 HTMLHandler：每頁停 delayMs 毫秒；網址含 "boom" 就丟例外。 */
    static class FakeHtml extends HTMLHandler {
        final long delayMs;
        List<String> related = List.of("相關 1", "相關 2");

        FakeHtml(long delayMs) { this.delayMs = delayMs; }

        @Override
        public String getHTML(String url) {
            if (url.contains("boom")) throw new IllegalStateException("模擬爬蟲出錯");
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "<html><head><title>" + url + "</title></head><body>狗 狗 送養</body></html>";
        }

        /** 開放資料：測試不連網，回傳空陣列。 */
        @Override public String getData(String url) { return "[]"; }
        @Override public String getBody(String html) { return "狗 狗 送養"; }
        @Override public String getPageName(String html, String url) { return url; }
        @Override public List<String> getSubLink(String html, String baseUrl) { return new ArrayList<>(); }
        @Override public List<String> deriveRelativeKeywords(String query) { return related; }
    }

    /**
     * 測試用 Command：排名指定的網址，爬蟲換成 FakeHtml。
     * createHtmlHandler() 在建構子執行前就會被呼叫，所以每頁的延遲用子類別寫死。
     */
    static class FixedCommand extends AbstractCommand {
        private final List<Seed> seeds = new ArrayList<>();

        FixedCommand(String... urls) {
            for (String u : urls) seeds.add(new Seed(u, u));
        }

        @Override protected HTMLHandler createHtmlHandler() { return new FakeHtml(0); }
        @Override protected List<Seed> collectSeeds(Keyword... keywords) { return seeds; }
    }

    /** 每頁要 1 秒的版本。 */
    static class SlowCommand extends FixedCommand {
        SlowCommand(String... urls) { super(urls); }
        @Override protected HTMLHandler createHtmlHandler() { return new FakeHtml(1000); }
    }

    /** 用 FakeHtml 的 TavilySearchCommand。 */
    static class TestTavilyCommand extends TavilySearchCommand {
        TestTavilyCommand(TavilySearchService t) { super(t); }
        @Override protected HTMLHandler createHtmlHandler() { return new FakeHtml(0); }
    }

    // ---------- 原本的 3 個驗收測試 ----------

    @Test
    void facadeRejectsUnknownSignal() {
        Facade f = new Facade(new FakeTavily());
        assertThrows(IllegalArgumentException.class, () -> f.execute("X", new Keyword("狗", 1)));
        assertThrows(IllegalArgumentException.class, () -> f.execute("S", new Keyword("狗", 1)));   // 「指定網站」模式已拿掉
        assertThrows(IllegalArgumentException.class, () -> f.execute("", new Keyword("狗", 1)));
        assertThrows(IllegalArgumentException.class, () -> f.execute(null, new Keyword("狗", 1)));
    }

    @Test
    void tavilyQueryUsesOnlyPositiveKeywordsAndKeepsOriginalOrder() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("狗", 1), new Keyword("販售", -1));
        assertEquals("狗 待認養 送養", tavily.lastQuery);              // 領養內建：沒打「領養」也會補；負權重的詞不放進查詢
        assertEquals(8, r.getOriginalOrder().size());                 // Tavily 只取前 8 筆
        assertEquals("http://localhost:1/1", r.getOriginalOrder().get(0).getUrl());
        assertEquals("結果 1", r.getOriginalOrder().get(0).getName());
    }

    @Test
    void tavilyFailureGivesEmptyReportInsteadOfCrashing() {
        FakeTavily tavily = new FakeTavily();
        tavily.failWith = new RuntimeException("401 Unauthorized");
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("狗", 1));
        assertEquals(0, r.getRanking().size());
        assertTrue(r.getSource().contains("無法使用"));
        assertTrue(r.getRelatedTerms().isEmpty());
    }

    // ---------- 執行緒池 ----------

    @Test
    void sitesAreBuiltInParallel() {
        // 5 個網站各要 1 秒；依序做要 5 秒，平行做應該 2 秒內完成
        SlowCommand cmd = new SlowCommand("http://a", "http://b", "http://c", "http://d", "http://e");
        Report r = cmd.execute(new Keyword("狗", 1));
        assertEquals(5, r.getRanking().size());
        assertTrue(r.getElapsedMs() < 2500, "花了 " + r.getElapsedMs() + " ms，看起來沒有平行處理");
    }

    @Test
    void oneFailingSiteDoesNotStopOthers() {
        FixedCommand cmd = new FixedCommand("http://a", "http://boom", "http://c");
        Report r = cmd.execute(new Keyword("狗", 1));
        assertEquals(2, r.getRanking().size());
        assertEquals(1, cmd.getFailures().size());
        assertTrue(cmd.getFailures().get(0).contains("http://boom"));
        assertEquals(3, r.getOriginalOrder().size());                 // 原本的順序仍保留全部網站
    }

    // ---------- 相關搜尋 ----------

    @Test
    void tavilyCommandAsksHtmlHandlerForRelatedTerms() {
        Report r = new TestTavilyCommand(new FakeTavily()).execute(new Keyword("狗", 1));
        assertEquals(List.of("相關 1", "相關 2"), r.getRelatedTerms());
    }

    // ---------- 計分補上領養關鍵字 ----------

    @Test
    void scoringAddsAdoptionKeywordsButQueryStaysAsTyped() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("台北領養狗", 1));
        assertEquals("台北領養狗 待認養 送養", tavily.lastQuery);   // 搜尋領養：補上清單頁才會用的詞
        List<String> names = new ArrayList<>();
        for (Keyword k : r.getKeywords()) names.add(k.getName());
        assertEquals(List.of("台北領養狗", "台北", "狗", "犬", "送養", "動物之家", "收容", "流浪動物",
                "購買", "買賣", "出售", "販售", "價格", "寵物店", "犬舍", "貓舍"), names);
        assertTrue(r.getRanking().get(0).getScore() > 0);              // FakeHtml 的「狗 狗 送養」有算到分
    }

    @Test
    void userWeightWinsOverDefaultWeight() {
        List<Keyword> kws = AbstractCommand.withAdoptionKeywords(new Keyword("送養", 3));
        assertEquals(15, kws.size());                                 // 沒提到狗或貓：狗、犬、貓都補，再加 8 個扣分詞
        assertEquals("送養", kws.get(0).getName());
        assertEquals(3.0, kws.get(0).getWeight());
    }

    @Test
    void catSearchAddsCatWordsInsteadOfDogWords() {
        List<String> names = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("領養貓", 1))) names.add(k.getName());
        assertEquals(List.of("領養貓", "貓", "送養", "動物之家", "收容", "流浪動物",
                "購買", "買賣", "出售", "販售", "價格", "寵物店", "犬舍", "貓舍"), names);
    }

    @Test
    void petShopWordsAreNegativeUnlessUserSaysOtherwise() {
        List<Keyword> kws = AbstractCommand.withAdoptionKeywords(
                new Keyword("狗", 1), new Keyword("送養", 2), new Keyword("價格", 0));
        List<String> names = new ArrayList<>();
        for (Keyword k : kws) {
            names.add(k.getName());
            if (k.getName().equals("價格")) assertEquals(0.0, k.getWeight());          // 使用者的權重為準
            if (k.getName().equals("寵物店")) assertEquals(-2.0, k.getWeight());
        }
        assertTrue(names.contains("寵物店"));
    }

    @Test
    void adoptionIsBuiltInWithoutTypingIt() {
        List<String> names = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("狗", 1), new Keyword("貓", 1))) {
            names.add(k.getName());
        }
        assertEquals(List.of("狗", "貓", "犬", "送養", "動物之家", "收容", "流浪動物",
                "購買", "買賣", "出售", "販售", "價格", "寵物店", "犬舍", "貓舍"), names);
        for (String word : List.of("狗", "柴犬", "台北", "板橋", "幼犬", "黑色", "流浪狗")) {
            assertTrue(AbstractCommand.wantsAdoption(new Keyword(word, 1)), word);
        }
        assertFalse(AbstractCommand.wantsAdoption(new Keyword("咖啡", 1)));          // 跟寵物無關的題目字不算
        assertTrue(AbstractCommand.wantsAdoption(new Keyword("咖啡", 1), new Keyword("領養", 1)));
        assertFalse(AbstractCommand.wantsAdoption());                                // 沒有關鍵字
        assertFalse(AbstractCommand.wantsAdoption(new Keyword("領養", -1)));         // 負權重不算
    }

    @Test
    void queryWithoutAnimalGetsDogAndCatAdded() {
        FakeTavily tavily = new FakeTavily();
        new TestTavilyCommand(tavily).execute(new Keyword("領養", 1));
        assertEquals("領養 狗 貓 待認養 送養", tavily.lastQuery);
        assertEquals("領養 貓", TavilySearchCommand.withAnimalContext("領養 貓"));   // 已經有物種就不加
    }

    // ---------- 搜尋領養：加入常用領養網站、改寫查詢 ----------

    @Test
    void adoptionSearchAlsoRanksTrustedAdoptionSites() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("領養", 1), new Keyword("狗", 1));
        int trusted = AdoptionSites.COMMON.size();
        assertEquals(TavilySearchCommand.MAX_RESULTS + trusted, r.getRanking().size());
        assertEquals(TavilySearchCommand.MAX_RESULTS, r.getOriginalOrder().size());   // 原本的順序只放 Tavily 的結果
        assertTrue(r.getSource().endsWith("＋ " + trusted + " 個常用領養網站"));
    }

    @Test
    void catAdoptionSearchAlsoAddsCatAdoptionSites() {
        int dogAndBoth = AdoptionSites.COMMON.size();
        int cat = AdoptionSites.CAT.size();
        assertEquals(dogAndBoth, TavilySearchCommand.trustedSites(new Keyword("領養狗", 1)).size());
        assertEquals(dogAndBoth + cat, TavilySearchCommand.trustedSites(new Keyword("領養貓", 1)).size());
        assertEquals(dogAndBoth + cat, TavilySearchCommand.trustedSites(new Keyword("領養", 1)).size()); // 狗貓都找

        Report r = new TestTavilyCommand(new FakeTavily()).execute(new Keyword("領養", 1), new Keyword("貓", 1));
        assertEquals(TavilySearchCommand.MAX_RESULTS + dogAndBoth + cat, r.getRanking().size());
    }

    @Test
    void searchWithoutAdoptionWordGivesTheSameSitesAsWithIt() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("狗", 1), new Keyword("貓", 1));
        assertEquals("狗 貓 待認養 送養", tavily.lastQuery);
        assertEquals(TavilySearchCommand.MAX_RESULTS + AdoptionSites.COMMON.size()
                + AdoptionSites.CAT.size(), r.getRanking().size());
    }

    @Test
    void topicSearchDoesNotAddAdoptionSites() {
        FakeTavily tavily = new FakeTavily();
        Report r = new TestTavilyCommand(tavily).execute(new Keyword("咖啡", 1), new Keyword("狗", 1));
        assertEquals("咖啡 狗 寵物", tavily.lastQuery);
        assertEquals(TavilySearchCommand.MAX_RESULTS, r.getRanking().size());
    }

    @Test
    void listingIntentAndHostHelpers() {
        assertEquals("領養 狗 待認養 送養", TavilySearchCommand.withListingIntent("領養 狗", true));
        assertEquals("狗 送養 待認養", TavilySearchCommand.withListingIntent("狗 送養", true));  // 已有的不重複
        assertEquals("狗 貓", TavilySearchCommand.withListingIntent("狗 貓", false));
        assertEquals("apatw.org", TavilySearchCommand.host("https://www.APATW.org/adopt?id=1"));
    }

    // ---------- 品種 ----------

    private static String describe(List<Keyword> kws) {
        List<String> out = new ArrayList<>();
        for (Keyword k : kws) out.add(k.getName() + "×" + k.getWeight() + (k.isBreed() ? "(品種)" : ""));
        return String.join(" ", out);
    }

    @Test
    void breedWordsBecomeBreedKeywords() {
        assertEquals("柴犬×4.0(品種)", describe(AbstractCommand.withBreedKeywords(new Keyword("柴柴", 1))));
        assertEquals("柴犬×2.0(品種)", describe(AbstractCommand.withBreedKeywords(new Keyword("柴犬", 2))));
        assertEquals("柴犬領養×1.0 柴犬×4.0(品種)",
                describe(AbstractCommand.withBreedKeywords(new Keyword("柴犬領養", 1))));
        assertEquals("柴犬×-1.0", describe(AbstractCommand.withBreedKeywords(new Keyword("柴犬", -1))));
        // 柯基沒有「狗」字，但會補上狗的詞
        List<String> names = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("柯基", 1))) names.add(k.getName());
        assertTrue(names.contains("狗") && names.contains("犬") && !names.contains("貓"));
    }

    // ---------- 縣市 ----------

    @Test
    void cityWordsBecomeCityKeywords() {
        assertEquals("台中×4.0", describeCity(List.of(new Keyword("臺中市", 1))));
        assertEquals("台中×2.0", describeCity(List.of(new Keyword("台中", 2))));
        assertEquals("台中領養狗×1.0 台中×4.0", describeCity(List.of(new Keyword("台中領養狗", 1))));
        assertEquals("送養×2.0", describeCity(List.of(new Keyword("送養", 2))));
    }

    private static String describeCity(List<Keyword> in) {
        List<String> out = new ArrayList<>();
        for (Keyword k : AbstractCommand.withCityKeywords(in)) out.add(k.getName() + "×" + k.getWeight());
        return String.join(" ", out);
    }

    @Test
    void guideSearchKeepsTheQueryForArticles() {
        FakeTavily tavily = new FakeTavily();
        new TestTavilyCommand(tavily).execute(new Keyword("領養狗", 1), new Keyword("指南", 1));
        assertEquals("領養狗 指南", tavily.lastQuery);                 // 不補「待認養 送養」
    }

    @Test
    void phraseAndNegativeKeywordsInQuery() {
        assertEquals("流浪 動物 送養",
                TavilySearchCommand.buildQuery(new Keyword("流浪 動物", 1.5), new Keyword("販售", -1), new Keyword("送養", 2)));
    }

    @Test
    void topicWordsFindTheWordWithCatsAndDogsInsteadOfAdoption() {
        List<String> got = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("咖啡", 1))) got.add(k.getName() + "×" + k.getWeight());
        assertEquals(List.of("咖啡×3.0", "狗×" + Keyword.DEFAULT_WEIGHTS.getOrDefault("狗", 1.0),
                "犬×" + Keyword.DEFAULT_WEIGHTS.getOrDefault("犬", 1.0), "貓×" + Keyword.DEFAULT_WEIGHTS.getOrDefault("貓", 1.0)), got);
    }

    @Test
    void topicWordWithAnAdoptionWordIsAnAdoptionSearch() {
        List<String> names = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("咖啡", 1), new Keyword("領養", 1))) names.add(k.getName());
        assertTrue(names.contains("送養"));
        assertEquals(1.0, AbstractCommand.withAdoptionKeywords(new Keyword("咖啡", 1), new Keyword("領養", 1)).get(0).getWeight());
    }

    @Test
    void poodleEmojiBecomesThePoodleBreed() {
        boolean breed = false;
        for (String token : com.example.boogle.bo.Lang.toChinese("🐩").split(" ")) {
            for (Keyword k : AbstractCommand.withBreedKeywords(new Keyword(token, 1))) breed |= k.isBreed() && k.getName().equals("貴賓");
        }
        assertTrue(breed, "🐩 要變成「貴賓」品種關鍵字");
    }

    @Test
    void regionsAndDistrictsBecomeCityKeywords() {
        assertEquals("北部×1.0 台北×4.0 新北×4.0 基隆×4.0 桃園×4.0 新竹×4.0 宜蘭×4.0", describeCity(List.of(new Keyword("北部", 1))));
        assertEquals("板橋領養狗×1.0 新北×4.0", describeCity(List.of(new Keyword("板橋領養狗", 1))));
        assertEquals("台北×4.0 信義區×1.0", describeCity(List.of(new Keyword("台北", 1), new Keyword("信義區", 1))));
        assertEquals(List.of("台北", "新北"), AbstractCommand.wantedCities(AbstractCommand.withCityKeywords(List.of(new Keyword("雙北", 1)))));
    }

    @Test
    void breedSearchAlsoLooksForAdoptableAnimals() {
        assertTrue(new TestTavilyCommand(new FakeTavily()).includeOpenData(new Keyword("柴犬", 1)), "搜品種也要查開放資料");
        List<String> names = new ArrayList<>();
        for (Keyword k : AbstractCommand.withAdoptionKeywords(new Keyword("柴犬", 1))) names.add(k.getName());
        assertTrue(names.contains("犬舍"), "領養內建：只打品種也會對買賣的詞扣分");
    }
}
