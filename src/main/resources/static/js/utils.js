import { state } from './state.js';

export function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));
}

export function truncateText(value, maxLength) {
  const text = String(value ?? '');
  return text.length > maxLength ? text.slice(0, maxLength) + '...' : text;
}

/** 取得介面文字，{name} 會換成 vars.name；目前語言沒有就用預設語言，再沒有就顯示 key */
export function t(key, vars = {}) {
  const template = state.messages[key] ?? state.fallbackMessages[key] ?? key;
  return String(template).replace(/\{(\w+)\}/g, (_, name) => vars[name] ?? '');
}

/** 只放行 http(s) 網址（allowData 時也放行 data:image 內嵌圖），其他一律回傳空字串，避免 javascript: 之類的網址 */
export function safeUrl(value, { allowData = false } = {}) {
  const url = String(value ?? '').trim();
  if (/^https?:\/\//i.test(url)) return url;
  if (allowData && /^data:image\/(png|jpe?g|gif|webp);base64,[a-z0-9+/=]+$/i.test(url)) return url;
  return '';
}

/** "Gemini (gemini-3.8-flash)" → "Gemini" */
export function llmShortName(label) {
  return (label || 'LLM').replace(/\s*\(.*\)$/, '');
}

/** 把目前的關鍵字、身份、算法、語言寫進網址，重新整理後還能保留 */
export function updateUrl(queryText) {
  const next = new URLSearchParams();
  const q = String(queryText ?? '').trim();
  if (q) next.set('q', q);
  if (state.currentProfileId) next.set('profile', state.currentProfileId);
  if (state.currentScorerId) next.set('scorer', state.currentScorerId);
  if (state.currentLang) next.set('lang', state.currentLang);
  if (state.currentSearchLang) next.set('searchLang', state.currentSearchLang);
  if (state.currentMode === 'images') next.set('mode', 'images');
  history.replaceState(null, '', '?' + next.toString());
}
