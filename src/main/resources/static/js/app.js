import { apiGet, fetchJson } from './api.js';
import { initKeys } from './keys.js';
import { closeLightbox, initLightbox, openLightbox, renderImageTile } from './lightbox.js';
import { hideLlmCompare, initLlmCompare, loadLlmStatus, renderLlmButton, showCompare } from './llm-compare.js';
import { buildStatusText, renderExcluded, renderRelated, renderResult } from './render-results.js';
import {
  LANG_STORAGE_KEY,
  SEARCH_LANG_STORAGE_KEY,
  currentProfile,
  currentScorer,
  initialParams,
  scorerText,
  state
} from './state.js';
import { escapeHtml, safeUrl, t, updateUrl } from './utils.js';
import { initTheme } from './theme.js';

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
const relatedEl = document.getElementById('related');
const searchLangSelect = document.getElementById('search-lang');
const searchLangHintEl = document.getElementById('search-lang-hint');

// ===== 語言與搜尋語言 =====
async function loadLanguages() {
  const data = await fetchJson('/api/languages', null);
  if (data && Array.isArray(data.languages)) {
    state.languages = data.languages;
    state.defaultLang = data.default;
    state.searchLanguages = data.searchLanguages || [];
  } else {
    state.languages = [];
    state.searchLanguages = [];
  }
  state.currentLang = pickLanguage();
  renderLanguages();
  state.currentSearchLang = pickSearchLanguage();
}

/** 網址指定的 → 上次選的 → 瀏覽器語言 → 預設語言 */
function pickLanguage() {
  let saved = null;
  try { saved = localStorage.getItem(LANG_STORAGE_KEY); } catch { /* 無痕模式等情況讀不到 */ }
  const candidates = [state.currentLang, saved, ...(navigator.languages || [navigator.language])];
  for (const code of candidates) {
    const match = matchLanguage(code);
    if (match) return match;
  }
  return state.defaultLang;
}

/** 'en-US' → 'en'；'zh-Hant-TW'、'zh' → 'zh-TW'（有的話） */
function matchLanguage(code) {
  if (!code) return null;
  const wanted = code.toLowerCase();
  const exact = state.languages.find(l => l.code.toLowerCase() === wanted);
  if (exact) return exact.code;
  const primary = wanted.split(/[-_]/)[0];
  const samePrimary = state.languages.find(l => l.code.toLowerCase().split(/[-_]/)[0] === primary);
  return samePrimary ? samePrimary.code : null;
}

function renderLanguages() {
  langSelect.innerHTML = state.languages.map(l => `
    <option value="${escapeHtml(l.code)}"${l.code === state.currentLang ? ' selected' : ''}>
      ${escapeHtml(l.label)}
    </option>`).join('');
}

/** 網址指定的 → 上次選的 → 自動；不在清單裡的當成自動 */
function pickSearchLanguage() {
  let saved = null;
  try { saved = localStorage.getItem(SEARCH_LANG_STORAGE_KEY); } catch { /* 讀不到就算了 */ }
  const wanted = state.currentSearchLang ?? saved ?? '';
  return state.searchLanguages.some(l => l.code === wanted) ? wanted : '';
}

function renderSearchLanguages() {
  const options = [{ code: '', label: t('searchLangAuto') }].concat(state.searchLanguages);
  searchLangSelect.innerHTML = options.map(l => `
    <option value="${escapeHtml(l.code)}"${l.code === state.currentSearchLang ? ' selected' : ''}>
      ${escapeHtml(l.label)}
    </option>`).join('');
  renderSearchLangHint();
}

/** 選了語言但沒有可以翻譯的 LLM：提醒要輸入 LLM 的 key */
function renderSearchLangHint() {
  if (!state.currentSearchLang) {
    searchLangHintEl.textContent = t('searchLangAutoHint');
  } else if (!state.llmStatus.enabled) {
    searchLangHintEl.textContent = t('searchLangNeedsLlm');
  } else {
    const llm = (state.llmStatus.llms || [])[0];
    searchLangHintEl.textContent = t('searchLangHint', { name: llm ? llm.shortName : 'LLM' });
  }
}

function onSearchLangChange() {
  state.currentSearchLang = searchLangSelect.value;
  try { localStorage.setItem(SEARCH_LANG_STORAGE_KEY, state.currentSearchLang); } catch { /* 存不了就算了 */ }
  renderSearchLangHint();
  updateUrl(input.value);
  searchAgainOrClear();
}

