// ===== 設定 =====
const MAX_TITLE_LENGTH = 100;
const MAX_URL_LENGTH = 120;
const MAX_SNIPPET_LENGTH = 200;
const LANG_STORAGE_KEY = 'goodog.lang';
const SEARCH_LANG_STORAGE_KEY = 'goodog.searchLang';
const THEME_STORAGE_KEY = 'goodog.theme';
// 使用者自己的 API key：只存在這個瀏覽器（localStorage），每次請求用 header 帶給後端轉送
const KEYS_STORAGE_KEY = 'goodog.keys';
const KEY_HEADERS = {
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
const COMPARE_COUNT = 10;

// ===== 頁面元素 =====
const form = document.getElementById('search-form');
const input = document.getElementById('q');
const statusEl = document.getElementById('status');
const resultsEl = document.getElementById('results');
const profilesEl = document.getElementById('profiles');
const profileDescEl = document.getElementById('profile-desc');
const scorerSelect = document.getElementById('scorer');
const scorerDescEl = document.getElementById('scorer-desc');
const langSelect = document.getElementById('lang');
const modeTabsEl = document.getElementById('mode-tabs');
const lightboxEl = document.getElementById('lightbox');
const lightboxImg = document.getElementById('lightbox-img');
const lightboxTitle = document.getElementById('lightbox-title');
const lightboxMeta = document.getElementById('lightbox-meta');
const lightboxNote = document.getElementById('lightbox-note');
const lightboxPage = document.getElementById('lightbox-page');
const lightboxOriginal = document.getElementById('lightbox-original');
const lightboxPrev = document.getElementById('lightbox-prev');
const lightboxNext = document.getElementById('lightbox-next');
const relatedEl = document.getElementById('related');
const compareEl = document.getElementById('compare');
const copyPromptBtn = document.getElementById('copy-prompt');
const copyResultsBtn = document.getElementById('copy-results');
const compareNoteEl = document.getElementById('compare-note');
const copyFallbackEl = document.getElementById('copy-fallback');
const llmButtonsEl = document.getElementById('llm-buttons');
const llmCompareEl = document.getElementById('llm-compare');
const searchLangSelect = document.getElementById('search-lang');
const searchLangHintEl = document.getElementById('search-lang-hint');
const keysToggleBtn = document.getElementById('keys-toggle');
const keysPanelEl = document.getElementById('keys-panel');
const keysSaveBtn = document.getElementById('keys-save');
const keysClearBtn = document.getElementById('keys-clear');
const keysStatusEl = document.getElementById('keys-status');
const themeToggleBtn = document.querySelector('.theme-toggle');

// ===== 狀態 =====
const params = new URLSearchParams(location.search);
// 語言清單由後端 /api/languages 提供（內容在 languages.json）
let languages = [];
let defaultLang = 'zh-TW';
let currentLang = params.get('lang');
// 介面文字：目前語言的字典，缺的字用預設語言補（內容在 static/i18n/<語言>.json）
let messages = {};
let fallbackMessages = {};
// 身份清單由後端 /api/profiles 提供（內容在 profiles.json 和 profiles.<語言>.json），這裡不用寫死
let profiles = [];
// 身份的分組（內容在 profiles.json 的 groups），按鈕會分區顯示
let groups = [];
let currentProfileId = params.get('profile');
// 計分算法清單由後端 /api/scorers 提供（所有 @Component 的 ResultScorer），預設的排第一個
let scorers = [];
let currentScorerId = params.get('scorer');
// 搜尋類型：web（網頁，預設）或 images（圖片）
let currentMode = params.get('mode') === 'images' ? 'images' : 'web';
// 每次搜尋加 1：慢回來的舊結果（例如搜尋途中切換分頁）不要蓋掉新的
let searchSeq = 0;
// 目前圖片分頁的結果，和預覽視窗正在看第幾張
let imageResults = [];
let lightboxIndex = -1;
// 上一次網頁搜尋的查詢和結果（Stage 6 複製用）
let lastQuery = '';
let lastResults = [];
// Stage 6 自動比較：後端有設定 key 的 LLM 才顯示按鈕（Gemini、OpenAI 相容 API…）
let llmStatus = { enabled: false, llms: [] };
let llmCompareSeq = 0;
// 搜尋語言：'' = 自動（看輸入的文字）；選了別的語言，後端會先用 LLM 把查詢翻成那個語言
let searchLanguages = [];
let currentSearchLang = params.get('searchLang');
// 使用者輸入的 API key（{serpapi: '...', gemini: '...'}）
let apiKeys = loadKeys();

// ===== 小工具 =====
function getInitialTheme() {
  try {
    const saved = localStorage.getItem(THEME_STORAGE_KEY);
    if (saved === 'dark' || saved === 'light') return saved;
  } catch { /* 存不了就使用系統偏好 */ }
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
}

function applyTheme(theme) {
  const dark = theme === 'dark';
  document.body.classList.toggle('dark-mode', dark);
  document.documentElement.style.colorScheme = dark ? 'dark' : 'light';
  if (themeToggleBtn) {
    themeToggleBtn.textContent = dark ? '🌙' : '☀️';
    themeToggleBtn.setAttribute('aria-label', dark ? '切換為淺色模式' : '切換為深色模式');
    themeToggleBtn.setAttribute('title', dark ? '淺色模式' : '深色模式');
  }
}

function onThemeToggle() {
  const dark = !document.body.classList.contains('dark-mode');
  const theme = dark ? 'dark' : 'light';
  applyTheme(theme);
  try { localStorage.setItem(THEME_STORAGE_KEY, theme); } catch { /* 私密瀏覽模式可能無法保存 */ }
}

applyTheme(getInitialTheme());

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));
}

