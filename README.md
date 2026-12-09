# Boogle：領養狗搜尋引擎

2026 資料結構期末專案，第 3 組。

想領養狗的人，常常要在政府收容系統、民間協會和各縣市動物之家之間來回查找，一般搜尋引擎又容易把寵物買賣排在前面。Boogle 依「這個網站對領養有沒有幫助」重新排序：抓取網站首頁與子網頁、建立網站樹，用「關鍵字次數 × 權重」計分（子頁打五折），再排出名次。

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
| 真實搜尋 | `./mvnw spring-boot:run` | 是 | 實際抓網頁，一次可能要等數十秒 |

網站啟動後打開 http://localhost:8080 。

---

## 三、分工

| 角色 | 負責人 | 負責的檔案（在 `final/src/main/` 底下） | 這部分用到的資料結構 |
|---|---|---|---|
| A 計分核心 | （填名字） | `bo/` 的 Keyword、Node、Tree、BoManager | 樹、佇列（BFS）、後序走訪、HashSet、自己寫的排序 |
| B 爬蟲 | （填名字） | `service/HTMLHandler.java` | 字串處理、HashMap 快取 |
| C 搜尋流程＋整合 | （填名字） | `logic/`、`service/TavilySearchService.java`、`eval/` | Command 與 Template Method、執行緒池 |
| D 前端＋簡報 | （填名字） | `controller/`、`resources/templates/` | 樹狀資料的遞迴顯示 |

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

- `Facade.execute(String signal, Keyword... keywords)`：signal `S` 是 5 個指定網站，`T` 是 Tavily 搜尋，回傳 `Report`。
- `Report` 的欄位：排名、相關搜尋、資料來源、關鍵字、耗時、搜尋引擎原本的順序。**12/12 起不再更動。**
- `Tree.buildTree(HTMLHandler h)` 與 `BoManager.getBo()`。
- `HTMLHandler` 每個方法的參數與回傳值。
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
正常。假資料畫面不會執行後端的程式，要看真實分數請用真實搜尋。
