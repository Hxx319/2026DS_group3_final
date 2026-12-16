package com.example.boogle.logic;

import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.example.boogle.bo.Animal;
import com.example.boogle.bo.AnimalRanker;
import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Node;
import com.example.boogle.bo.Tree;
import com.example.boogle.service.TavilySearchService;

/**
 * MockFacade：mock 模式用的假 Facade，回傳寫死的 Report，不連網、不需要 API key。
 *
 * 啟動方式：./mvnw spring-boot:run -Dspring-boot.run.profiles=mock
 *
 * 用途：D 在後端完成前就能先做畫面，也不必花 Tavily 額度。
 * 這裡的數字是手寫的，跟 A、B 的計分和爬蟲程式無關。
 *
 * 負責：C 維護；D 需要更多假資料時可以加，但改之前先跟 C 說一聲。
 */
@Service
@Primary
@Profile("mock")
public class MockFacade extends Facade {

    public MockFacade(TavilySearchService tavily) {
        super(tavily);
    }

    @Override
    public Report execute(String signal, Keyword... keywords) {
        List<Tree> ranking = new ArrayList<>();
        ranking.add(site("〔假資料〕全國動物收容系統（認養公告）",
                "https://www.pet.gov.tw/AnimalApp/AnnounceMent.aspx?PageType=Adopt",
                new int[]{12, 30, 8, 9, 15, 2},
                new String[]{"認養流程說明", "https://www.pet.gov.tw/Web/Adopt.aspx"},
                new int[]{3, 6, 2, 1, 4, 0}));
        ranking.add(site("〔假資料〕台灣善牧（認養專區）",
                "https://www.goodshepherd.org.tw/contents/project_ct?page=1&p_id=2",
                new int[]{9, 2, 6, 0, 3, 4},
                new String[]{"認養狗狗介紹", "https://www.goodshepherd.org.tw/contents/adopt"},
                new int[]{5, 1, 3, 0, 1, 1}));
        ranking.add(site("〔假資料〕高雄市動物收容",
                "https://livestock.kcg.gov.tw/Pets/DongwuShourong",
                new int[]{4, 10, 1, 3, 6, 1},
                null, null));
        List<Seed> original = new ArrayList<>();
        original.add(new Seed("〔假資料〕高雄市動物收容", "https://livestock.kcg.gov.tw/Pets/DongwuShourong"));
        original.add(new Seed("〔假資料〕台灣善牧（認養專區）", "https://www.goodshepherd.org.tw/contents/project_ct?page=1&p_id=2"));
        original.add(new Seed("〔假資料〕全國動物收容系統（認養公告）", "https://www.pet.gov.tw/AnimalApp/AnnounceMent.aspx?PageType=Adopt"));

        List<Keyword> kws = new ArrayList<>(AbstractCommand.withBreedKeywords(keywords));   // 品種詞（柴犬）跟真的搜尋一樣
        // 假的動物卡片（沒有照片，畫面上會顯示 Q 版小狗），一樣用關鍵字權重排名
        List<Animal> animals = new ArrayList<>();
        animals.add(new Animal("〔假資料〕小橘", "貓", "公", "幼年", "台北", null, "https://www.pet.gov.tw/", null, "領養 送養 貓 台北"));
        animals.add(new Animal("〔假資料〕黑糖", "狗", "母", "成年", "新北", null, "https://www.pet.gov.tw/", null, "領養 送養 狗 米克斯 新北"));
        animals.add(new Animal("〔假資料〕奶茶", "貓", "母", "成年", "桃園", null, "https://www.pet.gov.tw/", null, "送養 貓 桃園"));
        animals.add(new Animal("〔假資料〕柴柴", "狗", "公", "幼年", "台中", null, "https://www.pet.gov.tw/", null, "領養 狗 柴犬 台中"));
        for (int i = 1; i <= 10; i++) {   // 多放幾隻，畫面上才看得到「換一批」
            boolean dog = i % 2 == 0;
            animals.add(new Animal("〔假資料〕" + (dog ? "狗狗" : "貓咪") + i, dog ? "狗" : "貓", i % 3 == 0 ? "母" : "公", "成年", "台北",
                    null, "https://www.pet.gov.tw/?id=" + i, null, "領養 送養 " + (dog ? "狗" : "貓") + " 台北"));
        }
        return new Report(ranking, List.of("領養狗 台北", "動物之家 認養", "米克斯 認養"),
                "假資料（mock 模式）", kws, 1234, original, AnimalRanker.rank(animals, kws, AnimalRanker.TOP_K));
    }

    /**
     * 建一棵兩層的假網站樹：首頁＋最多一個子頁。counts 依序對應 狗、犬、送養、動物之家、收容、流浪動物。
     * 分數照計分公式算：總分 = 首頁分數 + 0.5 × 子頁分數。
     */
    private static Tree site(String name, String url, int[] counts, String[] child, int[] childCounts) {
        double childSum = child != null ? score(childCounts) : 0;
        Node root = Node.fixture(name, url, null, counted(counts), score(counts) + 0.5 * childSum);
        if (child != null) {
            Node.fixture(child[0], child[1], root, counted(childCounts), childSum);
        }
        return Tree.fixture(name, root);
    }

    private static double score(int[] c) {
        double s = 0;
        for (Keyword k : counted(c)) s += k.getScore();
        return s;
    }

    private static List<Keyword> counted(int[] c) {
        String[] names = {"狗", "犬", "送養", "動物之家", "收容", "流浪動物"};
        List<Keyword> list = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            list.add(Keyword.fixture(names[i], Keyword.DEFAULT_WEIGHTS.get(names[i]), c[i]));
        }
        return list;
    }
}