function truncateText(value, maxLength) {
  const text = String(value ?? '');
  return text.length > maxLength ? text.slice(0, maxLength) + '...' : text;
}

/** 取得介面文字，{name} 會換成 vars.name；目前語言沒有就用預設語言，再沒有就顯示 key */
function t(key, vars = {}) {
  const template = messages[key] ?? fallbackMessages[key] ?? key;
  return String(template).replace(/\{(\w+)\}/g, (_, name) => vars[name] ?? '');
}

/** 只放行 http(s) 網址（allowData 時也放行 data:image 內嵌圖），其他一律回傳空字串，避免 javascript: 之類的網址 */
function safeUrl(value, { allowData = false } = {}) {
  const url = String(value ?? '').trim();
  if (/^https?:\/\//i.test(url)) return url;
  if (allowData && /^data:image\/(png|jpe?g|gif|webp);base64,[a-z0-9+/=]+$/i.test(url)) return url;
  return '';
}

function currentProfile() {
  return profiles.find(p => p.id === currentProfileId);
}

function currentScorer() {
  return scorers.find(s => s.id === currentScorerId);
}

/** 計分算法的名稱和說明：i18n 檔裡有翻譯就用翻譯，沒有就用後端（Java）寫的 */
function scorerText(scorer) {
  const translated = (messages.scorers || {})[scorer.id] || {};
  return {
    name: translated.name || scorer.name,
    description: translated.description || scorer.description
  };
}

/** 把目前的關鍵字、身份、算法、語言寫進網址，重新整理後還能保留 */
function updateUrl() {
  const next = new URLSearchParams();
  const q = input.value.trim();
  if (q) next.set('q', q);
  if (currentProfileId) next.set('profile', currentProfileId);
  if (currentScorerId) next.set('scorer', currentScorerId);
  if (currentLang) next.set('lang', currentLang);
  if (currentSearchLang) next.set('searchLang', currentSearchLang);
  if (currentMode === 'images') next.set('mode', 'images');
  history.replaceState(null, '', '?' + next.toString());
}

// ===== 語言切換 =====
async function loadLanguages() {
  try {
    const res = await fetch('/api/languages');
    const data = await res.json();
    languages = data.languages;
    defaultLang = data.default;
    searchLanguages = data.searchLanguages || [];
  } catch {
    languages = [];
    searchLanguages = [];
  }
  currentLang = pickLanguage();
  renderLanguages();
  currentSearchLang = pickSearchLanguage();
}

// ===== 搜尋語言（選了就先用 LLM 翻譯查詢）=====
/** 網址指定的 → 上次選的 → 自動；不在清單裡的當成自動 */
function pickSearchLanguage() {
  let saved = null;
  try { saved = localStorage.getItem(SEARCH_LANG_STORAGE_KEY); } catch { /* 讀不到就算了 */ }
  const wanted = currentSearchLang ?? saved ?? '';
  return searchLanguages.some(l => l.code === wanted) ? wanted : '';
}

function renderSearchLanguages() {
  const options = [{ code: '', label: t('searchLangAuto') }].concat(searchLanguages);
  searchLangSelect.innerHTML = options.map(l => `
    <option value="${escapeHtml(l.code)}"${l.code === currentSearchLang ? ' selected' : ''}>
      ${escapeHtml(l.label)}
    </option>`).join('');
  renderSearchLangHint();
}

/** 選了語言但沒有可以翻譯的 LLM：提醒要輸入 LLM 的 key */
function renderSearchLangHint() {
  if (!currentSearchLang) {
    searchLangHintEl.textContent = t('searchLangAutoHint');
  } else if (!llmStatus.enabled) {
    searchLangHintEl.textContent = t('searchLangNeedsLlm');
  } else {
    const llm = (llmStatus.llms || [])[0];
    searchLangHintEl.textContent = t('searchLangHint', { name: llm ? llm.shortName : 'LLM' });
  }
}

function onSearchLangChange() {
  currentSearchLang = searchLangSelect.value;
  try { localStorage.setItem(SEARCH_LANG_STORAGE_KEY, currentSearchLang); } catch { /* 存不了就算了 */ }
  renderSearchLangHint();
  updateUrl();
  searchAgainOrClear();
}

// ===== 使用者自己的 API key =====
function loadKeys() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEYS_STORAGE_KEY) || '{}');
    return saved && typeof saved === 'object' ? saved : {};
  } catch {
    return {};
  }
}

/** 要帶給後端的 header：只帶有填的 */
function apiHeaders() {
  const headers = {};
  for (const [name, header] of Object.entries(KEY_HEADERS)) {
    const value = String(apiKeys[name] || '').trim();
    if (value) headers[header] = value;
  }
  return headers;
}

function fillKeyInputs() {
  keysPanelEl.querySelectorAll('[data-key]').forEach(el => {
    el.value = apiKeys[el.dataset.key] || '';
  });
}

function onKeysToggle() {
  const open = keysPanelEl.hidden;
  keysPanelEl.hidden = !open;
  keysToggleBtn.setAttribute('aria-expanded', String(open));
  if (open) {
    fillKeyInputs();
    keysStatusEl.textContent = '';
  }
}

async function saveKeys(next, message) {
  apiKeys = next;
  try {
    if (Object.keys(next).length) localStorage.setItem(KEYS_STORAGE_KEY, JSON.stringify(next));
    else localStorage.removeItem(KEYS_STORAGE_KEY);
  } catch { /* 無痕模式等情況存不了：這次開著的頁面還是有效 */ }
  fillKeyInputs();
  keysStatusEl.textContent = message;
  await loadLlmStatus();   // LLM 按鈕、翻譯提示要跟著 key 變
}

