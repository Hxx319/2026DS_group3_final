package com.example.boogle.logic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.boogle.bo.BoManager;
import com.example.boogle.bo.AdoptionClassifier;
import com.example.boogle.bo.Animal;
import com.example.boogle.bo.AnimalRanker;
import com.example.boogle.bo.Breed;
import com.example.boogle.bo.City;
import com.example.boogle.service.AdoptOpenData;
import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Species;
import com.example.boogle.bo.Tree;
import com.example.boogle.service.HTMLHandler;

/**
 * AbstractCommand：Command Pattern 的抽象命令。
 * execute() 採用 Template Method，把一次搜尋固定為五個步驟，子類別只決定「要排名哪些網站」。
 *
 * 步驟 2 用執行緒池（ExecutorService）讓多個網站同時建樹：
 *  - 每個網站是一個 Callable，交給共用的 POOL 執行；
 *  - invokeAll() 設總時限 BUILD_TIMEOUT_SEC，時間到還沒建完的網站會被取消；
 *  - 某個網站丟出例外或逾時，只印出錯誤、不放進排名，其他網站照常處理。
 *
 * 負責：C（搜尋流程）    對應報告：3.4 Task › AbstractCommand & SearchKeywordCommand
 *
 * TODO(C)
 *  [x] 步驟 2 改成多個網站平行建樹（ExecutorService），一個網站慢或失敗不拖住其他網站
 *  [x] 單一網站建樹出錯時，印出錯誤但繼續處理其他網站
 */
public abstract class AbstractCommand {

    /** 同時建樹的網站數上限（執行緒池大小）。 */
    public static final int POOL_SIZE = 16;
    /**
     * 一次搜尋建樹的總時限（秒）。原本 45 秒，12/15 改成 25 秒：
     * HTMLHandler 每頁 5 秒逾時，子頁同時下載，一個網站正常情況下 10 秒內就能建完。
     */
    public static final int BUILD_TIMEOUT_SEC = 25;
    /** 網站都建完之後，最多再等開放資料幾秒。 */
    static final int OPEN_DATA_WAIT_SEC = 15;

