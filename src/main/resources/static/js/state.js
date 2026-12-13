// ===== 常數設定 =====
export const MAX_TITLE_LENGTH = 100;
export const MAX_URL_LENGTH = 120;
export const MAX_SNIPPET_LENGTH = 200;
export const MAX_LINK_TEXT_LENGTH = 60;
export const MAX_KEYWORDS_SHOWN = 5;

export const LANG_STORAGE_KEY = 'goodog.lang';
export const SEARCH_LANG_STORAGE_KEY = 'goodog.searchLang';
export const THEME_STORAGE_KEY = 'goodog.theme';
// 使用者自己的 API key：只存在這個瀏覽器（localStorage），每次請求用 header 帶給後端轉送
export const KEYS_STORAGE_KEY = 'goodog.keys';
export const KEY_HEADERS = {
  serpapi: 'X-Key-Serpapi',
  brave: 'X-Key-Brave',
  tavily: 'X-Key-Tavily',
  gemini: 'X-Key-Gemini',
  llmKey: 'X-Key-Llm',
  llmBaseUrl: 'X-Llm-Base-Url',
  llmModel: 'X-Llm-Model',
  llmName: 'X-Llm-Name'
};
// Stage 6：複製幾筆結果去和 LLM 比較
export const COMPARE_COUNT = 10;

// ===== 初始網址參數 =====
export const initialParams = new URLSearchParams(location.search);

// ===== 共用狀態 =====
export const state = {
  // 語言清單由後端 /api/languages 提供（內容在 languages.json）
  languages: [],
  defaultLang: 'zh-TW',
  currentLang: initialParams.get('lang'),
  // 介面文字：目前語言的字典，缺的字用預設語言補（內容在 static/i18n/<語言>.json）
  messages: {},
  fallbackMessages: {},
  // 身份清單由後端 /api/profiles 提供（內容在 profiles.json 和 profiles.<語言>.json）
  profiles: [],
  // 身份的分組（內容在 profiles.json 的 groups），按鈕會分區顯示
  groups: [],
  currentProfileId: initialParams.get('profile'),
  // 計分算法清單由後端 /api/scorers 提供（所有 @Component 的 ResultScorer），預設的排第一個
  scorers: [],
  currentScorerId: initialParams.get('scorer'),
  // 搜尋類型：web（網頁，預設）或 images（圖片）
  currentMode: initialParams.get('mode') === 'images' ? 'images' : 'web',
  // 每次搜尋加 1：慢回來的舊結果（例如搜尋途中切換分頁）不要蓋掉新的
  searchSeq: 0,
  // 目前圖片分頁的結果，和預覽視窗正在看第幾張
  imageResults: [],
  lightboxIndex: -1,
  // 圖片的全部結果（照我們的分數排序）和目前的檢視方式；imageResults 是依檢視方式篩選、排序後實際顯示的
  imageAll: [],
  imageOrder: 'ours',     // ours（Goo狗 排序）或 google（Google 原本的順序）
  imageFilter: 'all',     // all、products（只看商品）、no-products（不含商品）
  // 上一次網頁搜尋的查詢和結果（Stage 6 複製用）
  lastQuery: '',
  lastResults: [],
  // Stage 6 自動比較：後端有設定 key 的 LLM 才顯示按鈕（Gemini、OpenAI 相容 API…）
  llmStatus: { enabled: false, llms: [] },
  llmCompareSeq: 0,
  lastLlmCompare: null,
  // 搜尋語言：'' = 自動（看輸入的文字）；選了別的語言，後端會先用 LLM 把查詢翻成那個語言
  searchLanguages: [],
  currentSearchLang: initialParams.get('searchLang'),
  // 使用者輸入的 API key（{serpapi: '...', gemini: '...'}）
  apiKeys: {}
};

export function currentProfile() {
  return state.profiles.find(p => p.id === state.currentProfileId);
}

export function currentScorer() {
  return state.scorers.find(s => s.id === state.currentScorerId);
}

/** 計分算法的名稱和說明：i18n 檔裡有翻譯就用翻譯，沒有就用後端（Java）寫的 */
export function scorerText(scorer) {
  const translated = (state.messages.scorers || {})[scorer.id] || {};
  return {
    name: translated.name || scorer.name,
    description: translated.description || scorer.description
  };
}