async function loadMessages() {
  state.fallbackMessages = await fetchJson(`/i18n/${state.defaultLang}.json`);
  state.messages = state.currentLang === state.defaultLang
    ? state.fallbackMessages
    : await fetchJson(`/i18n/${state.currentLang}.json`);
  applyStaticTexts();
}

/** 把 HTML 裡標了 data-i18n 的文字換成目前語言 */
function applyStaticTexts() {
  document.documentElement.lang = state.currentLang === 'zh-TW' ? 'zh-Hant' : state.currentLang;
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
  state.currentLang = langSelect.value;
  try { localStorage.setItem(LANG_STORAGE_KEY, state.currentLang); } catch { /* 存不了就算了 */ }
  await Promise.all([loadMessages(), loadProfiles()]);
  renderProfiles();   // 介面文字載完後再畫一次（「尚未翻譯」標記要用新語言）
  renderScorers();
  updateUrl(input.value);
  searchAgainOrClear();
}

// ===== 身份切換 =====
async function loadProfiles() {
  const lang = encodeURIComponent(state.currentLang);
  const [profiles, groups] = await Promise.all([
    fetchJson('/api/profiles?lang=' + lang, []),
    fetchJson('/api/groups?lang=' + lang, [])
  ]);
  state.profiles = Array.isArray(profiles) ? profiles : [];
  state.groups = Array.isArray(groups) ? groups : [];
  if (!currentProfile()) {
    state.currentProfileId = state.profiles.length ? state.profiles[0].id : null;
  }
  renderProfiles();
}

function renderProfiles() {
  const knownGroupIds = state.groups.map(g => g.id);
  const sections = state.groups
    .map(g => ({ name: g.name, members: state.profiles.filter(p => p.group === g.id) }))
    .concat([{ name: t('ungrouped'), members: state.profiles.filter(p => !knownGroupIds.includes(p.group)) }])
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
  const active = p.id === state.currentProfileId;
  const marker = p.translated ? '' : `<span class="untranslated">${escapeHtml(t('notTranslated'))}</span>`;
  return `
    <button type="button" class="profile-chip${active ? ' active' : ''}"
            role="radio" aria-checked="${active}" data-id="${escapeHtml(p.id)}">
      ${escapeHtml(p.name)}${marker}
    </button>`;
}

function onProfileClick(event) {
  const button = event.target.closest('.profile-chip');
  if (!button || button.dataset.id === state.currentProfileId) return;

  state.currentProfileId = button.dataset.id;
  renderProfiles();
  updateUrl(input.value);
  searchAgainOrClear();
}

// ===== 計分算法切換 =====
async function loadScorers() {
  const scorers = await fetchJson('/api/scorers', []);
  state.scorers = Array.isArray(scorers) ? scorers : [];
}

function pickInitialScorer() {
  if (!currentScorer()) {
    state.currentScorerId = state.scorers.length ? state.scorers[0].id : null;
  }
}

function renderScorers() {
  scorerSelect.innerHTML = state.scorers.map(s => `
    <option value="${escapeHtml(s.id)}"${s.id === state.currentScorerId ? ' selected' : ''}>
      ${escapeHtml(scorerText(s).name)}${s.isDefault ? escapeHtml(t('defaultTag')) : ''}
    </option>`).join('');
  const scorer = currentScorer();
  scorerDescEl.textContent = scorer ? scorerText(scorer).description : '';
}

function onScorerChange() {
  state.currentScorerId = scorerSelect.value;
  renderScorers();
  updateUrl(input.value);
  searchAgainOrClear();
}

// ===== 搜尋類型（網頁／圖片）=====
function renderModeTabs() {
  document.body.classList.toggle('mode-images', state.currentMode === 'images');
  modeTabsEl.querySelectorAll('.mode-tab').forEach(tab => {
    const active = tab.dataset.mode === state.currentMode;
    tab.classList.toggle('active', active);
    tab.setAttribute('aria-selected', String(active));
  });
}

function onModeClick(event) {
  const tab = event.target.closest('.mode-tab');
  if (!tab || tab.dataset.mode === state.currentMode) return;

  state.currentMode = tab.dataset.mode;
  renderModeTabs();
  updateUrl(input.value);
  searchAgainOrClear();
}

// ===== 搜尋 =====
function searchAgainOrClear() {
  const q = input.value.trim();
  if (q) doSearch(q);
  else clearResults();
}

function clearResults() {
  state.searchSeq++;
  closeLightbox();
  state.imageResults = [];
  document.body.classList.remove('has-results');
  statusEl.textContent = '';
  resultsEl.innerHTML = '';
  hideExtras();
}