function onKeysSave() {
  const next = {};
  keysPanelEl.querySelectorAll('[data-key]').forEach(el => {
    const value = el.value.trim();
    if (value) next[el.dataset.key] = value;
  });
  saveKeys(next, t('keysSaved', { count: Object.keys(next).length }));
}

function onKeysClear() {
  saveKeys({}, t('keysCleared'));
}

/** 網址指定的 → 上次選的 → 瀏覽器語言 → 預設語言 */
function pickLanguage() {
  let saved = null;
  try { saved = localStorage.getItem(LANG_STORAGE_KEY); } catch { /* 無痕模式等情況讀不到 */ }
  const candidates = [currentLang, saved, ...(navigator.languages || [navigator.language])];
  for (const code of candidates) {
    const match = matchLanguage(code);
    if (match) return match;
  }
  return defaultLang;
}

/** 'en-US' → 'en'；'zh-Hant-TW'、'zh' → 'zh-TW'（有的話） */
function matchLanguage(code) {
  if (!code) return null;
  const wanted = code.toLowerCase();
  const exact = languages.find(l => l.code.toLowerCase() === wanted);
  if (exact) return exact.code;
  const primary = wanted.split(/[-_]/)[0];
  const samePrimary = languages.find(l => l.code.toLowerCase().split(/[-_]/)[0] === primary);
  return samePrimary ? samePrimary.code : null;
}

function renderLanguages() {
  langSelect.innerHTML = languages.map(l => `
    <option value="${escapeHtml(l.code)}"${l.code === currentLang ? ' selected' : ''}>
      ${escapeHtml(l.label)}
    </option>`).join('');
}

async function loadMessages() {
  fallbackMessages = await fetchJson(`/i18n/${defaultLang}.json`);
  messages = currentLang === defaultLang ? fallbackMessages : await fetchJson(`/i18n/${currentLang}.json`);
  applyStaticTexts();
}

async function fetchJson(url) {
  try {
    const res = await fetch(url);
    return res.ok ? await res.json() : {};
  } catch {
    return {};
  }
}

/** 把 HTML 裡標了 data-i18n 的文字換成目前語言 */
function applyStaticTexts() {
  document.documentElement.lang = currentLang === 'zh-TW' ? 'zh-Hant' : currentLang;
  document.title = t('pageTitle');
  document.querySelectorAll('[data-i18n]').forEach(el => {
    el.textContent = t(el.dataset.i18n);
  });
  document.querySelectorAll('[data-i18n-placeholder]').forEach(el => {
    el.placeholder = t(el.dataset.i18nPlaceholder);
  });
  document.querySelectorAll('[data-i18n-aria-label]').forEach(el => {
    el.setAttribute('aria-label', t(el.dataset.i18nAriaLabel));
  });
  renderLlmButton();
  renderSearchLanguages();
}

async function onLanguageChange() {
  currentLang = langSelect.value;
  try { localStorage.setItem(LANG_STORAGE_KEY, currentLang); } catch { /* 存不了就算了 */ }
  await Promise.all([loadMessages(), loadProfiles()]);
  renderProfiles();   // 介面文字載完後再畫一次（「尚未翻譯」標記要用新語言）
  renderScorers();
  updateUrl();

  // 有關鍵字就用新的語言重新搜尋（搜尋語言和身份關鍵字都會換），沒有就清掉舊結果
  searchAgainOrClear();
}

// ===== 身份切換 =====
async function loadProfiles() {
  const lang = encodeURIComponent(currentLang);
  [profiles, groups] = await Promise.all([
    fetchJson('/api/profiles?lang=' + lang),
    fetchJson('/api/groups?lang=' + lang)
  ]);
  if (!Array.isArray(profiles)) profiles = [];
  if (!Array.isArray(groups)) groups = [];
  // 網址沒指定或指定了不存在的身份 → 用第一個
  if (!currentProfile()) {
    currentProfileId = profiles.length ? profiles[0].id : null;
  }
  renderProfiles();
}

/** 按分組畫出身份按鈕：每組一列，前面是組名；沒有分組（或組別寫錯）的身份放在最後的「其他」 */
function renderProfiles() {
  const knownGroupIds = groups.map(g => g.id);
  const sections = groups
    .map(g => ({ name: g.name, members: profiles.filter(p => p.group === g.id) }))
    .concat([{ name: t('ungrouped'), members: profiles.filter(p => !knownGroupIds.includes(p.group)) }])
    .filter(section => section.members.length);

  profilesEl.innerHTML = sections.map(section => `
    <div class="profile-group">
      <span class="group-label">${escapeHtml(section.name)}</span>
      <div class="group-chips">${section.members.map(renderProfileChip).join('')}</div>
    </div>`).join('');

  const profile = currentProfile();
  profileDescEl.textContent = profile ? profile.description : '';
}

function renderProfileChip(p) {
  const active = p.id === currentProfileId;
  const marker = p.translated ? '' : `<span class="untranslated">${escapeHtml(t('notTranslated'))}</span>`;
  return `
    <button type="button" class="profile-chip${active ? ' active' : ''}"
            role="radio" aria-checked="${active}" data-id="${escapeHtml(p.id)}">
      ${escapeHtml(p.name)}${marker}
    </button>`;
}

function onProfileClick(event) {
  const button = event.target.closest('.profile-chip');
  if (!button || button.dataset.id === currentProfileId) return;

  currentProfileId = button.dataset.id;
  renderProfiles();
  updateUrl();
  searchAgainOrClear();
}

