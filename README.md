# Boogle：領養狗、貓搜尋引擎

2026 資料結構期末專案，第 3 組。

想領養狗或貓的人，常常要在政府收容系統、民間協會和各縣市動物之家之間來回查找，一般搜尋引擎又容易把寵物買賣排在前面。Boogle 依「這個網站對領養有沒有幫助」重新排序：抓取網站首頁與子網頁、建立網站樹，用「關鍵字次數 × 權重」計分（子頁打五折），再排出名次。結果頁會顯示網站上的動物縮圖。計分細節見「[計分規則](#計分規則)」。

**Demo：12/17（四）**

## 目錄

| 資料夾 | 內容 |
|---|---|
| `final/` | 期末專案本體（Spring Boot），所有開發都在這裡 |
| `eval/` | 和 Tavily 原始排名比較用的查詢與評分表 |
| `HW8/` | HW8 作業，原本放在 imapple777/2026DS_group3，只保留不再修改 |

---

## 一、環境準備

- **JDK 21 以上**。Maven 不用另外裝，專案附了 `mvnw`（Windows 用 `mvnw.cmd`）。
- **Tavily 金鑰**：只有「真實搜尋」需要。到 https://app.tavily.com 免費申請，每人用自己的。
  - 金鑰只放在終端機的環境變數：Mac 用 `export TAVILY_API_KEY=tvly-...`，Windows PowerShell 用 `$env:TAVILY_API_KEY="tvly-..."`。關掉終端機就要重設。
  - repo 是公開的，**金鑰絕對不能出現在任何檔案、commit 或群組訊息裡**。萬一外流，到 Tavily 後台作廢、重新產生一組。
  - 免費額度有限，平常請用下面的「測試」和「假資料畫面」。

## 二、三種執行方式

先 `cd final`，再依照需要選一種：

| 用途 | 指令 | 需要金鑰 | 說明 |
|---|---|:-:|---|
| 檢查自己的程式 | `./mvnw test` | 否 | 不連網，後端組員主要用這個 |
| 看畫面 | `./mvnw spring-boot:run -Dspring-boot.run.profiles=mock` | 否 | 回傳 `MockFacade` 裡寫死的三個假網站；後端的程式完全不會被執行 |
| 真實搜尋 | `./mvnw spring-boot:run` | 是 | 實際抓網頁，第一次通常 10～25 秒；10 分鐘內再搜同樣的網站會快很多（共用快取） |
| 收集評估資料 | `./mvnw spring-boot:run -Dspring-boot.run.profiles=eval` | 是 | 跑 `eval/queries.csv` 的 10 個查詢，不開網頁；步驟見 `eval/README.md` |

網站啟動後打開 http://localhost:8080 。

Mac 出現 `permission denied: ./mvnw` 時，把 `./mvnw` 換成 `sh ./mvnw` 即可。

本機執行時網站只接受自己電腦的連線；同一個 Wi-Fi 的其他人連不進來。若 `localhost` 打不開，改用 http://127.0.0.1:8080 。

### 部署到網路上（Render）

不用自己啟動、有網址就能用。設定檔是最外層的 `Dockerfile` 和 `render.yaml`。

1. 用 GitHub 帳號登入 https://render.com ，選 **New → Blueprint**，連到這個 repo。
2. Render 會請你填兩個值：`TAVILY_API_KEY`（Tavily 金鑰）和 `BOOGLE_PASSWORD`（網站密碼，打開網站時要輸入；使用者名稱隨意）。
3. 等它建置完成（第一次約 5～10 分鐘），就會得到一個 `https://boogle-xxxx.onrender.com` 的網址。之後每次合併進 `main` 都會自動重新部署。

| 環境變數 | 用途 | 預設 |
|---|---|---|
| `TAVILY_API_KEY` | Tavily 金鑰 | （必填） |
| `BOOGLE_PASSWORD` | 網站密碼；不設就不需要密碼 | 空 |
| `BOOGLE_TAVILY_PER_HOUR` | 每個 IP 每小時最多幾次 Tavily 搜尋 | 100 |
| `BOOGLE_TAVILY_PER_DAY` | 全站每天最多幾次 Tavily 搜尋 | 500 |

注意：免費方案閒置 15 分鐘會睡著，下次打開要等約 1 分鐘，Demo 前先打開一次。部署版會擋住爬蟲去抓內部網路（`BOOGLE_BLOCK_PRIVATE_HOSTS=true`），每頁最多讀 1 MB、只讀網頁和文字。

### 計分規則

搜尋字會拿來找網站（Tavily 模式）和計分；計分時程式還會自動補上一些詞。畫面上的「關鍵字」會列出實際用來計分的所有詞，紅色是扣分的詞。

| 規則 | 說明 | 程式位置 |
|---|---|---|
| 補上領養關鍵字 | 搜尋字提到貓就補「貓」，提到狗或犬就補「狗、犬」，都沒提到就三個都補；另外一律補「送養、動物之家、收容、流浪動物」 | `AbstractCommand.withAdoptionKeywords()` |
| 只顯示領養平台 | 結果頁預設只顯示「可以領養的平台」：首頁不是文章或新聞，而且是常用領養網站、或網站裡找得到認養專區／待認養清單。其他網站藏起來並顯示藏了幾個；勾選「顯示全部網站」可看全部。搜尋字有「指南、教學、流程、須知、懶人包、攻略、如何…」時，代表想看教學文章：文章不打折、也不藏、Tavily 查詢不補「待認養 送養」。對照頁不受影響 | `SearchController.adoptionPlatforms()` |
| 多語言搜尋 | 英文、簡體、日文、韓文的搜尋字先轉成繁體中文關鍵字再計分：`adopt dog`→領養 狗、`领养猫`→領養貓、`里親 猫`→領養 貓、`강아지 입양`→狗 領養；emoji：🐶→狗、🐱→貓、🐩→貴賓（品種）、🦮→導盲犬、🐾→寵物、🏠→領養，顏色 emoji 轉成毛色（🖤🐱→黑色 貓、🧡🐱→橘色 貓、🐈‍⬛→黑色 貓），對不到的 emoji 拿掉；英文品種和縣市也會轉（shiba→柴犬、taipei→台北）；權重寫法照用（`adopt:3`）。結果頁會提示「已將…當成…搜尋」 | `bo/Lang.java` |
| 品種：先領養、沒有才購買 | 搜尋字有品種（柴犬、英短…）時，毛孩卡片只列這個品種（別名也算），也會查開放資料。沒有可以領養的，改列「可以購買的網站」：不是領養平台、有提到品種也有提到買賣詞（購買、出售、寵物店、犬舍、貓舍…），依提到品種的次數排序，並提醒確認「特定寵物業許可證字號」；一個都沒有時提供一鍵改用 Tavily 搜「柴犬 購買 寵物店」。只搜品種時買賣詞權重是 0（只數次數、不影響排名），說要領養時照樣扣分 | `SearchController.buySites()`、`AnimalRanker` |
| 地區搜尋 | 縣市（台中、臺中市）之外，也認得大區域（北部、中部、南部、東部、離島、雙北、北北基、桃竹苗、中彰投、雲嘉南、高屏、花東…）和 361 個行政區／鄉鎮（板橋→新北、內湖→台北、鳳山→高雄）；同名的行政區（信義區）看搜尋字裡的縣市決定；容易誤會的名稱（獅子、清水、楊梅…）要寫「區鄉鎮市」才算。開放資料依每個縣市代碼查詢、卡片只顯示這些縣市的動物。「📍 我附近」用瀏覽器定位找最近的縣市（位置只在瀏覽器裡用，送出的只有縣市名稱） | `bo/Place.java`、`templates/fragments.html` |
| 毛色篩選 | 搜尋字有「黑色」「白貓」「橘色」（或 🖤🐱）時，毛孩卡片只顯示確定是這個顏色的：顏色字後面接色／貓／狗／毛…（開放資料「黑色混種貓」「黑白色混種貓」），或名字裡有這個顏色字（「小黑」）；看不出毛色的不顯示 | `bo/Coat.java` |
| 年齡篩選 | 「年齡」選單（幼年未滿 1 歲／成年 1～7 歲／老年 8 歲以上）或直接打「幼犬」「成貓」「老狗」「3歲以下」「8歲以上」。動物的年紀先換成歲數（9歲、3個月、2歲6個月、8週、2020年出生），換不出來再看字（開放資料只有幼年／成年）；有指定年齡時看不出年紀的不顯示 | `bo/Age.java` |
| 毛孩卡片換一批 | 最多 50 隻，一次顯示 10 隻，按「換一批」換下一批（最後一批之後回到第一批）；只在瀏覽器切換，不重新搜尋。每一批同一個來源最多 5 隻（來源不夠時才放寬），第一批仍是分數最高的 | `AnimalRanker.toBatches()`、`templates/result.html` |
| 無關的字（題目字） | 搜尋字跟領養、貓狗、縣市、品種都無關時（例如「咖啡」「iPhone」「疫苗」），改找「同時提到這個字和貓狗」的網站：題目字權重 ×3、只補狗/犬/貓、不補送養等領養詞、領養頁不加分、文章不打折、全部網站都顯示、不顯示毛孩卡片。同一頁要同時提到題目字和貓狗才照常計分，只提到一邊的打 1 折；英文接數字的詞（iphone18、iPhone 18）有沒有空白都算同一個。「指定網站」都沒提到、或沒有網站同時提到時，提示一鍵改用 Tavily 搜「咖啡 寵物 狗 貓」（不自動改，避免偷用額度）。加上領養詞（「咖啡 領養」）就照一般領養搜尋 | `AdoptionClassifier.topicWords()`、`AbstractCommand.withAdoptionKeywords()` |
| 開放資料備份 | 主機在國外（Render）連不上農業部開放資料時，改用 `final/src/main/resources/opendata/` 裡的備份（全國＋22 個縣市代碼），卡片來源標「（備份）」。備份要在台灣的網路上執行 `sh tools/opendata-snapshot.sh` 下載，不會自動更新 | `AdoptOpenData.snapshot()`、`tools/opendata-snapshot.sh` |
| 預先抓取（加速） | 網站啟動後在背景每 20 分鐘把「指定網站」的所有網頁、農業部開放資料（全國＋各縣市）先抓好放進快取（保留 30 分鐘），搜尋時不用再等網路。`BOOGLE_WARMUP=false` 可關掉 | `logic/Warmup.java` |
| Q 版小狗介面 | 暖色系介面、原創 SVG Q 版小狗（三種花色，會搖尾巴、眨眼）；載入中、查無結果、標題旁都有小狗（動物卡片一律用動物本人的照片）；手機版動物卡片兩欄 | `templates/fragments.html` |
| 縣市 | 搜尋字有縣市（台中、臺中市…共 20 個，新竹、嘉義的縣市合併）時，加上權重 4 的縣市關鍵字，「台」「臺」都算；動物卡片只列該縣市的動物（看不出縣市的照常列） | `AbstractCommand.withCityKeywords()`、`bo/City.java` |
| 可以領養的毛孩（動物卡片） | 從搜尋到的每個網站裡找出動物卡片（不需要專用程式），加上農業部動物認領養開放資料，用同一套關鍵字權重計分，取前 12 名顯示在結果頁最上方；點卡片連回原網站。已送出、已認養、助養方案、有標價的不列；同一個來源最多 6 隻 | `bo/AnimalFinder.java`、`bo/AnimalRanker.java`、`service/AdoptOpenData.java` |
| 品種 | 搜尋字有品種（柴犬、柯基、貴賓、米克斯、英短、橘貓…共 28 種，清單在 `bo/Breed.java`）時，加上品種關鍵字：權重 4（自己寫了權重就照你寫的），別名也算（柴柴、shiba）；「柯基」「英短」也能判斷是在找狗或貓。結果頁會標示每個網站提到幾次，勾選「只看提到品種的網站」可以藏起沒提到的 | `AbstractCommand.withBreedKeywords()`、`Keyword`、`SearchController.visibleRanking()` |
| 寵物店扣分 | 搜尋字含領養、認養、送養、收養、收容、流浪、動物之家、中途、浪浪時，再補「購買、買賣、出售、販售、價格、寵物店、犬舍」，權重 −2 | 同上 |
| 使用者優先 | 使用者自己寫了同一個詞（例如 `送養:3`、`價格:0`），以使用者的權重為準 | 同上 |
| 同一詞最多算 10 次 | 每個詞在一頁裡最多算 10 次，避免字典之類一直重複同一個詞的頁面衝到前面；明細仍顯示實際次數 | `Keyword.getScore()` |
| 子頁打五折、有上限 | 網站總分 = 首頁分數 + 0.5 × 子頁分數，但子頁加的分不超過首頁分數；首頁 0 分或負分時子頁加不了分 | `Node.calculateSum()` |
| 別種動物打 2 折 | 只找狗（或只找貓）時，提到另一種動物比較多的頁面，正分乘以 0.2；明細會用紅字標示 | `Node.ownScore()` |
| 待認養清單加分、文章扣分 | 依頁面內容判斷領養等級：認養專區或列表 +30，有個別待認養動物資料（性別、年齡、編號、認養申請…）+60；部落格、懶人包、指南、新聞、新聞網站的標籤頁這類文章，關鍵字分數只算 4 成。只是規則判斷，不保證動物現在還能領養 | `bo/AdoptionClassifier.java`、`Node.adoptionBonus()` |
| 搜尋領養時加入常用領養網站 | Tavily 模式搜尋領養時，把指定網站裡的 5 個領養網站也加進來一起排名；搜尋字提到貓（或狗貓都沒提）時，再加台灣認養地圖的貓咪送養頁（同網域不重複）。對照頁左邊仍只列 Tavily 原本的結果 | `TavilySearchCommand.collectSeeds()` |
| 搜尋領養時改寫 Tavily 查詢 | 補上「待認養 送養」，讓 Tavily 多找待認養清單、少找指南文章（原本補「動物之家」會找回一堆新聞標籤頁，12/15 改掉） | `TavilySearchCommand.withListingIntent()` |
| Tavily 查詢補「狗 貓」 | Tavily 模式下，查詢沒提到狗或貓時自動補上，避免只搜「領養」卻找回收養小孩的網頁 | `TavilySearchCommand.withAnimalContext()` |

### 用到的資料結構

| 資料結構 | 用在哪裡 | 程式位置 |
|---|---|---|
| 樹（網站樹） | 每個網站建一棵樹：首頁是根、子頁是子節點，用 BFS（佇列）一層一層展開；網站總分是樹上的加總 | `bo/Tree.java`、`bo/Node.java` |
| 樹（HTML 樹） | 每個網頁用**堆疊**建成一棵 DOM 樹，再用 DFS（後序走訪）算出每個節點底下有幾張圖片，找出動物卡片 | `service/HtmlDom.java`、`bo/AnimalFinder.java` |
| 雜湊表 | 網站樹記錄走過的網址；動物卡片依「標籤＋class」分組（同一種排版出現 3 次以上才算清單）；每個來源最多幾隻 | `Tree.visited`、`AnimalFinder`、`AnimalRanker` |
| 排序 | 網站依總分排名 | `bo/BoManager.java` |
| Heap（優先佇列） | 動物依權重分數取前 12 名 | `bo/AnimalRanker.java` |
| 佇列 | 網站樹的 BFS | `Tree.buildTree()` |
| 雜湊表（字典） | 多語言搜尋：簡體字→繁體字、外文詞→中文詞，查一次 O(1)；外文詞照長度排序，長的詞先比（golden retriever 先於 golden） | `bo/Lang.java` |

### 指定網站（signal `S`）

寫在 `logic/SearchKeywordCommand.java`，共 7 個：

| 網站 | 角色 |
|---|---|
| 臺北市動物保護處、中華民國保護動物協會、台灣防止虐待動物協會（領養小站）、PACK 台灣認養地圖、高雄市動物收容 | 領養網站 |
| 台灣認養地圖（貓咪送養） | 對照組：只送養貓。搜「狗」時應該往後掉 |
| 某寵物店（幼犬買賣） | 對照組：賣狗的寵物店。搜「領養」時應該排最後 |

12/13 換掉了 3 個爬不到內容的網站（原因見 `final/src/test/resources/crawler-verification.txt`）。

---

## 三、分工

| 角色 | 負責人 | 負責的檔案（在 `final/src/main/` 底下） | 這部分用到的資料結構 |
|---|---|---|---|
| A 計分核心 | imapple777 | `bo/` 的 Keyword、Node、Tree、BoManager | 樹、佇列（BFS）、後序走訪、HashSet、自己寫的排序 |
| B 爬蟲 | yogacc11 | `service/HTMLHandler.java` | 字串處理、HashMap 快取 |
| C 搜尋流程＋整合 | Hxx319（3hsuan19） | `logic/`、`service/TavilySearchService.java`、`eval/` | Command 與 Template Method、執行緒池 |
| D 前端＋簡報 | 114306008-ai | `controller/`、`resources/templates/` | 樹狀資料的遞迴顯示 |

- 每個類別開頭都有 `TODO(A)`、`TODO(B)`…… 的待辦清單，照著做就好。
- 只改自己負責的檔案。`pom.xml`、`application*.properties`、這份 README 是大家共用的，要改先在群組講。
- C 負責審核所有 Pull Request，並把大家寫的報告段落合成一份。

## 四、模組之間的約定

```
瀏覽器 ──► SearchController（D）──► Facade（C）──► Command（C）
                                                   │  每個網站一棵 Tree（A）
                                                   │  Node 透過 HTMLHandler（B）取得網頁
                                                   │  Keyword 計數（A），BoManager 排名（A）
瀏覽器 ◄── result.html（D）◄────── Report ◄───────┘
```

以下幾個地方會牽動別人的程式，**要改之前先在群組講好**：

- `Facade.execute(String signal, Keyword... keywords)`：signal `S` 是 7 個指定網站，`T` 是 Tavily 搜尋，回傳 `Report`。
- `Report` 的欄位：排名、相關搜尋、資料來源、關鍵字、耗時、搜尋引擎原本的順序。**12/12 起不再更動。**
- `Tree.buildTree(HTMLHandler h)` 與 `BoManager.getBo()`。
- `HTMLHandler` 每個方法的參數與回傳值（12/13 新增 `getImages()`，回傳 `PageImage`：圖片網址與 alt 文字）。
- `TavilySearchService.search(q)` 回傳「網址 → 標題」，順序即 Tavily 的排名。

---

## 五、時程

| 日期 | 要完成的事 |
|---|---|
| 12/9（三） | repo 建好、加入協作者；每個人 clone 後能跑測試和假資料畫面 |
| 12/10（四）～12/11（五） | A、B 的測試全部通過並合併；D 用假資料做好首頁與結果頁、parseInput 測試通過；C 用 Tavily 跑出第一輪結果 |
| 12/12（六） | 兩種搜尋模式從頭跑到尾；`Report` 欄位定案 |
| 12/13（日） | 相關搜尋、對照頁、錯誤畫面；A 用真實結果調權重；開始人工評分 |
| 12/14（一） | 不再加新功能；Precision@5 算完；報告段落交給 C |
| 12/15（二） | 簡報、Demo 腳本、錄好備用影片 |
| 12/16（三） | 彩排；只修會影響 Demo 的錯誤 |
| 12/17（四） | Demo |

誰在等誰：A、B 的成果 12/11 要合併，C 才能在 12/12 串起真實搜尋；C 跑通後，D 才能把畫面接上真資料。卡住超過半天就在群組說，不要自己悶著。

---

## 六、Git 工作方式

一件工作 = 一條 branch = 一個 Pull Request。branch 用 `角色/工作` 命名，例如 `A/tree-bfs`、`D/result-page`。

```bash
git switch main && git pull                 # 從最新的 main 出發
git switch -c A/tree-bfs                    # 開這次工作的 branch
# …寫程式，刪掉自己測試上的 @Disabled…
cd final && ./mvnw test && cd ..            # 全部通過才繼續
git add -A && git commit -m "Tree：BFS 建樹與去重"
git push -u origin A/tree-bfs
```

push 之後到 GitHub 按「Compare & pull request」，描述欄會自動出現範本，填好送出等 C 審核。合併後這條 branch 就可以刪掉，下一件工作再從 `git switch main` 開始。

送出 PR 前自己檢查：

- [ ] `./mvnw test` 全部通過
- [ ] 只動了自己負責的檔案
- [ ] 沒有金鑰、沒有 `target/` 資料夾

## 七、怎樣算做完

每個人的驗收測試已經寫好，先用 `@Disabled` 關著。把它刪掉、讓測試全部通過、PR 合併，就算完成。

| 角色 | 測試類別 | 數量 | 只跑自己的測試 |
|---|---|:-:|---|
| A | KeywordTest、TreeTest、BoManagerTest | 14 | `./mvnw test -Dtest=KeywordTest,TreeTest,BoManagerTest` |
| B | HTMLHandlerTest | 5 | `./mvnw test -Dtest=HTMLHandlerTest` |
| C | CommandTest | 3 | `./mvnw test -Dtest=CommandTest` |
| D | SearchControllerTest | 4 | `./mvnw test -Dtest=SearchControllerTest` |

A 的測試用寫好的假網頁，不用等 B；C 的測試用假的 Tavily，不花額度。

## 八、常見問題

**Q：忘了開 branch，直接在 main 上改了？**
還沒 commit 的話，執行 `git switch -c 新的branch名稱`，改動會一起帶過去。已經 commit 了就先別 push，到群組問 C。

**Q：push 時要我輸入密碼？**
GitHub 不收帳號密碼，要用 Personal Access Token：頭像 → Settings → Developer settings → Personal access tokens 產生一組，勾選 `repo`。貼上時畫面不會顯示任何字，直接按 Enter。

**Q：假資料畫面的分數一直沒變？**
正常。假資料畫面不會執行後端的程式，要看真實分數請用真實搜尋。假資料畫面也不會有動物縮圖。

**Q：某個網站從結果裡消失了？**
代表它建樹失敗（逾時或出錯）。啟動網站的終端機會印出 `[建樹失敗] 網站名稱：原因`。

**Q：網站名稱變成網址、分數是 0？**
代表下載失敗（例如 Java 驗證不了該網站的 HTTPS 憑證），請到群組回報，換一個網站。
