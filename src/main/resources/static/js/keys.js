import { KEYS_STORAGE_KEY, state } from './state.js';
import { t } from './utils.js';

const keysToggleBtn = document.getElementById('keys-toggle');
const keysPanelEl = document.getElementById('keys-panel');
const keysSaveBtn = document.getElementById('keys-save');
const keysClearBtn = document.getElementById('keys-clear');
const keysStatusEl = document.getElementById('keys-status');

let onKeysChangedCallback = null;

export function loadKeys() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEYS_STORAGE_KEY) || '{}');
    return saved && typeof saved === 'object' ? saved : {};
  } catch {
    return {};
  }
}

function fillKeyInputs() {
  keysPanelEl.querySelectorAll('[data-key]').forEach(el => {
    el.value = state.apiKeys[el.dataset.key] || '';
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
  state.apiKeys = next;
  try {
    if (Object.keys(next).length) localStorage.setItem(KEYS_STORAGE_KEY, JSON.stringify(next));
    else localStorage.removeItem(KEYS_STORAGE_KEY);
  } catch { /* 無痕模式等情況存不了：這次開著的頁面還是有效 */ }
  fillKeyInputs();
  keysStatusEl.textContent = message;
  if (onKeysChangedCallback) await onKeysChangedCallback();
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

export function initKeys({ onKeysChanged } = {}) {
  state.apiKeys = loadKeys();
  onKeysChangedCallback = onKeysChanged || null;
  keysToggleBtn.addEventListener('click', onKeysToggle);
  keysSaveBtn.addEventListener('click', onKeysSave);
  keysClearBtn.addEventListener('click', onKeysClear);
}
