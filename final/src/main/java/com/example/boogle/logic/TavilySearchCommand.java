package com.example.boogle.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import com.example.boogle.bo.Keyword;
import com.example.boogle.service.TavilySearchService;

/**
 * TavilySearchCommand：用 Tavily 搜尋，再對搜尋結果重新排名（signal = T）。
 * 報告裡原本叫 GoogleSearchCommand；改用 Tavily API，就不會遇到 Google 擋爬蟲的問題。
 *
 * 負責：C（搜尋流程）
 *
 * TODO(C)
 *  [ ] 沒設定 TAVILY_API_KEY 或 Tavily 出錯時，回傳空清單並在 sourceName() 說明原因
 *  [ ] 相關搜尋：relatedTerms() 改成呼叫 HTMLHandler.deriveRelativeKeywords(query)（等 B 完成）
 *  [ ] 跟 Google 比較：10 個查詢 × 前 5 筆，算 Precision@5，結果寫進報告
 */
public class TavilySearchCommand extends AbstractCommand {

    /** 取前幾筆搜尋結果來排名。 */
    private static final int MAX_RESULTS = 8;

    private final TavilySearchService tavily;
    private String query = "";

    public TavilySearchCommand(TavilySearchService tavily) {
        this.tavily = tavily;
    }

    @Override
    protected List<Seed> collectSeeds(Keyword... keywords) {
        query = buildQuery(keywords);
        List<Seed> seeds = new ArrayList<>();
        if (query.isEmpty()) return seeds;
        for (Map.Entry<String, String> e : tavily.search(query).entrySet()) {
            if (seeds.size() >= MAX_RESULTS) break;
            seeds.add(new Seed(e.getValue(), e.getKey()));   // key 是網址，value 是標題
        }
        return seeds;
    }

    @Override
    protected List<String> relatedTerms() {
        // TODO(C)：return html.deriveRelativeKeywords(query);
        return super.relatedTerms();
    }

    @Override
    protected String sourceName() {
        return "Tavily 搜尋「" + query + "」";
    }

    /** 只用正權重的詞組查詢；負權重的詞（例如 販售:-1）只用來扣分，不放進查詢。 */
    private static String buildQuery(Keyword... keywords) {
        StringJoiner sj = new StringJoiner(" ");
        for (Keyword k : keywords) {
            if (k.getWeight() > 0) sj.add(k.getName());
        }
        return sj.toString();
    }
}