/** 搜尋框有關鍵字就用新的設定重新搜尋；沒有就清掉舊的結果（不會沒輸入就跑出結果） */
function searchAgainOrClear() {
  const q = input.value.trim();
  if (q) {
    doSearch(q);
  } else {
    clearResults();
  }
}

function clearResults() {
  searchSeq++;
  closeLightbox();
  imageResults = [];
  document.body.classList.remove('has-results');
  statusEl.textContent = '';
  resultsEl.innerHTML = '';
  hideExtras();
}

// ===== 計分算法切換 =====
async function loadScorers() {
  scorers = await fetchJson('/api/scorers');
  if (!Array.isArray(scorers)) scorers = [];
}

/** 網址沒指定或指定了不存在的算法 → 用預設（第一個） */
function pickInitialScorer() {
  if (!currentScorer()) {
    currentScorerId = scorers.length ? scorers[0].id : null;
  }
}

function renderScorers() {
  scorerSelect.innerHTML = scorers.map(s => `
    <option value="${escapeHtml(s.id)}"${s.id === currentScorerId ? ' selected' : ''}>
      ${escapeHtml(scorerText(s).name)}${s.isDefault ? escapeHtml(t('defaultTag')) : ''}
    </option>`).join('');
  const scorer = currentScorer();
  scorerDescEl.textContent = scorer ? scorerText(scorer).description : '';
}

function onScorerChange() {
  currentScorerId = scorerSelect.value;
  renderScorers();
  updateUrl();
  searchAgainOrClear();
}

// ===== 搜尋 =====
async function doSearch(q) {
  if (currentMode === 'images') {
    return doImageSearch(q);
  }
  const seq = ++searchSeq;
  closeLightbox();
  document.body.classList.add('has-results');
  const profile = currentProfile();
  const scorer = currentScorer();
  statusEl.textContent = t('searching', {
    profile: profile ? profile.name : t('defaultName'),
    scorer: scorer ? scorerText(scorer).name : t('defaultName')
  });
  resultsEl.innerHTML = '';
  hideExtras();

  try {
    const data = await fetchSearch(q);
    if (seq !== searchSeq) return;
    statusEl.textContent = buildStatusText(q, data);
    resultsEl.innerHTML = data.results.map(renderResult).join('');
    lastQuery = q;
    lastResults = data.results;
    renderRelated(q, data);
    showCompare();
  } catch (err) {
    if (seq !== searchSeq) return;
    statusEl.textContent = t('searchFailed', { message: err.message });
  }
}

async function fetchSearch(q) {
  let url = '/api/search?q=' + encodeURIComponent(q);
  if (currentProfileId) url += '&profile=' + encodeURIComponent(currentProfileId);
  if (currentScorerId) url += '&scorer=' + encodeURIComponent(currentScorerId);
  if (currentLang) url += '&lang=' + encodeURIComponent(currentLang);
  if (currentSearchLang) url += '&searchLang=' + encodeURIComponent(currentSearchLang);

  const res = await fetch(url, { headers: apiHeaders() });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.error || 'HTTP ' + res.status);
  }
  return res.json();
}

function buildStatusText(q, { results, warnings, searchedQuery, language, queryLanguage, queryLanguageLabel,
                              translatedQuery, translatedBy }) {
  let text = results.length
    ? t('found', { count: results.length, q })
    : t('notFound', { q });
  if (translatedQuery) {
    // 選了搜尋語言：後端先用 LLM 翻譯查詢
    text += t('translatedQuery', { label: queryLanguageLabel, query: translatedQuery, name: llmShortName(translatedBy) });
  } else if (queryLanguage && queryLanguage !== language && queryLanguageLabel) {
    // 輸入泰文、俄文等：後端偵測到查詢語言，就用那個語言搜尋
    text += t('queryLanguage', { label: queryLanguageLabel });
  }
  if (searchedQuery && searchedQuery !== q) {
    text += t('actualQuery', { query: searchedQuery });
  }
  if (warnings.length) {
    text += t('partialFailure', { warnings: warnings.join('；') });
  }
  return text;
}

function renderResult(r) {
  // 搜尋來源（SerpApi）有附縮圖才顯示，不會另外去抓
  const thumb = safeUrl(r.thumbnail, { allowData: true });
  const thumbHtml = thumb
    ? `<img class="result-thumb" src="${escapeHtml(thumb)}" alt="" loading="lazy" referrerpolicy="no-referrer">`
    : '';
  return `
    <div class="result${thumb ? ' has-thumb' : ''}">
      <div class="result-main">
      <a href="${escapeHtml(r.url)}" title="${escapeHtml(r.title)}" target="_blank" rel="noopener">
        ${escapeHtml(truncateText(r.title, MAX_TITLE_LENGTH))}
      </a>
      <div class="url" title="${escapeHtml(r.url)}">${escapeHtml(truncateText(r.url, MAX_URL_LENGTH))}</div>
      <p>${escapeHtml(truncateText(r.snippet, MAX_SNIPPET_LENGTH))}</p>
      <div class="score">
        score: ${Number(r.score).toFixed(2)} · ${escapeHtml(t('resultSources'))}: ${escapeHtml(r.sources.join(', '))} · ${escapeHtml(t('resultRank'))}: ${r.rank}
      </div>
      ${renderStats(r.stats)}
      ${renderLinkTree(r.linkTree)}
      </div>
      ${thumbHtml}
    </div>`;
}

/** 字數和身份關鍵字次數（提案畫面示意的統計列）；計分前沒有就不顯示 */
function renderStats(stats) {
  if (!stats) return '';
  const per = stats.words ? (stats.keywords * 100 / stats.words).toFixed(1) : '0.0';
  const text = t('statsLine', {
    words: Number(stats.words).toLocaleString(),
    keywords: Number(stats.keywords).toLocaleString(),
    per
  }) + (stats.fromPage ? '' : t('statsSnippetOnly'));
  return `<div class="stats">${escapeHtml(text)}</div>`;
}

