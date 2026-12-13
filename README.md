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
16. [結果統計、相關搜尋（Stage 4）、和 LLM 比較（Stage 6）](#16-結果統計相關搜尋stage-4和-llm-比較stage-6)
17. [老師的三點要求：外部搜尋引擎、Sublink、多語言輸入](#17-老師的三點要求外部搜尋引擎sublink多語言輸入)
18. [速度、快取與 API key 保護](#18-速度快取與-api-key-保護)
19. [和 Gemini 自動比較（Stage 6）](#19-和-gemini-自動比較stage-6)
20. [放上網路（Stage 5）：Docker、Render、次數限制](#20-放上網路stage-5dockerrender次數限制)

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
│   ├── RelatedKeywordMiner.java         相關關鍵字（第 16 節）
│   ├── RelatedSearchCleaner.java        整理相關搜尋（第 16 節）
│   ├── LlmPromptBuilder.java            和 LLM 比較的提示詞（第 16 節）
│   ├── LlmCompareService.java           和 LLM 自動比較（第 19 節）
│   ├── RateLimitService.java            搜尋次數限制（第 20 節）
│   └── ImageSearchService.java          圖片搜尋流程（第 15 節）
├── provider/                          ★ 搜尋來源
│   ├── SearchProvider.java              接口（所有來源都要實作它）
│   ├── SerpApiGoogleProvider.java       Google（透過 SerpApi，含相關搜尋）
│   ├── ProviderResponse.java            一次搜尋的結果 + 相關搜尋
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
│   ├── LinkTree.java、LinkNode.java     連結樹的資料結構
│   └── UrlChecker.java                  LLM 給的網址打不開時查原因（第 19 節）
├── llm/                               和 LLM 比較：Gemini、OpenAI 相容 API（第 19 節）
├── util/                              小工具：Parallel、TtlCache、Secrets（第 18 節）、Json（第 19 節）、RateLimiter（第 20 節）
├── profile/                           身份（Profile、ProfileGroup、ProfileRegistry、ProfileLocalizer）
├── language/                          語言（Language、LanguageRegistry）
└── model/                             資料格式（SearchResult、SearchResponse、PageStats、RelatedKeyword、ScorerInfo、ImageResult、ImageResponse）

src/main/resources/
├── application.properties             設定檔
├── application-cloud.properties       放在雲端主機時的設定（第 20 節）
├── profiles.json、profiles.en.json    身份和關鍵字權重（中文／英文）
├── profiles.th.json、profiles.ru.json 泰文／俄文的身份關鍵字（第 17 節）
├── languages.json                     支援的語言（介面語言 + 只用來搜尋的語言）
└── static/                            網頁
    ├── index.html
    ├── js/app.js
    ├── css/style.css
    └── i18n/zh-TW.json、en.json         網頁上的文字

src/test/java/com/example/dsfinal/     單元測試（crawler、profile、scoring、service、llm、util）

Dockerfile、.dockerignore              放上網路用（第 20 節）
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
| `my` | Goo狗 評分公式（預設） | **Score = D + Q + L + S**，並排除不符合查詢的結果（見下） |
| `default` | 簡單計分 | 標題出現查詢詞一次 +3、摘要出現一次 +1；只看標題和摘要，不看身份 |
| `Weight` | 只算權重 | 只算密度分數 D（身份關鍵字的權重），沒有 Q、L，也不排除結果 |
| `Empty` | 不計分 | 每筆都是 0 分，所以排序只剩同分規則（查詢詞在標題的先，再比搜尋引擎的原始名次） |

> id 要和程式裡 `@Component("名字")` 完全一樣，**大小寫也要一樣**，所以是 `Weight`、`Empty`（開頭大寫），不是 `weight`、`empty`。

**`my`（MyScorer）的公式**

- **D 密度分數**：身份字典的每個關鍵字，`出現次數 × 權重 ÷ 內文字數 × 100`，每個關鍵字最多加或扣 `scoring.c` 分，再全部加起來。內文字數至少算 `scoring.t-min`（避免短網頁分數暴衝）。查詢裡用 `-詞` 排除的詞，權重是 `scoring.not-weight`。
- **Q 查詢分數**：每個查詢詞，出現在標題 +2、出現在內文 +1，全部平均；有 2 個以上的詞而且全部出現，再 +1。
- **L 連結分數**：`L_max × 相關連結 ÷ 所有連結`（連結越深權重越小），見第 11 節。
- **S 子網頁分數**：有下載的子網頁（sublink）各自算 D，取加權平均再乘 `scoring.sublink-weight`（β，預設 0.5），見第 11、17 節。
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
- 俄文、希臘文詞尾可以多 0～3 個字母（格變化），所以俄文關鍵字寫**詞幹**，例如 `собак` 會算到 собака、собаки、собаками
- 中文、日文、韓文、泰文、阿拉伯文沒有單字邊界，連續出現就算；誤判用 `stopwords` 擋，例如泰文 `หมาย`（意思）擋掉 `หมา`（狗）

### 新增一種語言（例如日文）

1. `languages.json` 加一筆：`{"code": "ja", "label": "日本語", "googleHl": "ja", "googleGl": "tw", "braveLang": "jp", "braveCountry": "tw", "dogWords": ["犬", "子犬"]}`
2. 新增 `profiles.ja.json`（格式和 `profiles.en.json` 一樣）
3. 複製 `static/i18n/en.json` 成 `ja.json` 並翻譯

不用改任何 Java 程式。

**只要「輸入這個語言能搜尋」、不需要介面翻譯**：第 1 步加 `"ui": false` 就好，第 2、3 步可以省略（見第 17 節）。目前日文、韓文、越南文、西班牙文、法文、德文、阿拉伯文、印地文就是這樣設定的。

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
4. 第 1 層的網頁會下載（**相關連結優先**，每頁最多 `expand-per-page` 個），內文關鍵字算進子網頁分數 S，也用來找第 2 層；第 2 層只看連結文字，不下載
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
| `scoring.tree.expand-per-page` | 3 | 每頁最多下載幾個子網頁（相關的優先）計分並找下一層，**搜尋太慢就調小** |
| `scoring.sublink-weight` | 0.5 | 子網頁分數 S 的比重 β；設 0 就不算子網頁內容 |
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
有 OR、NOT、引號的查詢不會被加引號，避免破壞使用者寫的語法。
加了引號搜尋引擎反而 0 筆時（實測「壁蝨 預防」→「"壁蝨" "預防" 狗 飼養」0 筆，不加引號 8 筆），會自動拿掉引號再搜一次（`SearchService.search`；有來源失敗時不重試，免得多用額度）。設定在 `application.properties` 的 `search.auto-dog-words`、`search.dog-dictionary-profile`。

**2. 查詢詞必須出現**（`MyScorer.accept`）

每個查詢詞（OR 群組至少一個詞）都要出現在標題或內文，否則排除。自動補上的字和身份附加字不算查詢詞，也不計入 Q。

為了不誤刪相關的網頁，「出現」有幾種寬鬆的情況（`SearchQuery.groupIn`、`requiredGroups`）：

| 情況 | 以前 | 現在 |
|---|---|---|
| 中文、日文整句沒空格，例如「柴犬洗澡用品」 | 網頁要一字不差出現整句 → 實測 **0 筆** | 看**涵蓋率**：每兩個相鄰的字一組（bigram：柴犬、犬洗、洗澡、澡用、用品），出現的組涵蓋的字 ≥ 60% 就算。網頁有「柴犬」「洗澡」→ 4／6 = 67% ✓；只有「柴犬」→ 33% ✗ |
| 疑問詞、語助詞：「柴犬 怎麼 洗澡」「柴犬為什麼會掉毛」 | 網頁也要有「怎麼」「為什麼」 → 常被誤刪 | 單獨打的疑問詞不必出現；整句裡的疑問詞不算進涵蓋率（只看 柴犬、會、掉毛）。清單在 `SearchQuery.FUNCTION_WORDS`（中、日、泰） |
| 泰文整句，例如「วิธีเลี้ยงสุนัข」 | 同上 | 泰文字母會組成音節，兩兩一組沒意義，改用 Java 內建的泰文字典切詞（วิธี｜เลี้ยง｜สุนัข）再算涵蓋率 |
| 同義詞：查「掉毛」，網頁寫「換毛」；查「馬爾濟斯」，網頁寫「马尔济斯」；查「米格魯」，網頁寫「比格犬」 | 排除 | `src/main/resources/synonyms.txt` 一行一組，同一行的詞當成一樣（品種的台灣／中國叫法、常見同義說法、用品、簡體字），組員可以自己加 |
| 網站擋程式、逾時，下載不到內文 | 只能用 Google 的短摘要判斷 → 常被誤刪 | **不排除**：Google 本來就是用這個查詢找到它的；內容少，計分時分數自然比較低 |

2 個字的詞（例如「柴犬」）還是要完整出現；英文、俄文等用空白分詞的語言照舊（加上詞幹）。
同一段內文會被很多個同義說法比對，重複的片段只查一次（`HashMap` 記住結果），免費主機上也不會變慢。

被排除的結果不會默默消失：結果最下面有一行「另外有 N 筆搜尋引擎給的結果被排除」，點開可以看到每筆的原本名次和缺了哪個詞（`/api/search` 回傳的 `candidates`、`excluded`），方便檢查有沒有誤刪。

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
3. **用我們的算法重新排序**（`scoring/ImageRanker.java`）：圖片沒有內文，下載 40 個網頁在免費主機上太慢，所以只看標題和來源網站：

   | 分數 | 怎麼算 |
   |---|---|
   | K 身份關鍵字 | 和網頁搜尋同一份字典（含負權重），標題裡每個詞 權重 × 次數（最多算 2 次）；和查詢詞重疊的負權重不算 |
   | Q 查詢詞 | 標題有出現的查詢詞個數 × 2（規則和網頁搜尋一樣，含同義詞、整句涵蓋率） |
   | R Google 底分 | 3 × (n − 名次 + 1) ÷ n：標題資訊少時大致維持 Google 的順序 |
   | P 商品圖 | 想買東西（「飼料選購」身份，或查詢有「買、價格、推薦」等字）+2，否則 −2 |

   同分照 Google 名次。每張圖左下角顯示 **G#名次**（Google 原本第幾名）和 **↑↓**（在我們的排序裡上升／下降幾名），滑鼠移上去或點開預覽可以看分數。上方可以切換「**Goo狗 / Google 原順序**」直接比較
4. **商品圖不刪、只標示**（`SerpApiImageProvider.isProduct`）：Google 標成商品（`is_product`、`tag`），或來自購物網站（蝦皮、momo、PChome、Amazon、Chewy…），左上角顯示 🛒。想買東西的人就是要找商品，所以只調整順序，上方可以切換「全部 / 只看商品 / 不含商品」
5. 搜尋框右邊的 **▣** 直接切到圖片分頁；**🎙** 用瀏覽器內建的語音辨識輸入（Chrome、Edge、Safari 支援，不支援的瀏覽器不顯示），說完直接搜尋

**API**：`GET /api/images?q=關鍵字&profile=身份id&lang=語言` → `{"results": [{"title", "thumbnail", "original", "pageUrl", "source", "width", "height", "rank", "product", "score"}, ...]（照我們的分數排序，rank 是 Google 原本的名次）, "searchedQuery": "...", ...}`。沒有 key 回 503、搜尋失敗回 502，內容都是 `{"error": "原因"}`。

**設定**（`application.properties`）：`search.image-results`，最多顯示幾張圖片（預設 40）。

**一般的網頁結果**：如果 SerpApi 的結果本來就附了縮圖，網頁分頁會在右邊顯示小縮圖；沒附就跟以前一樣。這不會多呼叫任何 API。

測試在 `SerpApiImageProviderTest.java`，用假的 SerpApi JSON 驗證欄位對應、缺欄位的處理、數量上限和「沒有結果不算錯誤」。

---

## 16. 結果統計、相關搜尋（Stage 4）、和 LLM 比較（Stage 6）

### 每筆結果的統計

每筆結果的分數下方多一行：`字數 2,384 · 身份關鍵字出現 57 次（每百字 2.4 次）`（提案畫面示意的統計列）。

- **字數**：和 MyScorer 算 T 的方法一樣（中文以字計、英文以單字計）
- **身份關鍵字次數**：目前身份裡**正權重**的關鍵字出現的總次數，用 Trie 最長匹配（「熱狗」不算「狗」）
- 網頁下載失敗時只能統計摘要，後面會註明「（網頁無法下載，只統計摘要）」
- 計分時網頁已經下載在 LRU 快取裡，**不會多下載**。程式在 `SearchService.pageStats`，結果放在 `SearchResult.stats`

### 相關搜尋、相關關鍵字（Stage 4：語意分析）

搜尋結果上方會出現相關搜尋、相關關鍵字兩排按鈕，和「其他人也問了」（Google 沒給就不顯示）：

| | 來源 | 按下去搜尋 |
|---|---|---|
| **相關搜尋** | Google 頁面最下方的「相關搜尋」（SerpApi 的 `related_searches`，同一次 API 呼叫，**不多花額度**） | 那個查詢 |
| **相關關鍵字** | 從排序後**前 5 名**網頁的內文挖出來（`RelatedKeywordMiner`） | 原本的查詢 + 這個詞，例如「柴犬 散步」 |
| **其他人也問了** | Google 的「其他人也問了」（SerpApi 的 `related_questions`，同一次 API 呼叫，**不多花額度**）。有附回答的點開可以看 Google 的簡短回答和出處；中文查詢通常只給問題，就直接顯示成按鈕 | 那個問題 |

**相關關鍵字怎麼挑**（滑鼠移到按鈕上會顯示數字）：

1. 每個網頁用 `KeywordMatcher`（Trie 最長匹配）數身份關鍵字
2. 用 `HashMap` 累計每個詞出現在**幾個網頁**（文件頻率 df）和總次數
3. 去掉負權重詞、排除詞、和查詢詞重疊的詞（搜「柴犬」不會建議「柴犬」）、通用狗字（狗、dog）
4. 至少要出現在 2 個網頁（只有 1 個網頁提到可能是巧合）
5. 用大小為 k 的 **min-heap（`PriorityQueue`）** 取前 k 名：df 多的先 → 權重高的先 → 總次數多的先。堆頂是目前最差的一個，新的詞比它好就換掉，時間 O(n log k)

**相關搜尋的整理**（`RelatedSearchCleaner`）：我們送出的查詢有身份附加字（例如「柴犬 狗 飼養」），Google 回的相關搜尋也常帶著這些字；點下去時又會再加一次，所以先把「我們加的、使用者沒輸入的」詞拿掉，再去掉空的、重複的、和原查詢一樣的。

目前只有 SerpApi 提供相關搜尋；Brave、Tavily 只有相關關鍵字。其他來源要提供的話，覆寫 `SearchProvider.searchWithRelated`，回傳 `ProviderResponse(結果, 相關搜尋)`。

**設定**（`application.properties`，不寫就用預設值）：

```properties
# 從前幾名網頁挖相關關鍵字
search.related.pages=5
# 至少出現在幾個網頁
search.related.min-pages=2
# 相關搜尋、相關關鍵字各最多幾個
search.related.limit=8
```

### 和 LLM 比較（Stage 6）

網頁搜尋完，結果上方有兩個按鈕：

- **複製 LLM 提示詞**：產生一段提示詞（`LlmPromptBuilder`），內容有查詢、身份名稱和說明、這個身份權重最高的 12 個關鍵字（含權重）、要避開的主題，並要求 LLM 用「`名次. 標題 | 網址 | 理由`」的格式列出 10 個網頁、**不要編造網址**。網站語言是中文就用中文模板，其他用英文
- **複製本站前 10 名**：用同樣的格式（`名次. 標題 | 網址 | score`）複製我們的結果，方便逐筆對照

這兩個按鈕**不會呼叫任何 LLM，也不花 API 額度**；瀏覽器不允許自動複製時，會顯示文字框讓你按 Ctrl+C。

**建議的比較方式**（期末報告用）：

1. 選 10 個左右的查詢，涵蓋不同身份（例如「柴犬 掉毛」寵物主人、「狗 嘔吐」狗狗健康、「領養 台北」寵物領養）
2. 每個查詢：按「複製 LLM 提示詞」貼到 ChatGPT、Claude、Gemini，再按「複製本站前 10 名」
3. 每個查詢記錄：
   - **重疊數**：兩邊前 10 名有幾個網址相同（同網站不同頁算不同）
   - **有效網址比例**：LLM 給的網址實際點開有幾個打得開（LLM 可能編造網址，我們的結果一定是真的網頁）
   - **狗狗相關**：兩邊各有幾筆真的和狗、和這個身份有關
   - **時效**：LLM 有資料截止日期，搜尋引擎是即時的
4. 做成表格放進報告，最後整理兩邊各自的優缺點

**API**：`GET /api/llm-prompt?q=關鍵字&profile=身份id&lang=語言` → `{"prompt": "...", "profile": "...", "language": "..."}`；`q` 是空的回 400。

### 測試

| 測試檔 | 驗證 |
|---|---|
| `PageStatsTest` | 字數、正權重關鍵字次數，排除詞和負權重不算 |
| `RelatedKeywordMinerTest` | df 排序、去掉查詢詞／通用狗字／負權重／排除詞／NOT 詞、top-k |
| `RelatedSearchCleanerTest` | 拿掉我們加的字、保留使用者自己輸入的、去重複、數量上限 |
| `SerpApiGoogleProviderTest` | 用假的 SerpApi JSON 驗證結果和 `related_searches` 的解析 |
| `LlmPromptBuilderTest` | 中英文模板、關鍵字照權重排序、數量上限 |

---

## 17. 老師的三點要求：外部搜尋引擎、Sublink、多語言輸入

### 1. 呼叫外部搜尋引擎，不預先固定網站

**本專案沒有任何預設的網站清單**，也沒有用 `site:` 限制網域：

- 每次搜尋都即時呼叫外部搜尋引擎：SerpApi（Google）、Brave、Tavily（`provider/` 套件，有設定 key 的都會同時呼叫）
- 候選網頁**全部來自搜尋引擎當下的結果**，再由我們下載網頁、計分、重新排序（`SearchService.searchAllProviders` → `scoreAndFilter`）
- 身份只會在查詢後面補幾個字（例如「狗 飼養」），用來縮小主題，不會指定網站
- 沒有設定任何 API key 時，搜尋會直接回報錯誤，不會退回用固定網站

### 2. Sublink（子網頁）

每筆結果都會建一棵連結樹（第 11 節），**子網頁的內容也算分**：

1. 從結果網頁上的同網站連結中挑子網頁下載：**連結文字或網址含身份關鍵字的優先**（例如「柴犬飼養」排在「關於我們」「隱私權政策」前面），每頁最多 `scoring.tree.expand-per-page` 個
2. 每個下載到的子網頁 v，用和 D 同一個公式算自己的密度分數 D(v)
3. 子網頁分數

```
S = β × Σᵥ ( D(v) ÷ d ) ÷ Σᵥ ( 1 ÷ d )        （d = 子網頁在第幾層，β = scoring.sublink-weight，預設 0.5）
```

   也就是子網頁 D 的加權平均乘上 β：**子網頁越多不會無限加分**，也不會蓋過網頁本身的 D

4. 總分 **Score = D + Q + L + S**
   - L 看「有多少子連結和主題相關」（連結文字）
   - S 看「子網頁內文實際講了多少主題」（內文關鍵字）

連結樹展開後，每個有下載的子網頁旁邊會列出它的關鍵字次數；摘要列會顯示「下載 N 個子網頁計分」。
子網頁本來就會下載（用來找第 2 層），所以 **S 不會多下載任何網頁**。

### 3. 輸入中文、英文、泰文、俄文等都能搜尋

以前不管輸入什麼語言，都用介面語言搜尋：輸入泰文 `อาหาร` 會送出 `"อาหาร" 狗 飼養`、Google 用中文介面搜，結果很差。現在**看查詢本身是什麼語言**：

**① 偵測查詢語言**（`language/QueryLanguageDetector.java`）：看 Unicode 文字系統

| 輸入 | 判斷 | 輸入 | 判斷 |
|---|---|---|---|
| 漢字 | 中文 zh-TW | 泰文字母 | 泰文 th |
| 有平假名／片假名 | 日文 ja | 西里爾字母 | 俄文 ru |
| 韓文 | 韓文 ko | 阿拉伯字母 | 阿拉伯文 ar |
| 天城文 | 印地文 hi | 只有拉丁字母 | 看特殊字母（đ ơ → 越南文、ß ü → 德文、ñ → 西班牙文、ç è → 法文）或查詢裡的「狗」（perro → 西班牙文、chien → 法文），都沒有就是英文 |

混合查詢取「拉丁字母以外最多的那種」，所以「柴犬 DIY」還是中文、`ร้านอาหาร pet friendly` 還是泰文。偵測到 `languages.json` 沒有的語言（例如希臘文）就用英文；只有數字、符號就用介面語言。

**② 用那個語言搜尋**：Google 的 `hl`、Brave 的 `search_lang` 換成那個語言（`languages.json`），圖片分頁也一樣。

**③ 補那個語言的「狗」和身份關鍵字**

| 輸入（身份：寵物主人） | 實際送出 |
|---|---|
| `柴犬` | `柴犬 飼養` |
| `shiba inu` | `shiba inu care` |
| `อาหาร`（泰文：食物） | `"อาหาร" อาหารสุนัข การเลี้ยง` |
| `корм для собаки`（俄文：狗飼料） | `корм для собаки уход` |
| `しつけ`（日文：教養） | `"しつけ" 犬` |
| `comida para perro`（西班牙文） | `comida para perro` |

- **泰文、俄文**有完整的身份翻譯（`profiles.th.json`、`profiles.ru.json`）：搜尋附加字和關鍵字都是該語言
- **其他語言**（`languages.json` 裡 `"ui": false` 的日、韓、越、西、法、德、阿、印）沒有身份翻譯：關鍵字借用英文翻譯，再加上該語言的 `dogWords`（權重 2），搜尋附加字只補該語言的「狗」，**不會把中文補在外文查詢後面**
- 狀態列會顯示「（偵測到查詢語言：ไทย）」

**④ 比對和字數也支援其他語言**（`KeywordMatcher`、`SearchQuery`）

- 字數 T：泰文沒有空白，用 Java 內建的 `BreakIterator`（字典切詞）切成單字再數；俄文、韓文等以單字計
- 俄文有格變化：關鍵字寫詞幹，詞尾可多 0～3 個字母（`собак` → собака、собаки、собаками），但 `кот`（貓）不會算到 который（哪一個）
- 「查詢詞必須出現」也接受詞幹：查 `собака` 時內文只有 `собак` 也算、查 `puppy` 時 `puppies` 也算
- 泰文用排除詞擋誤判：`หมาย`（意思，例如 ความหมาย、กฎหมาย）不會被算成 `หมา`（狗）

**設定**：`search.detect-query-language=true`（預設）。設成 `false` 就回到舊行為：一律用介面語言搜尋。

**介面語言選單沒有變**：還是繁體中文、English（`/api/languages` 只列 `"ui"` 不是 `false` 的語言）。要讓泰文也有介面，照第 10 節「新增一種語言」加 `static/i18n/th.json` 並把 `"ui": false` 拿掉即可。

### 測試

| 測試檔 | 驗證 |
|---|---|
| `SublinkScoreTest` | S 的加權平均、負權重子網頁扣分、查詢詞優先、沒有子網頁時 S = 0 |
| `LinkTreeBuilderTest` | 相關子連結優先下載、子網頁記錄關鍵字次數和字數 |
| `QueryLanguageDetectorTest` | 各種文字系統、混合查詢、拉丁語言的特殊字母和「狗」、未知語言退回英文 |
| `MultilingualQueryTest` | 用真的 json 設定：中英泰俄日韓西越的查詢各送出什麼，外文查詢不會被補中文；泰文、俄文每個身份都有翻譯 |
| `KeywordMatcherTest` | 俄文詞尾、泰文排除詞、越南文和西班牙文整個單字、各語言字數 |
| `SearchQueryStemTest` | 詞幹比對（俄文、英文），中文和泰文不做詞幹 |

---

## 18. 速度、快取與 API key 保護

### 速度：下載網頁改用 virtual threads（`util/Parallel.java`）

以前用 `parallelStream` 同時下載網頁，但它用的是 Java 共用的執行緒池，執行緒數 = CPU 核心數 − 1。下載網頁幾乎都在**等網路**，核心少的電腦只能一個一個等。

現在改用 **Java 21 的 virtual threads**：每個下載一個很輕量的執行緒，等網路時不佔 CPU 核心，所以不管電腦幾核都能同時等。

模擬測試（3 個來源 30 筆結果、每筆再下載 3 個子網頁、每個網頁 0.8 秒）：

| 電腦 | 以前 | 現在 |
|---|---|---|
| 1～2 核（免費雲端主機） | 48 秒 | **2.6 秒** |
| 8 核筆電 | 13 秒 | **2.6 秒** |

同時下載最多 `crawler.max-concurrent-downloads` 個（預設 64，用 `Semaphore` 控制），避免一次對外開太多連線。

### 搜尋結果快取（`util/TtlCache.java`）

同一個查詢 30 分鐘內再搜一次（換計分算法、重按搜尋、Demo 彩排），**不再呼叫搜尋 API**，直接用上次的結果：省 SerpApi 額度，也幾乎不用等。圖片搜尋也一樣。

- 做法：`LinkedHashMap` 存取順序做 LRU（最多 `search.cache-size` 個查詢），每筆記住放進來的時間，超過 `search.cache-minutes` 分鐘就當作不存在
- 搜尋失敗不放進快取，下次會重試
- 想每次都重新搜尋：`search.cache-minutes=0`

### API key 保護（`util/Secrets.java`）

SerpApi 的 key 放在網址裡送出（`...&api_key=xxx`）。連線逾時或失敗時，Java 的錯誤訊息會帶著整個網址；以前網頁搜尋會把這段訊息直接顯示在「部分來源失敗」，key 就可能出現在畫面上。

現在所有顯示給瀏覽器的錯誤訊息都會先遮掉：`api_key=***`（網址參數和 JSON 欄位都會遮）。

### 其他

- 查詢最多 200 個字，太長直接回 400
- `server.port=${PORT:8080}`：雲端主機（Stage 5）用環境變數 PORT 指定 port，自己電腦上還是 8080

### 設定（`application.properties`）

| 設定 | 預設 | 意思 |
|---|---|---|
| `search.cache-minutes` | 30 | 同一個查詢幾分鐘內用快取（0 = 不快取） |
| `search.cache-size` | 200 | 最多記住幾個查詢 |
| `crawler.max-concurrent-downloads` | 64 | 同時最多下載幾個網頁 |

### 測試

| 測試檔 | 驗證 |
|---|---|
| `SearchFlowTest` | 整個搜尋流程：3 個假來源合併重複網址、一個來源失敗時其他照常且 key 被遮掉、內容少的排最後、44 個網頁同時下載在 3 秒內、同一個查詢第二次不再呼叫 API |
| `ParallelTest` | 50 件各等 200ms 的工作 2 秒內做完（不管幾核）、順序不變、例外會傳出來 |
| `TtlCacheTest` | 30 分鐘過期、LRU 丟掉最久沒用的、0 分鐘不快取 |
| `SecretsTest` | 網址和 JSON 裡的 key 被遮掉，一般文字不受影響 |
| `HtmlKeywordExtractorTest` | 同時下載數量上限 |

---

## 19. 和 Gemini 自動比較（Stage 6）

搜尋完按「**和 Gemini 自動比較**」（有設定其他 LLM 的話也會有它的按鈕）：程式把同一段提示詞（和「複製 LLM 提示詞」一樣，見第 16 節）送給 Gemini，拆出它列的網頁，**實際下載每個網址**，再和本站前 10 名並排比較。

### 設定（只要做一次）

1. 到 https://aistudio.google.com 用 Google 帳號登入 → **Get API key** → **Create API key**（免費方案，不用綁卡）
2. 在 `.env` 加一行：`GEMINI_API_KEY=你的key`（**不要 commit、不要貼到聊天室**）
3. 重新啟動程式。沒有設定 key 的話，按鈕不會出現

### 再加一個 LLM：OpenAI 相容 API（選用）

很多服務都用和 OpenAI 一樣的 API 格式，所以同一份程式（`llm/OpenAiCompatibleClient.java`）換設定就能接。在 `.env` 加四行，重新啟動就會多一個「和 ○○ 自動比較」按鈕：

```properties
OPENAI_COMPAT_API_KEY=你的key
OPENAI_COMPAT_BASE_URL=https://openrouter.ai/api/v1
OPENAI_COMPAT_MODEL=從 https://openrouter.ai/models 複製結尾是 :free 的模型 ID
OPENAI_COMPAT_NAME=OpenRouter
```

| 服務 | `OPENAI_COMPAT_BASE_URL` | key 在哪裡申請 | 費用 |
|---|---|---|---|
| OpenRouter（推薦） | `https://openrouter.ai/api/v1` | https://openrouter.ai/keys | 不用綁卡；模型名稱結尾是 `:free` 的不用錢（免費模型每天約 50 次，會變動，到 https://openrouter.ai/models 搜尋 free 複製模型 ID） |
| Groq | `https://api.groq.com/openai/v1` | https://console.groq.com/keys | 有免費方案，不用綁卡；但新帳號可能被擋（`signup_blocked`） |
| ~~GitHub Models~~ | ~~`https://models.github.ai/inference`~~ | — | **2026/7/30 已停止服務**：網址還在，但不管送什麼都只回「OK」 |
| OpenAI | `https://api.openai.com/v1` | https://platform.openai.com | 要先儲值 |

- `OPENAI_COMPAT_MODEL` 照該服務的模型列表填（每家的名稱不一樣，例如 Groq 的 `openai/gpt-oss-120b`）
- `OPENAI_COMPAT_NAME` 是按鈕和報告上顯示的名稱
- 每個人可以接不同的服務；沒設定 key 就不顯示按鈕，不影響其他功能
- 和 Gemini 一樣：太忙時自動重試、錯誤訊息改成中文、key 放在 header 不在網址

### 比較的數字

| 數字 | 意思 |
|---|---|
| 網址相同 | 兩邊前 10 名完全相同的網址（忽略 http/https、www、結尾的 /） |
| 同網站 | 兩邊前 10 名有幾個相同的網站（網域相同，例如都有 akc.org） |
| 網址打得開 | Gemini 給的網址，實際下載得到內容的有幾個（LLM 可能編造網址） |
| 被網站擋 | 網站回 401／403／429 等，不讓程式下載（例如 Cloudflare）：網址可能是真的，只是爬蟲看不到 |
| 網址錯誤 | 「沒有這一頁」（404／410：網站是真的，但 LLM 猜錯了路徑）＋「網域不存在」（DNS 查不到：連網站名稱都是編的） |
| 有出現查詢詞 | 打得開的網頁裡，有出現所有查詢詞的有幾個 |
| 關鍵字密度 | 身份關鍵字每百字出現幾次（Gemini 打得開的網頁平均 vs 本站下載得到的網頁平均） |

每個網頁旁邊的標籤：打得開／網站擋程式／沒有這一頁／網域不存在／逾時／不是網頁（括號裡是 HTTP 狀態碼）、LLM 自己標不確定、兩邊都有／同網站、關鍵字密度。

「打不開」分原因很重要：很多寵物網站（例如有 Cloudflare 的）會擋程式下載，這種網址用瀏覽器點得開，不能算 LLM 編的。另外 LLM 很常「網站是真的、路徑是編的」：例如網站首頁打得開，但它給的 `/shiba-inu-guide/` 這一頁是 404，所以「沒有這一頁」和「網域不存在」分開標。一般下載失敗時，程式會再用 `UrlChecker` 多等一點（10 秒）重試一次，並記下 HTTP 狀態碼來分類。

### 收集報告用的數據

每個查詢按「**複製這筆比較（貼到試算表）**」，會複製「標題列 + 一列數字」（Tab 分隔）。貼到 Google 試算表或 Excel 會自動分欄，10 個查詢就有 10 列，可以直接算平均、畫圖。

### 注意

- **API 版和網頁版不一樣**：API 版的 Gemini 憑模型記憶回答（不上網搜尋）；gemini.google.com 網頁版可能會上網搜尋。報告裡要寫清楚用的是哪一種
- **換模型**：`application.properties` 的 `gemini.model`（預設 `gemini-3.8-flash`）。Pro 模型透過 API 要開啟付費，免費方案用 Flash 系列即可；有 Google AI Pro 的組員可以在 Gemini 網頁版手動用 Pro 比較，當作報告的另一欄
- **快取**：同一個查詢 30 分鐘內再按，直接用上次的回答（`search.cache-minutes`），不會再呼叫 API
- **模型太忙會自動處理**：Gemini 回 503（太多人用）或 429（太頻繁）時，等 2 秒再試一次；還是不行就依序改用 `gemini.fallback-models` 的備用模型（預設速度快的 `gemini-3.5-flash-lite`、`gemini-3.1-flash-lite`）。模型想太久（超過 `gemini.timeout-seconds`，預設 45 秒）也會直接改用下一個備用模型。畫面上的欄位標題和複製到試算表的那一列，都會寫**實際回答的模型**
- **錯誤訊息**：429＝免費額度短時間用太多次，等一分鐘；503＝Google 那邊太忙，稍後再試；401／403＝key 不對，檢查 `.env`；404＝模型名稱打錯，檢查 `gemini.model`
- key 放在 HTTP header（`x-goog-api-key`），不在網址裡，錯誤訊息不會帶出 key

### 程式

| 檔案 | 做什麼 |
|---|---|
| `llm/LlmClient.java` | LLM 介面：id、名稱、有沒有 key、ask() |
| `llm/RetryingLlmClient.java` | 各家共用的流程（template method）：太忙時重試、改用備用模型、逾時；子類別只寫「怎麼送一次請求」 |
| `llm/LlmErrors.java` | 把 HTTP 錯誤分類（429／5xx 重試、401／403 不重試…）並換成中文說明 |
| `llm/GeminiClient.java` | Gemini generateContent API，取出回答文字（跳過「思考」部分） |
| `llm/OpenAiCompatibleClient.java` | OpenAI 相容的 chat/completions API（OpenRouter、Groq、OpenAI…）；用 Java 內建 HttpClient，自己處理轉址和 text/plain 回傳 |
| `llm/LlmAnswer.java` | 回答文字 + 實際回答的模型 |
| `llm/LlmAnswerParser.java` | 把回答拆成一筆一筆網頁：容忍 `1.`、`1)`、Markdown 連結、粗體等各種寫法，同網址只算一次 |
| `crawler/UrlChecker.java` | LLM 給的網址打不開時查原因：沒有這一頁（404）、網域不存在、網站擋程式（403、429…）、逾時、不是網頁 |
| `util/Json.java` | 小型 JSON 解析器：不管回傳的 Content-Type 寫什麼（有些服務標成 text/plain），都先收文字再自己解析 |
| `service/LlmCompareService.java` | 流程：本站搜尋 → 問 LLM → 同時下載 LLM 給的網址 → 算比較數字；有設定 key 的 LLM 都能選 |
| `GET /api/llm-status`、`GET /api/llm-compare?llm=gemini` | 前端用的 API（`llm` 是 `gemini` 或 `openai-compatible`） |

### 測試

| 測試檔 | 驗證 |
|---|---|
| `LlmAnswerParserTest` | 要求的格式、Markdown 連結和粗體、各種編號、重複網址、沒有網址 |
| `GeminiClientTest` | 回傳 JSON 取出文字、跳過思考、被擋或空回答時報錯；503 重試一次、還是忙就換備用模型、全部失敗時中文訊息、key 錯誤不重試、模型不存在直接換下一個 |
| `OpenAiCompatibleClientTest` | chat/completions 回傳格式（字串、分段）、拒絕回答、送出的 model 和 messages、429 重試、key 錯誤指向正確的設定 |
| `UrlCheckerTest` | HTTP 狀態碼和連線錯誤（網域不存在、逾時）的分類 |
| `JsonTest` | 解析 chat/completions 回傳、中文和 emoji 跳脫字元、不是 JSON 時報錯 |
| `LlmCompareServiceTest` | 同網址／同網站／打不開／不相關網頁的判斷、比較數字、LLM 回答有快取、只列出有 key 的 LLM |

---

## 20. 放上網路（Stage 5）：Docker、Render、次數限制

網站放在 [Render](https://render.com) 的免費方案：用 repo 裡的 `Dockerfile` 自動編譯、啟動，不用綁信用卡。

### 免費方案的限制

| 限制 | 影響 | 怎麼辦 |
|---|---|---|
| 記憶體 512 MB、CPU 很少 | 搜尋比自己電腦慢 | `application-cloud.properties` 把同時下載數、快取調小 |
| 15 分鐘沒人用就休眠 | 第一次打開要等約 1 分鐘叫醒 | Demo 前先打開網站、搜尋一次 |
| 每月 750 小時 | 一個服務整個月開著剛好夠 | 只開一個服務 |

### 部署步驟

1. 到 <https://render.com> 用 GitHub 帳號登入
2. **New → Web Service**，選這個 repo，分支選 `main`
3. Language 選 **Docker**（Render 會自己找到 `Dockerfile`），Instance Type 選 **Free**
4. **Environment Variables** 填 API key（和自己電腦 `.env` 裡的一樣，**每個人自己填，不要貼到群組**）：
   `SERPAPI_KEY`、`BRAVE_API_KEY`、`TAVILY_API_KEY`、`GEMINI_API_KEY`（沒有的就不填）
5. 按 **Deploy**：第一次編譯約 5～10 分鐘，完成後網址是 `https://名稱.onrender.com`
6. 之後 push 到 `main`，Render 會自動重新部署

### 放上網路後多做的事

| 檔案 | 做什麼 |
|---|---|
| `Dockerfile` | 兩階段：先用 Maven 編譯成 jar，再只放 JRE + jar 執行（映像檔小）；JVM 參數配合 512 MB 記憶體 |
| `.dockerignore` | `.env`、`target` 等不放進映像檔，**key 不會跟著映像檔外流** |
| `application-cloud.properties` | 雲端專用設定（`SPRING_PROFILES_ACTIVE=cloud`）：同時下載 16 個、快取調小、每日次數上限 |
| `util/RateLimiter.java` | 滑動視窗限流：每個 IP 一個 `Deque` 存最近的請求時間，超過視窗的從隊頭拿掉；所有 IP 放在 LRU 的 `LinkedHashMap`，記憶體有上限 |
| `service/RateLimitService.java` | 每個 IP 每分鐘最多 12 次搜尋、3 次 LLM 比較；全站每天最多 300 次搜尋、50 次 LLM 比較（雲端才限制每日次數）。超過回 429 和 `Retry-After`，畫面顯示「請 N 秒後再試」 |

**為什麼要限制次數**：網站公開後任何人都能用，SerpApi、Gemini 的額度是我們的。沒有限制的話，一個人一直按、或很多人一起用，額度一下就用完，demo 時就搜不到了。

**為什麼用滑動視窗**：固定視窗（每分鐘整點歸零）可以在 59 秒和 61 秒各打滿一次，等於 2 秒內用了兩倍額度；滑動視窗看的永遠是「最近 60 秒」。

### 設定

| 設定（環境變數） | 預設 | 意思 |
|---|---|---|
| `ratelimit.search-per-minute`（`RATE_LIMIT_SEARCH_PER_MINUTE`） | 12 | 每個 IP 每分鐘幾次搜尋（網頁＋圖片） |
| `ratelimit.llm-per-minute`（`RATE_LIMIT_LLM_PER_MINUTE`） | 3 | 每個 IP 每分鐘幾次 LLM 比較 |
| `ratelimit.search-per-day`（`RATE_LIMIT_SEARCH_PER_DAY`） | 自己電腦 0、雲端 300 | 全站每天幾次搜尋（0 = 不限制） |
| `ratelimit.llm-per-day`（`RATE_LIMIT_LLM_PER_DAY`） | 自己電腦 0、雲端 50 | 全站每天幾次 LLM 比較 |

### 測試

| 測試檔 | 驗證 |
|---|---|
| `RateLimiterTest` | 超過次數被擋並算出要等多久、滑動視窗最舊的過期就有空位、被擋的不佔額度、0 = 不限制、IP 太多時丟掉最久沒出現的 |
| `RateLimitServiceTest` | 每個 IP 分開算、搜尋和 LLM 分開算、全站每日上限大家共用、從 `X-Forwarded-For` 取 IP |