function hideExtras() {
  relatedEl.hidden = true;
  relatedEl.innerHTML = '';
  hideLlmCompare();
}

async function doSearch(q) {
  if (state.currentMode === 'images') {
    return doImageSearch(q);
  }
  const seq = ++state.searchSeq;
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
    const data = await apiGet('/api/search', {
      q,
      profile: state.currentProfileId,
      scorer: state.currentScorerId,
      lang: state.currentLang,
      searchLang: state.currentSearchLang
    });
    if (seq !== state.searchSeq) return;
    statusEl.textContent = buildStatusText(q, data);
    resultsEl.innerHTML = data.results.map(renderResult).join('')
      + renderExcluded(data.excluded, data.candidates);
    state.lastQuery = q;
    state.lastResults = data.results;
    renderRelated(relatedEl, q, data);
    showCompare();
  } catch (err) {
    if (seq !== state.searchSeq) return;
    statusEl.textContent = t('searchFailed', { message: err.message });
  }
}

async function doImageSearch(q) {
  const seq = ++state.searchSeq;
  closeLightbox();
  document.body.classList.add('has-results');
  const profile = currentProfile();
  statusEl.textContent = t('searchingImages', { profile: profile ? profile.name : t('defaultName') });
  resultsEl.innerHTML = '';
  hideExtras();
  state.imageResults = [];

  try {
    const data = await apiGet('/api/images', {
      q,
      profile: state.currentProfileId,
      lang: state.currentLang,
      searchLang: state.currentSearchLang
    });
    if (seq !== state.searchSeq) return;
    // 沒有可顯示的圖（網址不是 http(s) 也不是內嵌圖）就略過
    state.imageResults = (data.results || []).filter(r =>
      safeUrl(r.thumbnail, { allowData: true }) || safeUrl(r.original));
    let text = state.imageResults.length
      ? t('foundImages', { count: state.imageResults.length, q })
      : t('notFoundImages', { q });
    if (data.searchedQuery && data.searchedQuery !== q) {
      text += t('actualQuery', { query: data.searchedQuery });
    }
    statusEl.textContent = text;
    resultsEl.innerHTML = state.imageResults.length
      ? `<div class="image-grid">${state.imageResults.map(renderImageTile).join('')}</div>`
      : '';
  } catch (err) {
    if (seq !== state.searchSeq) return;
    statusEl.textContent = t('imageSearchFailed', { message: err.message });
  }
}

// ===== 頁面事件 =====
function onSubmit(event) {
  event.preventDefault();
  const q = input.value.trim();
  if (!q) return;
  updateUrl(q);
  doSearch(q);
}

function onRelatedClick(event) {
  const chip = event.target.closest('.related-chip');
  if (!chip) return;
  input.value = chip.dataset.q;
  updateUrl(chip.dataset.q);
  doSearch(chip.dataset.q);
  window.scrollTo({ top: 0, behavior: 'smooth' });
}

function onResultsClick(event) {
  const tile = event.target.closest('.image-tile');
  if (tile) openLightbox(Number(tile.dataset.index));
}

function onImageError(event) {
  const img = event.target;
  if (img.matches('.image-tile img')) img.closest('.image-tile').classList.add('broken');
  if (img.matches('.result-thumb')) img.remove();
}

// ===== 啟動 =====
initTheme();
initKeys({
  onKeysChanged: () => loadLlmStatus({ onStatusLoaded: renderSearchLangHint })
});
initLightbox();
initLlmCompare();

form.addEventListener('submit', onSubmit);
profilesEl.addEventListener('click', onProfileClick);
scorerSelect.addEventListener('change', onScorerChange);
langSelect.addEventListener('change', onLanguageChange);
modeTabsEl.addEventListener('click', onModeClick);
resultsEl.addEventListener('click', onResultsClick);
resultsEl.addEventListener('error', onImageError, true);   // error 事件不會往上傳，要用 capture
relatedEl.addEventListener('click', onRelatedClick);
searchLangSelect.addEventListener('change', onSearchLangChange);

// 先決定語言，再載入介面文字、身份和計分算法；網址有 ?q=xxx 時再自動搜尋
async function start() {
  await loadLanguages();
  await Promise.all([loadMessages(), loadProfiles(), loadScorers()]);
  loadLlmStatus({ onStatusLoaded: renderSearchLangHint });
  renderProfiles();
  pickInitialScorer();
  renderScorers();
  renderModeTabs();

  const initialQuery = initialParams.get('q');
  if (initialQuery) {
    input.value = initialQuery;
    doSearch(initialQuery);
  }
}
start();
