import { THEME_STORAGE_KEY } from './state.js';

const themeToggleBtn = document.querySelector('.theme-toggle');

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

export function initTheme() {
  applyTheme(getInitialTheme());
  themeToggleBtn?.addEventListener('click', onThemeToggle);
}