// ===== Stage 4：相關搜尋、相關關鍵字 =====
function renderRelated(q, data) {
  const searches = data.relatedSearches || [];
  const keywords = data.relatedKeywords || [];
  const rows = [];
  if (searches.length) {
    rows.push(renderRelatedRow(t('relatedSearches'), searches.map(s =>
      `<button type="button" class="related-chip" data-q="${escapeHtml(s)}">${escapeHtml(s)}</button>`)));
  }
  if (keywords.length) {
    rows.push(renderRelatedRow(t('relatedKeywords'), keywords.map(k => {
      const title = t('relatedKeywordTitle', { pages: k.pages, count: k.count, weight: k.weight });
      return `<button type="button" class="related-chip keyword" data-q="${escapeHtml(q + ' ' + k.word)}"
        title="${escapeHtml(title)}">+ ${escapeHtml(k.word)}</button>`;
    })));
  }
  relatedEl.innerHTML = rows.join('');
  relatedEl.hidden = rows.length === 0;
}

function renderRelatedRow(label, chips) {
  return `<div class="related-row"><span class="related-label">${escapeHtml(label)}</span>${chips.join('')}</div>`;
}

/** 按相關搜尋或相關關鍵字：放進搜尋框，直接搜尋 */
function onRelatedClick(event) {
  const chip = event.target.closest('.related-chip');
  if (!chip) return;
  input.value = chip.dataset.q;
  updateUrl();
  doSearch(chip.dataset.q);
  window.scrollTo({ top: 0, behavior: 'smooth' });
}

// ===== Stage 6：和 LLM 比較 =====
function showCompare() {
  compareEl.hidden = false;
  copyResultsBtn.disabled = lastResults.length === 0;
  compareNoteEl.textContent = '';
  copyFallbackEl.hidden = true;
}

function hideExtras() {
  relatedEl.hidden = true;
  relatedEl.innerHTML = '';
  compareEl.hidden = true;
  copyFallbackEl.hidden = true;
  llmCompareEl.hidden = true;
  llmCompareEl.innerHTML = '';
  llmCompareSeq++;
}

// ===== Stage 6：和 Gemini 自動比較 =====
async function loadLlmStatus() {
  try {
    const res = await fetch('/api/llm-status', { headers: apiHeaders() });
    if (res.ok) llmStatus = await res.json();
  } catch {
    llmStatus = { enabled: false, llms: [] };
  }
  renderLlmButton();
  renderSearchLangHint();
}

/** 一個有設定 key 的 LLM 一個按鈕 */
function renderLlmButton() {
  const llms = llmStatus.llms || [];
  llmButtonsEl.innerHTML = llms.map(l => `
    <button type="button" class="compare-btn primary" data-llm-id="${escapeHtml(l.id)}">
      ${escapeHtml(t('compareWithLlm', { name: l.shortName }))}
    </button>`).join('');
}

/** "Gemini (gemini-3.8-flash)" → "Gemini" */
function llmShortName(label) {
  return (label || 'LLM').replace(/\s*\(.*\)$/, '');
}

function setLlmButtonsDisabled(disabled) {
  llmButtonsEl.querySelectorAll('button').forEach(b => { b.disabled = disabled; });
}

function onLlmButtonClick(event) {
  const button = event.target.closest('[data-llm-id]');
  if (button) onCompareLlm(button.dataset.llmId);
}

async function onCompareLlm(llmId) {
  if (!lastQuery) return;
  const llm = (llmStatus.llms || []).find(l => l.id === llmId) || { name: llmId };
  const seq = ++llmCompareSeq;
  llmCompareEl.hidden = false;
  llmCompareEl.innerHTML = `<div class="llm-loading">${escapeHtml(t('llmComparing', { name: llm.name }))}</div>`;
  setLlmButtonsDisabled(true);

  let url = '/api/llm-compare?llm=' + encodeURIComponent(llmId) + '&q=' + encodeURIComponent(lastQuery);
  if (currentProfileId) url += '&profile=' + encodeURIComponent(currentProfileId);
  if (currentScorerId) url += '&scorer=' + encodeURIComponent(currentScorerId);
  if (currentLang) url += '&lang=' + encodeURIComponent(currentLang);
  if (currentSearchLang) url += '&searchLang=' + encodeURIComponent(currentSearchLang);
  try {
    const res = await fetch(url, { headers: apiHeaders() });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || 'HTTP ' + res.status);
    if (seq !== llmCompareSeq) return;
    lastLlmCompare = data;
    llmCompareEl.innerHTML = renderLlmCompare(data);
  } catch (err) {
    if (seq !== llmCompareSeq) return;
    llmCompareEl.innerHTML = `<div class="llm-error">${escapeHtml(t('llmCompareFailed', { message: err.message }))}</div>`;
  } finally {
    setLlmButtonsDisabled(false);
  }
}

let lastLlmCompare = null;

