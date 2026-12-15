# 評估：Boogle 的排名有沒有比 Tavily 好？

我們用 Precision@5 回答這個問題：前 5 筆結果裡，有幾筆真的能幫人找到可以領養的狗。由 C 負責整理和計算，評分工作全組一起分。

## 用到的檔案

| 檔案 | 誰產生 | 內容 |
|---|---|---|
| `queries.csv` | 事先定好 | 10 個固定的測試查詢。評估開始後就不要再改，前後才能比較 |
| `results.csv` | EvalRunner | 每個查詢兩組前 5 名：`tavily`（原本順序）與 `boogle`（重新排序） |
| `to-rate.csv` | EvalRunner | 給組員評分的表：同一查詢的網址合併去重、打亂順序、不寫來源 |
| `judgments.csv` | 組員 | 每一筆評分紀錄 |
| `precision.md` | Precision.java | 計算結果，可以直接貼進報告 |

## 步驟

1. **收集結果（C）**：在 `final/` 底下設好 `TAVILY_API_KEY`，執行
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=eval
   ```
   程式會用 Tavily 模式跑完 10 個查詢（約 5～10 分鐘），寫出 `results.csv` 和 `to-rate.csv`，然後自己結束。
   這個模式不開網頁伺服器，網站同時開著也沒關係。跑完把兩個檔案 commit 上去。
2. **評分（全組）**：每個網址由兩位組員各自評。打開 `to-rate.csv`，在自己負責的列填上 `rater`（自己的代號 A～D）和 `relevant`（1 或 0），
   填好的列貼到 `judgments.csv` 最後面。`source`、`rank` 留空即可，表上刻意不寫是哪個系統給的，評分時才不會偏心。
3. **對答案**：先跑一次步驟 4，`precision.md` 會列出「待討論」的網址。一起打開網頁討論後，
   在 `judgments.csv` 加一列 `rater` 填 `final`，`relevant` 填討論結果。
4. **計算（C）**：在 repo 最上層執行
   ```bash
   java eval/Precision.java
   ```
   程式會自動把分數對回 `results.csv` 的來源和名次，印出兩邊的 Precision@5，並寫成 `precision.md`。
   還有「待討論」或「未評分」的網址時，最後會提醒分數還不是最終結果。

### 注意：12/13 的計分規則調整

- 查詢沒提到狗或貓時，送給 Tavily 前會自動補上「狗 貓」。10 個查詢裡只有「米克斯 認養」會受影響，實際查詢是「米克斯 認養 狗 貓」。左右兩邊用的是同一份 Tavily 結果，比較仍然公平，報告裡寫明即可。
- 10 個查詢都含有領養相關的詞，所以寵物店、犬舍的扣分詞都會生效。
- 12/15 起，搜尋領養時 Tavily 查詢會再補上「待認養 動物之家」，而且 Boogle 會把 5 個常用領養網站也加進候選名單。所以 Boogle 的前 5 名可能出現 Tavily 原本沒有的網站；報告裡要寫明 Boogle 的候選來源是「Tavily 結果＋5 個常用領養網站」。計分規則的完整說明見最外層 README 的「計分規則」。

## 怎麼判斷「相關」

打開網頁後問自己：**看了這頁，能不能找到一隻可以領養的狗，或知道該去哪裡、怎麼辦理領養？**

- 算 1：收容所的動物列表、送養文章、認養流程與聯絡方式
- 算 0：寵物店或繁殖業者、新聞報導、論壇閒聊、打不開的網頁

## 計算方式

```
Precision@5 = 前 5 筆中算 1 的筆數 ÷ 5
```

報告要放兩樣東西：每個查詢各自的分數，以及兩個系統在 10 個查詢上的平均。`precision.md` 兩樣都有，另外附上評分者一致率，可以說明評分的可信度。

## judgments.csv 的格式

每一列是一位評分者對一筆結果的判斷：

```
query,source,rank,url,rater,relevant
```

| 欄位 | 填什麼 |
|---|---|
| `query` | 查詢字串，和 `queries.csv` 一致 |
| `source` | 留空（計算時程式會從 `results.csv` 對回來） |
| `rank` | 留空 |
| `url` | 網址 |
| `rater` | 評分者代號 A、B、C、D；討論後的最終結果填 `final` |
| `relevant` | 1 或 0 |

`to-rate.csv` 多一欄 `title`（網頁標題），方便評分時辨認；貼進 `judgments.csv` 時保留也沒關係，計算時會忽略。
