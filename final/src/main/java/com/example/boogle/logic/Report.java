package com.example.boogle.logic;

import java.util.List;

import com.example.boogle.bo.Animal;
import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Tree;

/**
 * Report：一次搜尋的結果，由 Facade 回傳給 Controller（前後端之間約定好的格式）。
 * 要改欄位前，先在群組跟 C、D 講。
 *
 * 負責：C（搜尋流程）
 */
public class Report {
    // 排名後的網站
    private final List<Tree> ranking;
    // 相關搜尋
    private final List<String> relatedTerms;
    // 資料來源，例如「指定網站」或「Tavily 搜尋「領養狗」」
    private final String source;
    // 這次用到的關鍵字與權重
    private final List<Keyword> keywords;
    // 耗時（毫秒）
    private final long elapsedMs;
    // 搜尋引擎（或指定網站）原本的順序，給對照頁和 Precision@5 用
    private final List<Seed> originalOrder;
    // 可以領養的動物（依權重排好的前幾名），結果頁最上方的卡片
    private final List<Animal> animals;

    public Report(List<Tree> ranking, List<String> relatedTerms, String source,
                  List<Keyword> keywords, long elapsedMs, List<Seed> originalOrder) {
        this(ranking, relatedTerms, source, keywords, elapsedMs, originalOrder, List.of());
    }

    public Report(List<Tree> ranking, List<String> relatedTerms, String source,
                  List<Keyword> keywords, long elapsedMs, List<Seed> originalOrder, List<Animal> animals) {
        this.animals = animals == null ? List.of() : animals;
        this.ranking = ranking;
        this.relatedTerms = relatedTerms;
        this.source = source;
        this.keywords = keywords;
        this.elapsedMs = elapsedMs;
        this.originalOrder = originalOrder;
    }

    public List<Tree> getRanking()        { return ranking; }
    public List<Animal> getAnimals()      { return animals; }
    public List<String> getRelatedTerms() { return relatedTerms; }
    public String getSource()             { return source; }
    public List<Keyword> getKeywords()    { return keywords; }
    public long getElapsedMs()            { return elapsedMs; }
    public List<Seed> getOriginalOrder()  { return originalOrder; }
}