function renderLlmCompare(data) {
  const m = data.metrics;
  const name = llmShortName(data.llm);
  const summary = t('llmSummary', {
    name,
    sameUrls: m.sameUrls,
    sameSites: m.sameSites,
    reachable: m.llmReachable,
    blocked: m.llmBlocked,
    notFound: m.llmNotFound,
    total: m.llmCount,
    containsQuery: m.llmContainsQuery,
    llmDensity: m.llmDensity.toFixed(2),
    ourDensity: m.ourDensity.toFixed(2)
  });
  const llmList = data.llmPages.length
    ? data.llmPages.map(p => `
      <li class="${p.reachable ? '' : 'broken'}">
        <a href="${escapeHtml(p.url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(p.title)}</a>
        <div class="llm-url">${escapeHtml(p.url)}</div>
        <div class="llm-tags">
          ${llmStatusTag(p)}
          ${p.unsure ? `<span class="tag warn">${escapeHtml(t('llmUnsure'))}</span>` : ''}
          ${p.sameUrl ? `<span class="tag same">${escapeHtml(t('llmSameUrl'))}</span>` : (p.sameSite ? `<span class="tag same">${escapeHtml(t('llmSameSite'))}</span>` : '')}
          ${p.reachable ? `<span class="tag">${escapeHtml(t('llmDensityTag', { d: p.keywordDensity.toFixed(1) }))}</span>` : ''}
        </div>
      </li>`).join('')
    : `<li class="llm-empty">${escapeHtml(t('llmNoUrls', { name }))}</li>`;
  const ourList = data.ourPages.map(p => `
      <li>
        <a href="${escapeHtml(p.url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(p.title)}</a>
        <div class="llm-url">${escapeHtml(p.url)}</div>
        <div class="llm-tags">
          ${p.sameUrl ? `<span class="tag same">${escapeHtml(t('llmSameUrl'))}</span>` : (p.sameSite ? `<span class="tag same">${escapeHtml(t('llmSameSite'))}</span>` : '')}
          <span class="tag">score ${Number(p.score).toFixed(2)}</span>
          <span class="tag">${escapeHtml(t('llmDensityTag', { d: p.keywordDensity.toFixed(1) }))}</span>
        </div>
      </li>`).join('');
  return `
    <div class="llm-summary">${escapeHtml(summary)}</div>
    <div class="llm-columns">
      <div><h3>${escapeHtml(data.llm)}</h3><ol>${llmList}</ol></div>
      <div><h3>${escapeHtml(t('pageTitle'))}</h3><ol>${ourList}</ol></div>
    </div>
    <div class="llm-actions">
      <button type="button" class="compare-btn" data-llm-action="copy-row">${escapeHtml(t('llmCopyRow'))}</button>
      <span class="compare-note" id="llm-note"></span>
    </div>
    <details class="llm-raw"><summary>${escapeHtml(t('llmRawAnswer', { name }))}</summary><pre>${escapeHtml(data.answer)}</pre></details>`;
}

/** LLM 網址打開的結果：打得開、網站擋程式、網址不存在、逾時… */
function llmStatusTag(p) {
  if (p.reachable) return `<span class="tag ok">${escapeHtml(t('llmReachable'))}</span>`;
  const keys = {
    'blocked': ['llmBlocked', 'warn'],
    'not-found': ['llmNotFound', 'bad'],
    'no-domain': ['llmNoDomain', 'bad'],
    'timeout': ['llmTimeout', 'bad'],
    'not-html': ['llmNotHtml', 'warn']
  };
  const [key, cls] = keys[p.status] || ['llmBroken', 'bad'];
  const code = p.httpStatus ? ` (${p.httpStatus})` : '';
  return `<span class="tag ${cls}" title="${escapeHtml(t(key + 'Hint'))}">${escapeHtml(t(key) + code)}</span>`;
}

/** 一筆比較 → 一列 Tab 分隔的文字，貼到 Google 試算表或 Excel 就會自動分欄（Stage 6 報告用） */
function llmCompareRow(data) {
  const m = data.metrics;
  const profile = currentProfile();
  return [
    data.query, profile ? profile.name : '', data.llm,
    m.sameUrls, m.sameSites, m.llmReachable, m.llmBlocked, m.llmNotFound, m.llmCount, m.llmContainsQuery,
    m.llmDensity, m.ourDensity, new Date().toLocaleString()
  ].join('\t');
}

function onLlmCompareClick(event) {
  const button = event.target.closest('[data-llm-action="copy-row"]');
  if (!button || !lastLlmCompare) return;
  const header = t('llmRowHeader');
  const note = document.getElementById('llm-note');
  const text = header + '\n' + llmCompareRow(lastLlmCompare);
  navigator.clipboard.writeText(text)
    .then(() => { if (note) note.textContent = t('llmRowCopied'); })
    .catch(() => copyText(text, t('llmRowCopied')));
}

/** 向後端拿提示詞（身份關鍵字和權重在後端），再複製 */
async function onCopyPrompt() {
  if (!lastQuery) return;
  let url = '/api/llm-prompt?q=' + encodeURIComponent(lastQuery);
  if (currentProfileId) url += '&profile=' + encodeURIComponent(currentProfileId);
  if (currentLang) url += '&lang=' + encodeURIComponent(currentLang);
  try {
    const res = await fetch(url);
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'HTTP ' + res.status);
    await copyText(data.prompt, t('copiedPrompt'));
  } catch (err) {
    compareNoteEl.textContent = t('copyFailed', { message: err.message });
  }
}

/** 本站前 10 名：「名次. 標題 | 網址 | 分數」，和 LLM 回答的格式一樣，方便逐筆對照 */
function onCopyResults() {
  const profile = currentProfile();
  const lines = [t('copyResultsHeader', {
    n: Math.min(COMPARE_COUNT, lastResults.length),
    q: lastQuery,
    profile: profile ? profile.name : t('defaultName')
  })];
  lastResults.slice(0, COMPARE_COUNT).forEach((r, i) => {
    lines.push(`${i + 1}. ${r.title} | ${r.url} | score ${Number(r.score).toFixed(2)}`);
  });
  copyText(lines.join('\n'), t('copiedResults'));
}

