package com.example.boogle.logic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Species;
import com.example.boogle.service.TavilySearchService;

/**
 * TavilySearchCommand：用 Tavily 搜尋，再對搜尋結果重新排名（signal = T）。
 * 報告裡原本叫 GoogleSearchCommand；改用 Tavily API，就不會遇到 Google 擋爬蟲的問題。
 *
 * 負責：C（搜尋流程）
 *
 * TODO(C)
 *  [x] 沒設定 TAVILY_API_KEY 或 Tavily 出錯時，回傳空清單並在 sourceName() 說明原因
 *  [x] 相關搜尋：relatedTerms() 改成呼叫 HTMLHandler.deriveRelativeKeywords(query)
 *  [ ] 跟 Tavily 原始排名比較：10 個查詢 × 前 5 筆，算 Precision@5，結果寫進報告（工具見 eval/README.md）
 */
public class TavilySearchCommand extends AbstractCommand {

    /** 取前幾筆搜尋結果來排名。 */
    public static final int MAX_RESULTS = 8;
    /** 搜尋失敗時，sourceName() 會包含這段文字，前端可以用來判斷要不要顯示錯誤提示。 */
    public static final String UNAVAILABLE = "搜尋服務暫時無法使用";

    private final TavilySearchService tavily;
    private String query = "";
    // Tavily 回傳的網站（對照頁的「原本的順序」只放這些）
    private List<Seed> tavilySeeds = new ArrayList<>();
    // 這次另外加進候選名單的常用領養網站數
    private int addedSites;
    // Tavily 失敗的原因；null 代表沒有出錯
    private String error;

    public TavilySearchCommand(TavilySearchService tavily) {
        this.tavily = tavily;
    }

    @Override
    protected List<Seed> collectSeeds(Keyword... keywords) {
        boolean adoption = wantsAdoption(keywords);
        // 想看教學文章（例如「領養 指南」）時，不補「待認養 送養」，讓 Tavily 照常找文章
        boolean guide = com.example.boogle.bo.AdoptionClassifier.wantsGuide(java.util.Arrays.asList(keywords));
        query = withListingIntent(withAnimalContext(buildQuery(keywords)), adoption && !guide);
        // 搜「iphone18」這類題目字：補「寵物」，讓 Tavily 多找跟寵物有關的頁面（不然只會找到手機新聞）
        if (com.example.boogle.bo.AdoptionClassifier.topicOnly(java.util.Arrays.asList(keywords)) && !query.contains("寵物")) {
            query = query + " 寵物";
        }
        error = null;
        tavilySeeds = new ArrayList<>();
        addedSites = 0;
        List<Seed> seeds = new ArrayList<>();
        if (query.isEmpty()) return seeds;

        Map<String, String> results;
        try {
            results = tavily.search(query);
        } catch (RuntimeException e) {
            // 金鑰沒設、金鑰錯、額度用完、連不上……都不讓整個網頁掛掉，改成回傳空結果並說明原因
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.err.println("[Tavily 失敗] " + error);
            return seeds;
        }

        for (Map.Entry<String, String> e : results.entrySet()) {
            if (seeds.size() >= MAX_RESULTS) break;
            seeds.add(new Seed(e.getValue(), e.getKey()));   // key 是網址，value 是標題
        }
        tavilySeeds = new ArrayList<>(seeds);

        // 搜尋領養時，把常用的領養網站也加進來一起排名：Tavily 常常只回傳指南文章，
        // 沒有真正能領養的網站，重新排序也排不出來。同一個網域已在結果裡就不重複加。
        if (adoption) {
            Set<String> hosts = new HashSet<>();
            for (Seed s : seeds) hosts.add(host(s.getUrl()));
            for (Seed site : trustedSites(keywords)) {
                if (hosts.add(host(site.getUrl()))) {
                    seeds.add(site);
                    addedSites++;
                }
            }
        }
        return seeds;
    }

    /** 要加進候選名單的常用領養網站：一律加 5 個領養網站；搜尋字提到貓（或狗貓都沒提）時，再加專門送養貓的網站。 */
    static List<Seed> trustedSites(Keyword... keywords) {
        List<Seed> sites = new ArrayList<>(SearchKeywordCommand.ADOPTION_SITES);
        if (Species.wantedBy(java.util.Arrays.asList(keywords)).contains(Species.CAT)) {
            sites.addAll(SearchKeywordCommand.CAT_ADOPTION_SITES);
        }
        return sites;
    }

    @Override
    protected List<Seed> originalOrder(List<Seed> seeds) {
        return tavilySeeds;
    }

    /** 網址的網域（去掉 www.），比對是否同一個網站用。 */
    static String host(String url) {
        try {
            String h = java.net.URI.create(url).getHost();
            if (h == null) return url;
            h = h.toLowerCase();
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    /** 相關搜尋由 B 的 HTMLHandler 提供；搜尋失敗或出錯時回傳空清單，不影響排名結果。 */
    @Override
    protected List<String> relatedTerms() {
        if (query.isEmpty() || error != null) return Collections.emptyList();
        try {
            List<String> terms = html.deriveRelativeKeywords(query);
            return terms == null ? Collections.emptyList() : terms;
        } catch (RuntimeException e) {
            System.err.println("[相關搜尋失敗] " + e.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    protected String sourceName() {
        if (error != null) {
            return "Tavily 搜尋「" + query + "」：" + UNAVAILABLE + "（" + error + "）";
        }
        String src = "Tavily 搜尋「" + query + "」";
        return addedSites > 0 ? src + "＋ " + addedSites + " 個常用領養網站" : src;
    }

    /** Tavily 是否出錯（給前端或評估程式判斷用）。 */
    public boolean hasError() {
        return error != null;
    }

    /**
     * 查詢沒提到狗或貓時，補上「狗 貓」再交給 Tavily。
     * 只搜「領養」的話，Tavily 會回傳收養小孩、字典解釋這類網頁，重新排序也救不回來。
     */
    static String withAnimalContext(String query) {
        if (query.isEmpty() || !Species.mentionedIn(query).isEmpty()) return query;
        return query + " 狗 貓";
    }

    /**
     * 搜尋領養時，補上待認養清單才會用的詞，讓 Tavily 多找回收容所和協會的頁面、少找指南文章。
     * 不是搜尋領養（例如只搜「狗 貓」）就不改。已經有的詞不重複加。
     */
    static String withListingIntent(String query, boolean adoption) {
        if (!adoption || query.isEmpty()) return query;
        String q = query;
        if (!q.contains("待認養") && !q.contains("待領養")) q += " 待認養";
        // 原本補「動物之家」，結果 Tavily 找回一堆「動物之家」的新聞標籤頁，改成「送養」
        if (!q.contains("送養")) q += " 送養";
        return q;
    }

    /** 只用正權重的詞組查詢；負權重的詞（例如 販售:-1）只用來扣分，不放進查詢。 */
    static String buildQuery(Keyword... keywords) {
        StringJoiner sj = new StringJoiner(" ");
        for (Keyword k : keywords) {
            if (k.getWeight() > 0) sj.add(k.getName());
        }
        return sj.toString();
    }
}
