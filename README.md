# goo狗 搜尋狗專案

輸入關鍵字 → 向搜尋服務（Google、Brave、Tavily…）拿結果 → 用**自己寫的計分算法**重新排序 → 顯示在網頁上。

不需要開瀏覽器自動化，全部透過 API 取得結果。

---

## 目錄

1. [需要準備的東西](#1-需要準備的東西)
2. [申請 API key](#2-申請-api-key)
3. [把 key 放進專案](#3-把-key-放進專案)
4. [啟動程式](#4-啟動程式)
5. [專案結構](#5-專案結構)
6. [修改計分算法](#6-修改計分算法)
7. [新增其他搜尋來源](#7-新增其他搜尋來源)
8. [上傳到 GitHub（GitHub Desktop）](#8-上傳到-githubgithub-desktop)
9. [常見問題](#9-常見問題)
10. [多語言與身份](#10-多語言與身份)
11. [連結樹（連結分數 L）](#11-連結樹連結分數-l)
12. [關鍵字比對（KeywordTrie）](#12-關鍵字比對keywordtrie)
13. [評分規則（提案第 2 節）](#13-評分規則提案第-2-節)
14. [內文擷取與 LRU 快取](#14-內文擷取與-lru-快取)
15. [圖片模式](#15-圖片模式)

---

## 1. 需要準備的東西

- **Java 21 以上**（在終端機輸入 `java -version` 確認）
- **VS Code**，並安裝 *Extension Pack for Java* 和 *Spring Boot Extension Pack*（或用 IntelliJ）
- 至少一把搜尋服務的 **API key**（下一步教你申請）

Maven 不用另外裝，專案裡的 `mvnw` 會自動處理。

---

## 2. 申請 API key

API key 是搜尋服務給你的一串「通行密碼」，程式用它去拿搜尋結果。
**三個至少選一個就能用**（可以同時開好幾個），推薦先用 SerpApi。

### SerpApi（Google 搜尋結果）— 推薦

1. 到 <https://serpapi.com> 按 **Register** 註冊（Email 或 Google 帳號）
2. 去信箱收驗證信（可能還要驗證手機）
3. 登入後打開 <https://serpapi.com/manage-api-key>，複製 **Private API Key**

免費方案每月有固定搜尋次數，每搜尋一次用掉 1 次，剩餘次數在 Dashboard 看得到。

### Brave Search API（選用）

1. 到 <https://brave.com/search/api/> 註冊
2. 選免費方案（可能要填信用卡驗證，免費方案不會扣款）
3. 在 Dashboard 的 **API Keys** 建立並複製 key

### Tavily Search API（選用）

1. 到 <https://tavily.com> 註冊
2. 免費方案每月有固定額度（程式用 `basic` 搜尋，每次用掉 1 點）
3. 登入後在 Dashboard 複製 **API key**

---

## 3. 把 key 放進專案

1. 在專案資料夾（和 `pom.xml` 同一層）找到 `.env.example`
2. **複製一份，改名為 `.env`**（前面有一個點，沒有 `.txt`）
3. 打開 `.env`，把 key 貼在等號後面（不要加引號）：

   ```
   SERPAPI_KEY=你複製的那串key
   BRAVE_API_KEY=
   TAVILY_API_KEY=
   ```

   沒申請的就留空，程式會自動略過那個來源。

> ⚠️ **key 等於密碼**：不要寫進程式碼、不要截圖、不要貼到群組。
> `.env` 已經被 `.gitignore` 排除，上傳 GitHub 時不會被傳上去。
> 組員請各自申請，或私下傳給他們放進自己的 `.env`。

---

## 4. 啟動程式

**方法 A：VS Code**

打開 `src/main/java/com/example/dsfinal/DsfinalApplication.java`，按 `main` 上方的 **Run**。

**方法 B：終端機**（在專案資料夾執行）

```bash
./mvnw spring-boot:run
```

Windows 的 cmd / PowerShell 用 `mvnw.cmd spring-boot:run`。

> macOS / Linux 如果 `./mvnw` 顯示 **Permission denied**（`mvnw` 沒有可執行權限），改用 `sh ./mvnw spring-boot:run`，
> 或先執行一次 `chmod +x mvnw`。

看到 `Started DsfinalApplication` 後，用瀏覽器打開 <http://localhost:8080> 就可以搜尋了。
每筆結果下方會顯示 `score`、`來源`、`原名次`。

---

## 5. 專案結構

```
src/main/java/com/example/dsfinal/
├── DsfinalApplication.java            程式入口
├── controller/SearchController.java   API 入口：/api/search、/api/images、/api/languages、/api/profiles、/api/groups、/api/scorers
├── service/
│   ├── SearchService.java               流程：組查詢 → 搜尋 → 合併 → 計分 → 排序
│   ├── QueryExpander.java               自動補「狗」（第 13 節）
│   └── ImageSearchService.java          圖片搜尋流程（第 15 節）
├── provider/                          ★ 搜尋來源
│   ├── SearchProvider.java              接口（所有來源都要實作它）
│   ├── SerpApiGoogleProvider.java       Google（透過 SerpApi）
│   ├── BraveSearchProvider.java         Brave
│   ├── TavilySearchProvider.java        Tavily
│   └── SerpApiImageProvider.java        Google 圖片（第 15 節，不參與網頁搜尋的合併和計分）
├── scoring/                           ★ 計分算法
│   ├── ResultScorer.java                接口
│   ├── MyScorer.java                    Goo狗 評分公式（id：my）← 你自己的算法寫這裡
│   ├── DefaultScorer.java               簡單版（id：default）
│   ├── WeightScorer.java                只算密度分數 D（id：Weight）
│   ├── EmptyScorer.java                 不計分（id：Empty）
│   ├── KeywordTrie.java                 關鍵字字典樹（第 12 節）
│   ├── KeywordMatcher.java              用 Trie 數關鍵字出現幾次
│   ├── SearchQuery.java                 拆查詢語法（空白、OR、"詞組"、-排除）
│   ├── ScoringContext.java              計分時拿到的資料（查詢 + 身份）
│   └── TextUtil.java                    小工具（算關鍵字出現次數）
├── crawler/                           下載網頁
│   ├── HtmlKeywordExtractor.java        下載網頁、取主要內文和連結、LRU 快取（第 14 節）
│   ├── LinkTreeBuilder.java             用 BFS 建連結樹（第 11 節）
│   └── LinkTree.java、LinkNode.java     連結樹的資料結構
├── profile/                           身份（Profile、ProfileGroup、ProfileRegistry、ProfileLocalizer）
├── language/                          語言（Language、LanguageRegistry）
└── model/                             資料格式（SearchResult、SearchResponse、ScorerInfo、ImageResult、ImageResponse）

src/main/resources/
├── application.properties             設定檔
├── profiles.json、profiles.en.json    身份和關鍵字權重（中文／英文）
├── languages.json                     支援的語言
└── static/                            網頁
    ├── index.html
    ├── js/app.js
    ├── css/style.css
    └── i18n/zh-TW.json、en.json         網頁上的文字

src/test/java/com/example/dsfinal/     單元測試（crawler、profile、scoring、service）
```

搜尋流程：

1. 組出實際要搜尋的字串：身份的附加字、自動補「狗」（第 13 節）
2. 所有有設定 key 的來源**同時**搜尋
3. 同一個網址出現在多個來源 → **合併成一筆**
4. 下載每個網頁的內文，用計分算法幫每一筆算分數（不符合規則的會被排除）
5. 分數高的排前面，同分時依第 13 節的同分規則

某個來源失敗時，網頁會顯示警告，其他來源的結果照常顯示。

---

## 6. 修改計分算法

打開 [`scoring/MyScorer.java`](src/main/java/com/example/dsfinal/scoring/MyScorer.java)，改 `score()`（算分數）和 `accept()`（要不要排除）。存檔後重新搜尋就會看到新的排序。

在 `score(ScoringContext ctx, SearchResult r)` 裡可以用的資料：

| 寫法 | 意思 |
|---|---|
| `ctx.query().raw()` | 使用者輸入的原始關鍵字 |
| `ctx.query().groups()` | 查詢詞群組（空白 = 各自一組，OR 的詞放同一組） |
| `ctx.query().exact()`、`ctx.query().not()` | `"詞組"`、`-排除詞` |
| `ctx.profile()` | 使用者選的身份（`keywords()` 關鍵字權重、`stopwords()` 排除詞） |
| `r.title()` | 標題 |
| `r.snippet()` | 摘要 |
| `r.url()` | 網址 |
| `r.sources()` | 從哪些來源找到，例如 `["google", "brave"]` |
| `r.rank()` | 在原本搜尋引擎的名次（1 = 第一名） |
| `TextUtil.count(文字, 關鍵字)` | 關鍵字在文字裡出現幾次 |

### 目前有四種算法

網頁搜尋框下方的「計分算法」選單可以直接切換（會記在網址 `?scorer=id`）。

| id | 名稱 | 做什麼 |
|---|---|---|
| `my` | Goo狗 評分公式（預設） | **Score = D + Q + L**，並排除不符合查詢的結果（見下） |
| `default` | 簡單計分 | 標題出現查詢詞一次 +3、摘要出現一次 +1；只看標題和摘要，不看身份 |
| `Weight` | 只算權重 | 只算密度分數 D（身份關鍵字的權重），沒有 Q、L，也不排除結果 |
| `Empty` | 不計分 | 每筆都是 0 分，所以排序只剩同分規則（查詢詞在標題的先，再比搜尋引擎的原始名次） |

> id 要和程式裡 `@Component("名字")` 完全一樣，**大小寫也要一樣**，所以是 `Weight`、`Empty`（開頭大寫），不是 `weight`、`empty`。

**`my`（MyScorer）的公式**

- **D 密度分數**：身份字典的每個關鍵字，`出現次數 × 權重 ÷ 內文字數 × 100`，每個關鍵字最多加或扣 `scoring.c` 分，再全部加起來。內文字數至少算 `scoring.t-min`（避免短網頁分數暴衝）。查詢裡用 `-詞` 排除的詞，權重是 `scoring.not-weight`。
- **Q 查詢分數**：每個查詢詞，出現在標題 +2、出現在內文 +1，全部平均；有 2 個以上的詞而且全部出現，再 +1。
- **L 連結分數**：`L_max × 相關連結 ÷ 所有連結`（連結越深權重越小），見第 11 節。
- **排除（`accept`）**：`"詞組"` 沒有完整出現、或任一個查詢詞沒出現在標題或內文，這筆就不顯示，見第 13 節。

內文是下載網頁後取出的主要內容（第 14 節）；下載失敗就退回用搜尋結果的摘要。參數都在 `application.properties` 的 `scoring.*`。

預設選哪一個，在 `application.properties` 改這一行：

```properties
search.scorer=my        # my / default / Weight / Empty
```

**新增自己的算法**：在 `scoring` 套件新增一個 class 實作 `ResultScorer`，加上 `@Component("名字")`，
選單就會自動出現它。可以覆寫 `displayName()`、`description()` 設定選單上顯示的名稱和說明（英文名稱寫在 `static/i18n/en.json` 的 `scorers`）：

```java
@Component("title-only")
public class TitleOnlyScorer implements ResultScorer {
    @Override
    public double score(ScoringContext ctx, SearchResult r) {
        return TextUtil.count(r.title(), ctx.query().raw().trim());
    }
    @Override public String displayName() { return "只看標題"; }
    @Override public String description() { return "只計算查詢詞在標題出現的次數"; }
}
```

---

## 7. 新增其他搜尋來源

1. 在 `provider/` 資料夾新增一個 class，例如 `MySearchProvider.java`
2. `implements SearchProvider`，並在 class 上面加 `@Component`
3. 實作 3 個方法（要依語言送參數的話，再覆寫 `search(String query, Language language)`，範例看 `SerpApiGoogleProvider`）：

```java
@Component
public class MySearchProvider implements SearchProvider {

    public String name() {
        return "my-source";               // 顯示在結果上的來源名稱
    }

    public boolean isEnabled() {
        return true;                      // 通常寫成「有 API key 才 true」
    }

    public List<SearchResult> search(String query) throws Exception {
        List<SearchResult> results = new ArrayList<>();
        // 呼叫搜尋 API，把每一筆結果加進去，名次從 1 開始：
        // results.add(SearchResult.of(標題, 網址, 摘要, name(), 名次));
        return results;
    }
}
```

不用改其他檔案，程式啟動時會自動找到它。
怎麼呼叫 API、讀 JSON，可以直接複製 `BraveSearchProvider.java` 或 `TavilySearchProvider.java` 來改。

新來源需要 API key 的話：

1. 在 `.env` 加一行 `MY_KEY=...`
2. 在 `application.properties` 加一行 `my.key=${MY_KEY:}`
3. 在 class 裡用 `@Value("${my.key:}") String apiKey` 讀取

---

## 8. 上傳到 GitHub（GitHub Desktop）

### 第一次上傳

1. 下載安裝 <https://desktop.github.com>，打開後選 **Sign in to GitHub.com** 登入
2. **File → Add local repository…** → 選這個專案資料夾
3. 出現「does not appear to be a Git repository」→ 點 **create a repository**
   - **Git ignore 選 None、License 選 None**（專案已經有 `.gitignore`，選了會被蓋掉）
   - 按 **Create repository**
4. 看左邊 **Changes** 清單：**確認裡面沒有 `.env`**（有的話先停下來，不然 key 會被傳上去）
5. 左下角 Summary 填 `Initial commit` → 按 **Commit to main**
6. 上方按 **Publish repository**
   - 要公開就取消勾選 **Keep this code private**
   - 按 **Publish repository**
7. **Repository → View on GitHub** 就能在網頁上看到

### 之後每次修改

1. 改完程式存檔，GitHub Desktop 的 **Changes** 會自動列出改過的檔案（綠色 = 新增、紅色 = 刪除）
2. 填 Summary（例如 `修改計分算法`）→ **Commit to main**
3. 按 **Push origin**

### 常用功能

| 功能 | 用途 |
|---|---|
| **History** 分頁 | 看以前每次 commit 改了什麼 |
| 檔案按右鍵 → **Discard changes** | 放棄這個檔案還沒 commit 的修改 |
| **Fetch origin / Pull origin** | 拿組員推上去的修改（開始改之前先做，比較不會衝突） |
| GitHub 網頁 → Settings → **Collaborators** | 邀請組員 |
| **File → Clone repository** | 組員把專案下載到自己的電腦 |

---

## 9. 常見問題

**Q：`./mvnw` 顯示 Permission denied**
`mvnw` 沒有可執行權限。執行一次 `chmod +x mvnw`，或直接用 `sh ./mvnw spring-boot:run`。

**Q：搜尋時顯示「沒有可用的搜尋來源」**
程式沒讀到 key（`SERPAPI_KEY`、`BRAVE_API_KEY`、`TAVILY_API_KEY` 至少要有一個）。確認：
- `.env` 和 `pom.xml` 在同一層
- 檔名是 `.env`，不是 `.env.txt`（Windows 檔案總管要打開「副檔名」顯示才看得到）
- 等號後面有貼上 key、沒有多餘空白或引號
- 改完 `.env` 後有**重新啟動**程式

**Q：顯示「部分來源失敗：…」**
那個來源出問題（key 錯誤、免費次數用完…），其他來源的結果還是會顯示。到該服務的 Dashboard 檢查 key 和剩餘次數。

**Q：`search.scorer=xxx 找不到`**
`application.properties` 裡 `search.scorer` 的名字要和 `@Component("名字")` 完全一樣（大小寫也是），目前可用的是 `my`、`default`、`Weight`、`Empty`。

**Q：網頁打不開**
確認程式有啟動成功（看到 `Started DsfinalApplication`），網址是 <http://localhost:8080>。

---

## 10. 多語言與身份

網頁右上角可以切換**語言**（目前有繁體中文、English）。切換後會一起換掉：

- 網頁上的文字
- 身份的名稱、說明，以及**搜尋時附加的字**（英文不會再加上中文的「狗」）
- 計分用的關鍵字：中文關鍵字 + 該語言的關鍵字一起算（網頁常常中英混寫）
- 送給 Google / Brave 的語言參數（英文版會拿英文結果，但地區仍是台灣；Tavily 沒有語言參數）

語言會記在網址 `?lang=en`，也會記在瀏覽器裡，下次打開還是同一個語言。

### 相關檔案

| 檔案 | 內容 |
|---|---|
| `src/main/resources/profiles.json` | 所有身份（中文），**新增身份改這裡** |
| `src/main/resources/profiles.en.json` | 各身份的英文名稱、搜尋附加字、英文關鍵字 |
| `src/main/resources/languages.json` | 支援哪些語言、送給搜尋服務的語言參數 |
| `src/main/resources/static/i18n/zh-TW.json`、`en.json` | 網頁上的文字、計分算法的英文名稱 |

### 新增一個身份

1. 在 `profiles.json` 的最後加一筆（記得前一筆後面要有逗號）：

   ```json
   {
     "id": "grooming",
     "name": "美容洗澡",
     "group": "daily",
     "description": "狗狗洗澡、剪毛、美容店資訊",
     "queryPrefix": "",
     "querySuffix": "狗 美容",
     "keywords": { "洗澡": 3, "剪毛": 3, "美容師": 2, "團購": -2 },
     "stopwords": ["熱狗", "犬儒", "狗屁", "走狗"]
   }
   ```

   `group` 是這個身份要放在哪一組，可以用的組別寫在 `profiles.json` 最上面的 `groups`（目前有 `daily` 日常照顧、`health` 健康醫療、`adopt-travel` 領養與外出、`knowledge` 知識與其他）。
   要新增一組，就在 `groups` 加一筆 `{ "id": "...", "name": "..." }`，並在 `profiles.en.json` 的 `groups` 加上英文組名。沒寫 `group` 的身份會放在最後的「其他」。

2. 在 `profiles.en.json` 加同一個 id 的英文版（只寫要翻譯的欄位）：

   ```json
   "grooming": {
     "name": "Grooming",
     "description": "Bathing, haircuts and grooming salons",
     "querySuffix": "dog grooming",
     "keywords": { "bath": 3, "haircut": 3, "groomer": 2 }
   }
   ```

   沒寫英文版也能用，英文介面會在按鈕上標「not translated yet」，並沿用中文的關鍵字和附加字。

### 英文關鍵字的比對規則

- 不分大小寫
- 要是**完整的單字**才算：`cat` 不會在 category 裡被算到，`dog` 不會在 hotdog 裡被算到
- 字尾可以多一個 s 或 es：`vaccine` 也會算到 vaccines。但 puppy → puppies、allergy → allergies 這種變化要另外列
- 要排除的片語寫在 `stopwords`，例如 `"hot dog"`

### 新增一種語言（例如日文）

1. `languages.json` 加一筆：`{"code": "ja", "label": "日本語", "googleHl": "ja", "googleGl": "tw", "braveLang": "jp", "braveCountry": "tw"}`
2. 新增 `profiles.ja.json`（格式和 `profiles.en.json` 一樣）
3. 複製 `static/i18n/en.json` 成 `ja.json` 並翻譯

不用改任何 Java 程式。

### 測試

```bash
./mvnw test
```

會檢查關鍵字比對規則，以及每個身份都有英文翻譯、英文的搜尋附加字裡沒有中文。

---

## 11. 連結樹（連結分數 L）

「Goo狗 評分公式」會幫每筆結果建一棵**連結樹**，用來算連結分數 L（提案第 2 節第三點）。
搜尋結果下方點「連結樹」就能展開來看。

**怎麼建樹**（`crawler/LinkTreeBuilder.java`）

1. 根節點是搜尋結果的網頁本身（第 0 層）
2. 用 **BFS** 一層一層展開：**Queue** 放等著展開的網頁，**HashSet visited** 記錄看過的網址，連回首頁或互相連結也不會重複
3. 只收**同網站**的網頁連結（圖片、PDF 等檔案跳過）
4. 第 1 層的網頁會下載，用來找第 2 層；第 2 層只看連結文字，不下載
5. 連結文字或網址裡有身份的正權重關鍵字，就算「相關連結」

**公式**

```
L = L_max × （相關連結的 1/d 總和）÷（所有連結的 1/d 總和）
```

d 是連結在第幾層，第 1 層權重 1、第 2 層權重 1/2。L 一定介於 0 到 L_max。

**樹的節點裡有什麼**（`crawler/LinkNode.java`）：網址、連結文字、層數、有沒有相關、對到哪些關鍵字；有下載的網頁還會記錄每個關鍵字出現幾次。

**調整速度與準確度**（`application.properties`）

| 設定 | 預設 | 意思 |
|---|---|---|
| `scoring.tree.max-depth` | 2 | 最多展開幾層 |
| `scoring.tree.max-links-per-page` | 30 | 每頁最多記錄幾個連結 |
| `scoring.tree.expand-per-page` | 3 | 每頁最多下載幾個子網頁去找下一層，**搜尋太慢就調小** |
| `scoring.tree.cache-size` | 256 | 最多記住幾棵樹（LRU 快取，超過就丟掉最久沒用的） |

測試在 `src/test/java/.../crawler/LinkTreeBuilderTest.java`，用一個假的小網站驗證樹的形狀和 L 的手算結果（2.5 ÷ 6.5）。

---

## 12. 關鍵字比對（KeywordTrie）

計算「每個關鍵字在網頁裡出現幾次」時，用的是**字典樹（Trie）**做最長匹配（提案第 3 節 KeywordTrie）。

**Trie 長什麼樣子**（`scoring/KeywordTrie.java`）：每個節點是一個字，從根往下的一條路徑就是一個詞。加入「狗」「狗狗」「熱狗」後：

```
(根)
 ├─ 狗 ★          ★ = 走到這裡剛好是一個完整的詞
 │   └─ 狗 ★
 └─ 熱
     └─ 狗 ★
```

**怎麼比對**（`scoring/KeywordMatcher.java`）

1. 把身份的關鍵字和排除詞全部放進 Trie（不分大小寫）
2. 從內文第一個字開始，沿著 Trie 往下走，走不下去就停；途中最後遇到的 ★ 就是最長的詞
3. 算一次這個詞，跳到詞的後面繼續；沒有詞就往後移一個字

所以「黃金獵犬」只算一次「黃金獵犬」，不會再拆出「犬」；「熱狗」在排除詞裡，就不會被算成「狗」。
英文詞另外檢查是不是完整的單字（`cat` 不會在 category 裡被算到），規則見第 10 節。

**為什麼用 Trie**：以前每個位置都要把每種長度切成字串、一個一個查 HashMap；Trie 每個位置只要往下走一次。
用 411 個關鍵字、約 117 萬字的內文測試，結果完全相同，時間從約 1.6 秒降到約 0.05 秒。

---

## 13. 評分規則（提案第 2 節）

「Goo狗 評分公式」除了 D + Q + L，還照提案加上這四條規則：

**1. 自動補「狗」**（`service/QueryExpander.java`）

身份的搜尋附加字（例如「狗 領養」）裡的通用狗字（狗、狗狗、犬、dog、dogs）會依查詢調整：

| 情況 | 例子（寵物主人，附加字「狗 飼養」） |
|---|---|
| 查詢已經有狗狗相關詞 → 不再補狗 | 柴犬 掉毛 → `柴犬 掉毛 飼養` |
| 查詢沒有狗狗相關詞 → 加引號再補狗 | 貓 → `"貓" 狗 飼養` |
| 字典裡有更精確的主題詞 → 改補該詞 | 美容 → `"美容" 寵物美容 飼養` |

「狗狗相關詞」= 寵物主人身份裡權重 ≥ 2 的詞（一般稱呼、犬種）＋通用狗字，固定用這份字典，不跟著選的身份變（不然健康身份裡權重 2 的「嘔吐」會被誤當成狗字）。
有 OR、NOT、引號的查詢不會被加引號，避免破壞使用者寫的語法。設定在 `application.properties` 的 `search.auto-dog-words`、`search.dog-dictionary-profile`。

**2. 查詢詞必須出現**（`MyScorer.accept`）

每個查詢詞（OR 群組至少一個詞）都要出現在標題或內文，否則排除。自動補上的字和身份附加字不算查詢詞，也不計入 Q。

**3. 查詢詞優先**（`MyScorer.dictionary`）

負權重關鍵字和查詢詞重疊時，這次不扣分：搜尋「貓」時，貓咪、貓砂、貓糧權重視為 0。NOT 排除的詞照樣扣分。

**4. 同分規則**（`SearchService.rankingOrder`）

分數高的先；同分時，查詢詞出現在標題的先；再同分就比搜尋引擎的原始名次。

---

## 14. 內文擷取與 LRU 快取

`crawler/HtmlKeywordExtractor.java` 負責下載網頁，取出標題、**主要內文**和連結（提案第 2 節「計算原則」1、2 點）。

**去掉非主要內容**：計算總字數 T 和關鍵字次數之前，先移除：

- 看不到的東西：script、style、iframe、svg…
- 選單、頁首、頁尾、側欄、表單：`<nav>`、`<footer>`、`<aside>`、`<form>`，以及文章外面的 `<header>`
- class 或 id 裡有 ad、ads、sponsor、banner、menu、nav、sidebar、footer、cookie、popup、share、social 等**完整的字**的區塊（`top-ad` 會刪，`headline`、`load-more` 不會）

網頁有 `<main>` 或 `<article>` 而且超過 200 字，就只取那一塊。包著 `<main>`/`<article>` 的區塊一定不刪，文章裡的 `<header>`（文章標題）也保留。
**連結還是從整個網頁取**，選單裡的連結照樣算進連結樹。

**LRU 快取**（`LinkedHashMap`，存取順序）

- 同一個網址只下載一次；好幾個地方同時要同一個網址，也只下載一次
- 最多記住 `crawler.cache-size` 個網頁（預設 512），超過就丟掉最久沒用的
- 下載失敗的網頁不放進快取，只暫時記住 `crawler.failure-retry-seconds` 秒（預設 60），避免同一次搜尋裡重複等逾時，時間到會重試

測試在 `HtmlKeywordExtractorTest.java`，用真的 HTML 驗證去選單、頁尾、廣告的結果，以及 LRU 丟掉的順序。

---

## 15. 圖片模式

搜尋框下方有「**網頁 / 圖片**」兩個分頁（像 Google）。切到「圖片」就會搜 Google 圖片，結果是一格一格的縮圖；**點一張**會開預覽視窗：

- 大圖（先顯示縮圖，原圖載好再換上；原圖載不進來會提示，因為有些網站不讓外部引用圖片）
- 標題、來源網站、圖片尺寸
- 「前往網頁」（圖片所在的頁面）、「檢視原圖」兩個連結
- 左右箭頭或鍵盤 ← → 切換上一張／下一張，`Esc` 或點旁邊的黑色區域關閉

目前在哪個分頁會記在網址 `?mode=images`；切換分頁、身份、語言時，搜尋框有字就會用新的設定重新搜尋。

**需要 `SERPAPI_KEY`**（用 SerpApi 的 `google_images`，和網頁搜尋同一把 key，**每搜一次圖片也用掉 1 次額度**）。沒設定 key 時，圖片分頁會顯示「圖片搜尋需要 SERPAPI_KEY」，網頁搜尋不受影響。

**怎麼運作**

1. 查詢字串的處理和網頁搜尋**一樣**：加上身份的附加字、自動補「狗」（第 13 節）。例如「寵物主人」身份搜「柴犬」，實際送出的是 `柴犬 狗 飼養`，網頁上方會顯示這行
2. `provider/SerpApiImageProvider.java` 呼叫 SerpApi，帶上語言的 `hl`、`gl`（和網頁搜尋一樣設定在 `languages.json`），把結果轉成 `ImageResult`（縮圖、原圖、標題、來源網站、所在網頁、尺寸）
3. **不重新排序、不計分**：圖片沒有內文可以算，所以照 Google 圖片的順序顯示，「計分算法」選單在圖片分頁會隱藏

**API**：`GET /api/images?q=關鍵字&profile=身份id&lang=語言` → `{"results": [{"title", "thumbnail", "original", "pageUrl", "source", "width", "height", "rank"}, ...], "searchedQuery": "...", ...}`。沒有 key 回 503、搜尋失敗回 502，內容都是 `{"error": "原因"}`。

**設定**（`application.properties`）：`search.image-results`，最多顯示幾張圖片（預設 40）。

**一般的網頁結果**：如果 SerpApi 的結果本來就附了縮圖，網頁分頁會在右邊顯示小縮圖；沒附就跟以前一樣。這不會多呼叫任何 API。

測試在 `SerpApiImageProviderTest.java`，用假的 SerpApi JSON 驗證欄位對應、缺欄位的處理、數量上限和「沒有結果不算錯誤」。
