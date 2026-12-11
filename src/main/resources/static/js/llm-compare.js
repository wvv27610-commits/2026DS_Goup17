import { apiGet } from './api.js';
import { COMPARE_COUNT, currentProfile, state } from './state.js';
import { escapeHtml, llmShortName, t } from './utils.js';

const compareEl = document.getElementById('compare');
const copyPromptBtn = document.getElementById('copy-prompt');
const copyResultsBtn = document.getElementById('copy-results');
const compareNoteEl = document.getElementById('compare-note');
const copyFallbackEl = document.getElementById('copy-fallback');
const llmButtonsEl = document.getElementById('llm-buttons');
const llmCompareEl = document.getElementById('llm-compare');

export function showCompare() {
  compareEl.hidden = false;
  copyResultsBtn.disabled = state.lastResults.length === 0;
  compareNoteEl.textContent = '';
  copyFallbackEl.hidden = true;
}

export function hideLlmCompare() {
  compareEl.hidden = true;
  copyFallbackEl.hidden = true;
  llmCompareEl.hidden = true;
  llmCompareEl.innerHTML = '';
  state.llmCompareSeq++;
}

export async function loadLlmStatus({ onStatusLoaded } = {}) {
  try {
    state.llmStatus = await apiGet('/api/llm-status');
  } catch {
    state.llmStatus = { enabled: false, llms: [] };
  }
  renderLlmButton();
  if (onStatusLoaded) onStatusLoaded();
}

/** 一個有設定 key 的 LLM 一個按鈕 */
export function renderLlmButton() {
  const llms = state.llmStatus.llms || [];
  llmButtonsEl.innerHTML = llms.map(l => `
    <button type="button" class="compare-btn primary" data-llm-id="${escapeHtml(l.id)}">
      ${escapeHtml(t('compareWithLlm', { name: l.shortName }))}
    </button>`).join('');
}

function setLlmButtonsDisabled(disabled) {
  llmButtonsEl.querySelectorAll('button').forEach(b => { b.disabled = disabled; });
}

function onLlmButtonClick(event) {
  const button = event.target.closest('[data-llm-id]');
  if (button) onCompareLlm(button.dataset.llmId);
}

async function onCompareLlm(llmId) {
  if (!state.lastQuery) return;
  const llm = (state.llmStatus.llms || []).find(l => l.id === llmId) || { name: llmId };
  const seq = ++state.llmCompareSeq;
  llmCompareEl.hidden = false;
  llmCompareEl.innerHTML = `<div class="llm-loading">${escapeHtml(t('llmComparing', { name: llm.name }))}</div>`;
  setLlmButtonsDisabled(true);

  try {
    const data = await apiGet('/api/llm-compare', {
      llm: llmId,
      q: state.lastQuery,
      profile: state.currentProfileId,
      scorer: state.currentScorerId,
      lang: state.currentLang,
      searchLang: state.currentSearchLang
    });
    if (seq !== state.llmCompareSeq) return;
    state.lastLlmCompare = data;
    llmCompareEl.innerHTML = renderLlmCompare(data);
  } catch (err) {
    if (seq !== state.llmCompareSeq) return;
    llmCompareEl.innerHTML = `<div class="llm-error">${escapeHtml(t('llmCompareFailed', { message: err.message }))}</div>`;
  } finally {
    setLlmButtonsDisabled(false);
  }
}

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
  if (!button || !state.lastLlmCompare) return;
  const header = t('llmRowHeader');
  const note = document.getElementById('llm-note');
  const text = header + '\n' + llmCompareRow(state.lastLlmCompare);
  navigator.clipboard.writeText(text)
    .then(() => { if (note) note.textContent = t('llmRowCopied'); })
    .catch(() => copyText(text, t('llmRowCopied')));
}

/** 向後端拿提示詞（身份關鍵字和權重在後端），再複製 */
async function onCopyPrompt() {
  if (!state.lastQuery) return;
  try {
    const data = await apiGet('/api/llm-prompt', {
      q: state.lastQuery,
      profile: state.currentProfileId,
      lang: state.currentLang
    }, { sendKeys: false });
    await copyText(data.prompt, t('copiedPrompt'));
  } catch (err) {
    compareNoteEl.textContent = t('copyFailed', { message: err.message });
  }
}

/** 本站前 10 名：「名次. 標題 | 網址 | 分數」，和 LLM 回答的格式一樣，方便逐筆對照 */
function onCopyResults() {
  const profile = currentProfile();
  const lines = [t('copyResultsHeader', {
    n: Math.min(COMPARE_COUNT, state.lastResults.length),
    q: state.lastQuery,
    profile: profile ? profile.name : t('defaultName')
  })];
  state.lastResults.slice(0, COMPARE_COUNT).forEach((r, i) => {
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

export function initLlmCompare() {
  copyPromptBtn.addEventListener('click', onCopyPrompt);
  copyResultsBtn.addEventListener('click', onCopyResults);
  llmButtonsEl.addEventListener('click', onLlmButtonClick);
  llmCompareEl.addEventListener('click', onLlmCompareClick);
}
