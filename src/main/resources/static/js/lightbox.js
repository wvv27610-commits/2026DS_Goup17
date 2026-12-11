import { state } from './state.js';
import { escapeHtml, safeUrl, t, truncateText } from './utils.js';

const lightboxEl = document.getElementById('lightbox');
const lightboxImg = document.getElementById('lightbox-img');
const lightboxTitle = document.getElementById('lightbox-title');
const lightboxMeta = document.getElementById('lightbox-meta');
const lightboxNote = document.getElementById('lightbox-note');
const lightboxPage = document.getElementById('lightbox-page');
const lightboxOriginal = document.getElementById('lightbox-original');
const lightboxPrev = document.getElementById('lightbox-prev');
const lightboxNext = document.getElementById('lightbox-next');

export function renderImageTile(r, index) {
  const thumb = safeUrl(r.thumbnail, { allowData: true }) || safeUrl(r.original);
  const caption = r.source || r.title || '';
  return `
    <button type="button" class="image-tile" data-index="${index}" title="${escapeHtml(r.title)}">
      <img src="${escapeHtml(thumb)}" alt="${escapeHtml(r.title)}" loading="lazy" referrerpolicy="no-referrer">
      <span class="image-caption">${escapeHtml(truncateText(caption, 40))}</span>
    </button>`;
}

export function openLightbox(index) {
  const r = state.imageResults[index];
  if (!r) return;
  state.lightboxIndex = index;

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
    loader.onload = () => { if (state.lightboxIndex === index) lightboxImg.src = original; };
    loader.onerror = () => { if (state.lightboxIndex === index) lightboxNote.textContent = t('originalFailed'); };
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
  lightboxNext.disabled = index >= state.imageResults.length - 1;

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

export function closeLightbox() {
  state.lightboxIndex = -1;
  lightboxEl.hidden = true;
  lightboxImg.removeAttribute('src');
  document.body.classList.remove('lightbox-open');
}

function stepLightbox(delta) {
  const next = state.lightboxIndex + delta;
  if (state.lightboxIndex >= 0 && next >= 0 && next < state.imageResults.length) openLightbox(next);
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

export function initLightbox() {
  lightboxEl.addEventListener('click', onLightboxClick);
  document.addEventListener('keydown', onKeydown);
}