/** 複製到剪貼簿；瀏覽器不允許時，顯示文字框讓使用者自己按 Ctrl+C */
async function copyText(text, doneMessage) {
  try {
    await navigator.clipboard.writeText(text);
    copyFallbackEl.hidden = true;
    compareNoteEl.textContent = doneMessage;
  } catch {
    copyFallbackEl.value = text;
    copyFallbackEl.hidden = false;
    copyFallbackEl.focus();
    copyFallbackEl.select();
    compareNoteEl.textContent = t('copyManually');
  }
}

// ===== 搜尋類型（網頁／圖片）=====
function renderModeTabs() {
  document.body.classList.toggle('mode-images', currentMode === 'images');
  modeTabsEl.querySelectorAll('.mode-tab').forEach(tab => {
    const active = tab.dataset.mode === currentMode;
    tab.classList.toggle('active', active);
    tab.setAttribute('aria-selected', String(active));
  });
}

function onModeClick(event) {
  const tab = event.target.closest('.mode-tab');
  if (!tab || tab.dataset.mode === currentMode) return;

  currentMode = tab.dataset.mode;
  renderModeTabs();
  updateUrl();
  searchAgainOrClear();
}

// ===== 圖片搜尋 =====
async function doImageSearch(q) {
  const seq = ++searchSeq;
  closeLightbox();
  document.body.classList.add('has-results');
  const profile = currentProfile();
  statusEl.textContent = t('searchingImages', { profile: profile ? profile.name : t('defaultName') });
  resultsEl.innerHTML = '';
  hideExtras();
  imageResults = [];

  try {
    const data = await fetchImages(q);
    if (seq !== searchSeq) return;
    // 沒有可顯示的圖（網址不是 http(s) 也不是內嵌圖）就略過
    imageResults = (data.results || []).filter(r =>
      safeUrl(r.thumbnail, { allowData: true }) || safeUrl(r.original));
    let text = imageResults.length
      ? t('foundImages', { count: imageResults.length, q })
      : t('notFoundImages', { q });
    if (data.searchedQuery && data.searchedQuery !== q) {
      text += t('actualQuery', { query: data.searchedQuery });
    }
    statusEl.textContent = text;
    resultsEl.innerHTML = imageResults.length
      ? `<div class="image-grid">${imageResults.map(renderImageTile).join('')}</div>`
      : '';
  } catch (err) {
    if (seq !== searchSeq) return;
    statusEl.textContent = t('imageSearchFailed', { message: err.message });
  }
}

async function fetchImages(q) {
  let url = '/api/images?q=' + encodeURIComponent(q);
  if (currentProfileId) url += '&profile=' + encodeURIComponent(currentProfileId);
  if (currentLang) url += '&lang=' + encodeURIComponent(currentLang);
  if (currentSearchLang) url += '&searchLang=' + encodeURIComponent(currentSearchLang);

  const res = await fetch(url, { headers: apiHeaders() });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.error || 'HTTP ' + res.status);
  }
  return res.json();
}

function renderImageTile(r, index) {
  const thumb = safeUrl(r.thumbnail, { allowData: true }) || safeUrl(r.original);
  const caption = r.source || r.title || '';
  return `
    <button type="button" class="image-tile" data-index="${index}" title="${escapeHtml(r.title)}">
      <img src="${escapeHtml(thumb)}" alt="${escapeHtml(r.title)}" loading="lazy" referrerpolicy="no-referrer">
      <span class="image-caption">${escapeHtml(truncateText(caption, 40))}</span>
    </button>`;
}

/** 點格子 → 開預覽；縮圖載不進來（網站擋外連等）就把那格藏起來 */
function onResultsClick(event) {
  const tile = event.target.closest('.image-tile');
  if (tile) openLightbox(Number(tile.dataset.index));
}

function onImageError(event) {
  const img = event.target;
  if (img.matches('.image-tile img')) img.closest('.image-tile').classList.add('broken');
  if (img.matches('.result-thumb')) img.remove();
}

// ===== 圖片預覽（Lightbox）=====
function openLightbox(index) {
  const r = imageResults[index];
  if (!r) return;
  lightboxIndex = index;

  const thumb = safeUrl(r.thumbnail, { allowData: true });
  const original = safeUrl(r.original);
  const pageUrl = safeUrl(r.pageUrl);

  // 先放縮圖（馬上有畫面），原圖在背景載入，載好才換上；載不進來就留著縮圖並提示
  lightboxImg.src = thumb || original;
  lightboxImg.alt = r.title || '';
  lightboxNote.textContent = '';
  if (original && original !== thumb) {
    const loader = new Image();
    loader.referrerPolicy = 'no-referrer';
    loader.onload = () => { if (lightboxIndex === index) lightboxImg.src = original; };
    loader.onerror = () => { if (lightboxIndex === index) lightboxNote.textContent = t('originalFailed'); };
    loader.src = original;
  }

  lightboxTitle.textContent = r.title || '';
  const meta = [];
  if (r.source) meta.push(t('imageSource', { source: r.source }));
  if (r.width && r.height) meta.push(t('imageSize', { w: r.width, h: r.height }));
  lightboxMeta.textContent = meta.join(' · ');

  setLink(lightboxPage, pageUrl);
  setLink(lightboxOriginal, original);
  lightboxPrev.disabled = index <= 0;
  lightboxNext.disabled = index >= imageResults.length - 1;

  lightboxEl.hidden = false;
  document.body.classList.add('lightbox-open');
  document.getElementById('lightbox-close').focus();
}

