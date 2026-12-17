import {
  MAX_KEYWORDS_SHOWN,
  MAX_LINK_TEXT_LENGTH,
  MAX_SNIPPET_LENGTH,
  MAX_TITLE_LENGTH,
  MAX_URL_LENGTH
} from './state.js';
import { escapeHtml, llmShortName, safeUrl, t, truncateText } from './utils.js';

export function buildStatusText(q, {
  results, warnings, searchedQuery, language, queryLanguage, queryLanguageLabel,
  translatedQuery, translatedBy
}) {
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

/** 被計分算法排除的結果：收合在結果最下面，標出原本名次和缺了哪個詞 */
export function renderExcluded(excluded = [], candidates = 0) {
  if (!excluded.length) return '';
  const items = excluded.map(e => {
    const url = safeUrl(e.url);
    const title = escapeHtml(truncateText(e.title || e.url, MAX_TITLE_LENGTH));
    const words = (e.words || []).map(w => `「${escapeHtml(w)}」`).join(t('excludedOr'));
    const reason = e.reason === 'missing-term' ? t('excludedMissingTerm', { words })
      : e.reason === 'missing-phrase' ? t('excludedMissingPhrase', { words })
      : escapeHtml(t('excludedOther'));
    const link = url
      ? `<a href="${escapeHtml(url)}" target="_blank" rel="noopener noreferrer">${title}</a>`
      : title;
    return `<li><span class="excluded-rank">#${Number(e.rank) || '?'}</span> ${link}
      <span class="excluded-reason">${reason}</span></li>`;
  }).join('');
  return `
    <details class="excluded">
      <summary>${escapeHtml(t('excludedSummary', { count: excluded.length, total: candidates }))}</summary>
      <ul>${items}</ul>
    </details>`;
}

export function renderResult(r) {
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
  return `<div class="stats">${escapeHtml(text)}</div>${renderKeywordCounts(stats.counts)}`;
}

/** 每一個身份關鍵字各出現幾次（後端已經照次數排好） */
function renderKeywordCounts(counts) {
  const chips = Object.entries(counts || {})
    .map(([word, n]) => `<span class="keyword-count">${escapeHtml(word)} ×${Number(n)}</span>`)
    .join('');
  return chips ? `<div class="keyword-counts">${chips}</div>` : '';
}

// ===== Stage 4：相關搜尋、相關關鍵字 =====
export function renderRelated(relatedEl, q, data) {
  const searches = data.relatedSearches || [];
  const keywords = data.relatedKeywords || [];
  const questions = data.relatedQuestions || [];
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
  if (questions.length) {
    rows.push(renderQuestions(questions));
  }
  relatedEl.innerHTML = rows.join('');
  relatedEl.hidden = rows.length === 0;
}

/** Google 的「其他人也問了」：點開看 Google 的簡短回答和出處，也可以直接用 Goo狗 搜這個問題 */
function renderQuestions(questions) {
  // Google 常只給問題、不附回答（回答要另外花額度去拿）：這種直接做成按鈕，點了就搜這個問題
  const chips = questions.filter(item => !item.snippet && !item.link).map(item =>
    `<button type="button" class="related-chip" data-q="${escapeHtml(item.question)}">${escapeHtml(item.question)}</button>`);
  const items = questions.filter(item => item.snippet || item.link).map(item => {
    const link = safeUrl(item.link);
    const source = link
      ? `<a href="${escapeHtml(link)}" target="_blank" rel="noopener noreferrer">${escapeHtml(
          truncateText(item.title || link, MAX_LINK_TEXT_LENGTH))}</a>`
      : '';
    const answer = item.snippet
      ? `<p>${escapeHtml(truncateText(item.snippet, MAX_SNIPPET_LENGTH))}</p>`
      : '';
    return `
      <details class="question">
        <summary>${escapeHtml(item.question)}</summary>
        ${answer}
        <div class="question-actions">
          ${source}
          <button type="button" class="related-chip" data-q="${escapeHtml(item.question)}">${escapeHtml(t('searchThisQuestion'))}</button>
        </div>
      </details>`;
  }).join('');
  if (!items) {
    return renderRelatedRow(t('relatedQuestions'), chips);
  }
  return `<div class="related-questions"><span class="related-label">${escapeHtml(t('relatedQuestions'))}</span>${items}`
    + (chips.length ? `<div class="related-row">${chips.join('')}</div>` : '') + '</div>';
}

function renderRelatedRow(label, chips) {
  return `<div class="related-row"><span class="related-label">${escapeHtml(label)}</span>${chips.join('')}</div>`;
}

// ===== 連結樹 =====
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
