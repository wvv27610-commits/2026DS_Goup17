import { KEY_HEADERS, state } from './state.js';

/** 要帶給後端的 header：只帶有填的 API key */
export function apiHeaders() {
  const headers = {};
  for (const [name, header] of Object.entries(KEY_HEADERS)) {
    const value = String(state.apiKeys[name] || '').trim();
    if (value) headers[header] = value;
  }
  return headers;
}

/** 統一的後端 GET 請求：自動組 query string、帶 API key header、非 2xx 拋出錯誤 */
export async function apiGet(path, params = {}, { sendKeys = true } = {}) {
  const qs = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value != null && value !== '') qs.set(key, String(value));
  }
  const url = qs.size ? `${path}?${qs}` : path;
  const options = sendKeys ? { headers: apiHeaders() } : undefined;
  const res = await fetch(url, options);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || 'HTTP ' + res.status);
  }
  return data;
}

/** 容錯版 GET JSON（靜態 i18n 檔或選單資料失敗時回傳預設值，不中斷畫面） */
export async function fetchJson(url, fallback = {}) {
  try {
    const res = await fetch(url);
    return res.ok ? await res.json() : fallback;
  } catch {
    return fallback;
  }
}