function setLink(anchor, url) {
  if (url) {
    anchor.href = url;
    anchor.hidden = false;
  } else {
    anchor.removeAttribute('href');
    anchor.hidden = true;
  }
}

function closeLightbox() {
  lightboxIndex = -1;
  lightboxEl.hidden = true;
  lightboxImg.removeAttribute('src');
  document.body.classList.remove('lightbox-open');
}

function stepLightbox(delta) {
  const next = lightboxIndex + delta;
  if (lightboxIndex >= 0 && next >= 0 && next < imageResults.length) openLightbox(next);
}

function onLightboxClick(event) {
  const id = event.target.id;
  if (event.target.dataset.close || id === 'lightbox-close') closeLightbox();
  else if (id === 'lightbox-prev') stepLightbox(-1);
  else if (id === 'lightbox-next') stepLightbox(1);
}

function onKeydown(event) {
  if (lightboxEl.hidden) return;
  if (event.key === 'Escape') closeLightbox();
  else if (event.key === 'ArrowLeft') stepLightbox(-1);
  else if (event.key === 'ArrowRight') stepLightbox(1);
}

// ===== 連結樹 =====
const MAX_LINK_TEXT_LENGTH = 60;
const MAX_KEYWORDS_SHOWN = 5;

/** 每筆結果下方可展開的連結樹（計分算法沒有建樹時不顯示） */
function renderLinkTree(tree) {
  if (!tree) return '';
  if (!tree.linkCount) {
    return `<div class="link-tree-empty">${escapeHtml(t('treeEmpty'))}</div>`;
  }
  const summary = t('treeSummary', {
    links: tree.linkCount,
    related: tree.relatedCount,
    ratio: (tree.relatedRatio * 100).toFixed(1),
    fetched: tree.fetchedCount ?? 0
  });
  const rootKeywords = formatKeywordCounts(tree.root.keywordCounts);
  return `
    <details class="link-tree">
      <summary>${escapeHtml(summary)}</summary>
      ${rootKeywords ? `<div class="tree-root-keywords">${escapeHtml(t('treeRootKeywords', { list: rootKeywords }))}</div>` : ''}
      <div class="tree-hint">${escapeHtml(t('treeHint'))}</div>
      ${renderTreeChildren(tree.root.children)}
    </details>`;
}

/** 遞迴畫出子節點（每一層是一個 <ul>） */
function renderTreeChildren(children) {
  if (!children || !children.length) return '';
  return `<ul>${children.map(renderTreeNode).join('')}</ul>`;
}

function renderTreeNode(node) {
  const label = node.text && node.text.trim() ? node.text.trim() : node.url;
  const tags = [];
  if (node.related) {
    tags.push(`<span class="tree-tag related">${escapeHtml(t('treeRelated'))}: ${escapeHtml(node.matchedKeywords.join(', '))}</span>`);
  }
  const counts = formatKeywordCounts(node.keywordCounts);
  if (node.fetched && counts) {
    tags.push(`<span class="tree-tag counts">${escapeHtml(counts)}</span>`);
  }
  return `
    <li class="depth-${node.depth}${node.related ? ' is-related' : ''}">
      <a href="${escapeHtml(node.url)}" title="${escapeHtml(node.url)}" target="_blank" rel="noopener">${escapeHtml(truncateText(label, MAX_LINK_TEXT_LENGTH))}</a>
      ${tags.join(' ')}
      ${renderTreeChildren(node.children)}
    </li>`;
}

/** {"柴犬": 3, "狗": 12} → "狗 ×12, 柴犬 ×3"（次數多的在前，最多顯示 5 個） */
function formatKeywordCounts(counts) {
  return Object.entries(counts || {})
    .sort((a, b) => b[1] - a[1])
    .slice(0, MAX_KEYWORDS_SHOWN)
    .map(([word, n]) => `${word} ×${n}`)
    .join(', ');
}

function onSubmit(event) {
  event.preventDefault();
  const q = input.value.trim();
  if (!q) return;
  updateUrl();
  doSearch(q);
}

// ===== 啟動 =====
form.addEventListener('submit', onSubmit);
profilesEl.addEventListener('click', onProfileClick);
scorerSelect.addEventListener('change', onScorerChange);
langSelect.addEventListener('change', onLanguageChange);
modeTabsEl.addEventListener('click', onModeClick);
resultsEl.addEventListener('click', onResultsClick);
resultsEl.addEventListener('error', onImageError, true);   // error 事件不會往上傳，要用 capture
lightboxEl.addEventListener('click', onLightboxClick);
relatedEl.addEventListener('click', onRelatedClick);
copyPromptBtn.addEventListener('click', onCopyPrompt);
copyResultsBtn.addEventListener('click', onCopyResults);
llmButtonsEl.addEventListener('click', onLlmButtonClick);
llmCompareEl.addEventListener('click', onLlmCompareClick);
document.addEventListener('keydown', onKeydown);
searchLangSelect.addEventListener('change', onSearchLangChange);
keysToggleBtn.addEventListener('click', onKeysToggle);
keysSaveBtn.addEventListener('click', onKeysSave);
keysClearBtn.addEventListener('click', onKeysClear);
themeToggleBtn?.addEventListener('click', onThemeToggle);

// 先決定語言，再載入介面文字、身份和計分算法；網址有 ?q=xxx 時再自動搜尋
async function start() {
  await loadLanguages();
  await Promise.all([loadMessages(), loadProfiles(), loadScorers()]);
  loadLlmStatus();
  renderProfiles();
  pickInitialScorer();
  renderScorers();
  renderModeTabs();

  const initialQuery = params.get('q');
  if (initialQuery) {
    input.value = initialQuery;
    doSearch(initialQuery);
  }
}
start();