    /**
     * 全程式共用一個執行緒池，不必每次搜尋都重新建立執行緒。
     * 執行緒設成 daemon，關閉程式時不會被卡住。
     */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(POOL_SIZE, new java.util.concurrent.ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "tree-builder-" + n.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    });

    // 存放本次搜尋建好的 Tree
    protected final BoManager boManager = new BoManager();
    // 下載與解析網頁（多個執行緒共用，B 的快取要能多執行緒存取）
    protected final HTMLHandler html = createHtmlHandler();
    // 建樹失敗或逾時的網站，例如「高雄市動物收容：逾時」
    private final List<String> failures = Collections.synchronizedList(new ArrayList<>());

    /** 狗、貓共用的領養關鍵字（順序固定，畫面上的關鍵字標籤照這個順序排）。權重取自 Keyword.DEFAULT_WEIGHTS。 */
    static final List<String> COMMON_KEYWORDS = List.of("送養", "動物之家", "收容", "流浪動物");
    /** 找狗時補的詞。 */
    static final List<String> DOG_KEYWORDS = List.of("狗", "犬");
    /** 找貓時補的詞。 */
    static final List<String> CAT_KEYWORDS = List.of("貓");
    /**
     * 搜尋字含這些詞，代表使用者想「領養」，這時才對買賣寵物的網站扣分。
     * 只搜「狗 貓」的人可能也想看寵物店，不扣分。
     */
    static final List<String> ADOPTION_INTENT = List.of("領養", "認養", "送養", "收養", "收容", "流浪", "動物之家", "中途", "浪浪");

    /**
     * 買賣寵物的詞，搜尋領養時以負權重扣分：找領養的人不想看到寵物店和犬舍。
     * 每個詞一頁最多算 10 次（Keyword.MAX_COUNTED），所以一頁最多扣 7 × 10 × 2 = 140 分。
     */
    static final List<String> COMMERCE_KEYWORDS = List.of("購買", "買賣", "出售", "販售", "價格", "寵物店", "犬舍", "貓舍");
    /** 買賣寵物的詞的權重。 */
    static final double COMMERCE_WEIGHT = -2.0;

    /** 依序執行五個步驟，子類別不能改順序。 */
    public final Report execute(Keyword... keywords) {
        long start = System.currentTimeMillis();
        // 使用者打的字用來找網站（步驟 1）；計分則再補上領養關鍵字（步驟 2）
        List<Keyword> kws = withAdoptionKeywords(keywords);
        failures.clear();

        // 1. 取得要排名的網站（由子類別實作）
        List<Seed> seeds = collectSeeds(keywords);

        // 搜尋領養時，同時查農業部開放資料（公立收容所的待認養動物）
        java.util.concurrent.CompletableFuture<List<Animal>> openDataJob = includeOpenData(keywords)
                ? java.util.concurrent.CompletableFuture.supplyAsync(() -> AdoptOpenData.fetch(html, Species.wantedBy(kws), wantedCities(kws)))
                : java.util.concurrent.CompletableFuture.completedFuture(new ArrayList<>());

        // 4.（提前開始）相關搜尋和建樹同時進行，不用等全部網站建完
        java.util.concurrent.CompletableFuture<List<String>> relatedJob =
                java.util.concurrent.CompletableFuture.supplyAsync(this::relatedTerms);

        // 2. 每個網站建一棵 Tree（平行），呼叫 buildTree() 後放入 BoManager
        boManager.clear();
        buildTreesInParallel(seeds, kws);

        // 3. BoManager.getBo()：依總分排名
        List<Tree> ranking = boManager.getBo();

        // 4. 取得相關搜尋（預設為空）；出錯就當作沒有
        List<String> related;
        try {
            related = relatedJob.join();
        } catch (RuntimeException e) {
            related = Collections.emptyList();
        }

        // 3.5 找出可以領養的動物：搜尋到的網站裡的動物清單＋開放資料，用同一套權重排名取前幾名
        List<Animal> animals = new ArrayList<>();
        for (Tree t : ranking) animals.addAll(t.getAnimals());   // 建樹時各頁已經找好
        try {
            // 開放資料最多再等 OPEN_DATA_WAIT_SEC 秒；太慢就先顯示其他結果，不讓整個搜尋卡住
            animals.addAll(openDataJob.get(OPEN_DATA_WAIT_SEC, TimeUnit.SECONDS));
        } catch (java.util.concurrent.TimeoutException e) {
            System.err.println("[開放資料] 超過 " + OPEN_DATA_WAIT_SEC + " 秒，這次先不顯示開放資料的動物");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | RuntimeException e) {
            System.err.println("[開放資料失敗] " + e.getMessage());
        }
        List<Animal> topAnimals = AnimalRanker.rank(animals, kws, AnimalRanker.TOP_K);

        // 5. 打包成 Report 回傳
        return new Report(ranking, related, sourceName(), kws, System.currentTimeMillis() - start,
                originalOrder(seeds), topAnimals);
    }

    /** 搜尋字裡的縣市（「桃園領養狗」→ 桃園；「北部」→ 6 個縣市；「板橋」→ 新北）；沒有就是空的。 */
    static List<String> wantedCities(List<Keyword> kws) {
        List<String> cities = new ArrayList<>();
        for (Keyword k : kws) {
            if (k.isCity() && k.getWeight() > 0 && !cities.contains(k.getName())) cities.add(k.getName());
        }
        return cities;
    }

    /** 是否查開放資料；預設在搜尋領養時查。 */
    protected boolean includeOpenData(Keyword... keywords) {
        // 搜品種也查：要先看有沒有可以領養的柴犬，沒有才列可以購買的網站
        return wantsAdoption(keywords) || hasBreed(withBreedKeywords(keywords));
    }

    static boolean hasBreed(List<Keyword> keywords) {
        for (Keyword k : keywords) if (k.isBreed() && k.getWeight() > 0) return true;
        return false;
    }


    /**
     * 計分用的關鍵字 = 使用者打的字 + 還沒出現的領養關鍵字。
     * 中文沒有空格斷詞，「台北領養狗」只會變成一個關鍵字；如果只用使用者打的字計分，
     * 大部分網站都會 0 分，排名就等於搜尋引擎原本的順序。
     * 搜尋字提到貓就補貓的詞、提到狗就補狗的詞（見 adoptionKeywordsFor）。
     * 搜尋字有領養相關的詞時（見 ADOPTION_INTENT），再補上買賣寵物的扣分詞，讓寵物店排到最後。
     * 使用者自己寫了同名的詞（例如 送養:3、價格:0）時，以使用者的權重為準。
     */
    static List<Keyword> withAdoptionKeywords(Keyword... keywords) {
        List<Keyword> result = withCityKeywords(withBreedKeywords(keywords));
        boolean topic = AdoptionClassifier.topicOnly(result);
        if (topic) result = boostTopicWords(result);
        Set<String> names = new HashSet<>();
        for (Keyword k : result) names.add(k.getName());
        Set<Species> wanted = Species.wantedBy(result);
        // 搜「咖啡」這類題目字：只補貓狗的詞，不補送養、收容…（要找的是「咖啡＋貓狗」，不是領養平台）
        List<String> extra = topic ? speciesKeywordsFor(wanted) : adoptionKeywordsFor(wanted);
        for (String name : extra) {
            if (names.add(name)) {
                result.add(new Keyword(name, Keyword.DEFAULT_WEIGHTS.getOrDefault(name, 1.0)));
            }
        }
        if (wantsAdoption(keywords)) {
            for (String name : COMMERCE_KEYWORDS) {
                if (names.add(name)) result.add(new Keyword(name, COMMERCE_WEIGHT));
            }
        } else if (hasBreed(result)) {
            // 搜品種但沒說要領養（例如「柴犬」）：買賣的詞只拿來數次數（權重 0、不影響分數），
            // 沒有可以領養的柴犬時，結果頁才知道哪些網站是在賣柴犬的
            for (String name : COMMERCE_KEYWORDS) {
                if (names.add(name)) result.add(new Keyword(name, 0));
            }
        }
        return result;
    }

    /**
     * 搜尋字裡的品種換成品種關鍵字（含別名，例如「柴柴」→「柴犬」，網頁寫「柴柴」「shiba」都算）：
     *  - 搜尋字剛好是品種名稱或別名：換成品種關鍵字；沒寫權重（權重 1）就用 Keyword.BREED_WEIGHT
     *  - 搜尋字含品種但還有其他字（例如「柴犬領養」）：保留原本的字，另外加一個品種關鍵字
     * 負權重的詞（例如 柴犬:-1）不處理，照原樣扣分。
     */
    static List<Keyword> withBreedKeywords(Keyword... keywords) {
        List<Keyword> result = new ArrayList<>();
        Set<String> breeds = new HashSet<>();
        for (Keyword k : keywords) {
            Breed b = k.getWeight() > 0 ? Breed.find(k.getName()) : null;
            if (b == null) {
                result.add(k);
                continue;
            }
            if (b.isNamedBy(k.getName())) {
                double w = k.getWeight() == 1.0 ? Keyword.BREED_WEIGHT : k.getWeight();
                if (breeds.add(b.getName())) result.add(Keyword.breed(b, w));
            } else {
                result.add(k);
                if (breeds.add(b.getName())) result.add(Keyword.breed(b, Keyword.BREED_WEIGHT));
            }
        }
        return result;
    }

    /**
     * 搜尋字裡的縣市換成縣市關鍵字（「台中」「臺中市」都算同一個），做法跟品種一樣：
     * 剛好是縣市名稱就換掉（沒寫權重就用 Keyword.CITY_WEIGHT）；含縣市但還有別的字就另外加一個。
     */
    static List<Keyword> withCityKeywords(List<Keyword> keywords) {
        // 先記下直接寫出來的縣市：「台北 信義區」的信義區只算台北（信義區在基隆、南投也有）
        Set<String> explicit = new HashSet<>();
        for (Keyword k : keywords) {
            City c = k.getWeight() > 0 && !k.isBreed() ? City.find(k.getName()) : null;
            if (c != null) explicit.add(c.getName());
        }
        List<Keyword> result = new ArrayList<>();
        Set<String> cities = new HashSet<>();
        for (Keyword k : keywords) {
            boolean usable = k.getWeight() > 0 && !k.isBreed() && !k.isCity();
            City c = usable ? City.find(k.getName()) : null;
            // 大區域、行政區：「北部」→ 台北 新北 基隆…、「板橋」→ 新北（見 Place）
            List<String> more = usable ? com.example.boogle.bo.Place.citiesIn(k.getName(), explicit) : List.of();
            if (c == null && more.isEmpty()) {
                result.add(k);
                continue;
            }
            if (c != null && c.isNamedBy(k.getName())) {
                double w = k.getWeight() == 1.0 ? Keyword.CITY_WEIGHT : k.getWeight();
                if (cities.add(c.getName())) result.add(Keyword.city(c, w));
            } else {
                result.add(k);
                if (c != null && cities.add(c.getName())) result.add(Keyword.city(c, Keyword.CITY_WEIGHT));
            }
            for (String name : more) {
                City m = City.find(name);
                if (m != null && cities.add(m.getName())) result.add(Keyword.city(m, Keyword.CITY_WEIGHT));
            }
        }
        return result;
    }

    /** 使用者打的正權重關鍵字裡，有沒有領養相關的詞（例如「領養狗」「流浪狗」也算）。 */
    static boolean wantsAdoption(Keyword... keywords) {
        for (Keyword k : keywords) {
            if (k.getWeight() <= 0) continue;
            for (String word : ADOPTION_INTENT) {
                if (k.getName().contains(word)) return true;
            }
        }
        return false;
    }

    /** 依要找的物種決定補哪些詞：只找貓就不加「狗、犬」，只找狗就不加「貓」，都沒提到就兩種都加。 */
    /** 題目字的權重乘幾倍：讓「有提到咖啡」比「狗出現很多次」重要。 */
    static final double TOPIC_BOOST = 3.0;

    /** 題目字權重 × TOPIC_BOOST，其他不變。 */
    static List<Keyword> boostTopicWords(List<Keyword> keywords) {
        Set<String> topic = new HashSet<>(AdoptionClassifier.topicWords(keywords));
        List<Keyword> result = new ArrayList<>();
        for (Keyword k : keywords) {
            result.add(topic.contains(k.getName()) ? new Keyword(k.getName(), k.getWeight() * TOPIC_BOOST) : k);
        }
        return result;
    }

    /** 只有貓狗的詞（題目字搜尋用）。 */
    static List<String> speciesKeywordsFor(Set<Species> wanted) {
        List<String> names = new ArrayList<>();
        if (wanted.contains(Species.DOG)) names.addAll(DOG_KEYWORDS);
        if (wanted.contains(Species.CAT)) names.addAll(CAT_KEYWORDS);
        return names;
    }

    static List<String> adoptionKeywordsFor(Set<Species> wanted) {
        List<String> names = new ArrayList<>();
        if (wanted.contains(Species.DOG)) names.addAll(DOG_KEYWORDS);
        if (wanted.contains(Species.CAT)) names.addAll(CAT_KEYWORDS);
        names.addAll(COMMON_KEYWORDS);
        return names;
    }

    /** 步驟 2：每個網站一個工作，交給執行緒池；結果依 seeds 原本的順序放入 BoManager。 */
    private void buildTreesInParallel(List<Seed> seeds, List<Keyword> kws) {
        if (seeds.isEmpty()) return;

        List<Callable<Tree>> tasks = new ArrayList<>();
        for (Seed seed : seeds) {
            tasks.add(() -> {
                Tree tree = new Tree(seed.getName(), seed.getUrl(), kws);
                tree.buildTree(html);
                return tree;
            });
        }

        List<Future<Tree>> futures;
        try {
            // 全部完成或時間到才回傳；時間到時，沒做完的工作會被 cancel
            futures = POOL.invokeAll(tasks, BUILD_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            recordFailure("全部網站", "搜尋被中斷");
            return;
        }

        for (int i = 0; i < futures.size(); i++) {
            Seed seed = seeds.get(i);
            try {
                boManager.add(futures.get(i).get());
            } catch (CancellationException e) {
                recordFailure(seed.getName(), "超過 " + BUILD_TIMEOUT_SEC + " 秒未完成");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                recordFailure(seed.getName(), cause.getClass().getSimpleName() + "：" + cause.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                recordFailure(seed.getName(), "搜尋被中斷");
            }
        }
    }

    private void recordFailure(String site, String reason) {
        String msg = site + "：" + reason;
        failures.add(msg);
        System.err.println("[建樹失敗] " + msg);
    }

    /** 本次搜尋中建樹失敗或逾時的網站（給除錯與畫面提示用）。 */
    public List<String> getFailures() {
        return new ArrayList<>(failures);
    }

    /** 建立 HTMLHandler；測試可以覆寫，換成不連網的假物件。 */
    protected HTMLHandler createHtmlHandler() {
        return new HTMLHandler();
    }

    /** 由子類別決定要排名的網站。 */
    protected abstract List<Seed> collectSeeds(Keyword... keywords);

    /** 對照頁左邊「搜尋引擎原本的順序」；預設就是全部候選網站，Tavily 模式只放 Tavily 的結果。 */
    protected List<Seed> originalOrder(List<Seed> seeds) {
        return seeds;
    }

    /** 預設回傳空清單，需要時由子類別覆寫。 */
    protected List<String> relatedTerms() {
        return Collections.emptyList();
    }

    /** 顯示在畫面上的資料來源。 */
    protected String sourceName() {
        return "指定網站";
    }
}
