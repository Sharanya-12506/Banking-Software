/*
 * Glossary-based translation for the ManiVault front ends (portal, FD pages, FD calculator).
 * No translation service: every word shown in another language comes from glossary.js.
 *
 * How a piece of English text is translated:
 *   1. A "phrase" entry matching the whole text (a label, button or heading) wins.
 *   2. Otherwise banking "terms" are replaced inside the text, longest first. Everything else
 *      stays in English, so a word missing from the glossary is never guessed.
 *
 * Business rules kept in every language:
 *   - Data is never translated: account numbers, product/rate codes, currency codes, amounts,
 *     percentages, dates, emails and anything inside translate="no" / .notranslate. These are
 *     locked before matching and put back unchanged.
 *   - Digits stay 0-9 (no Devanagari or Arabic-Indic digits), so amounts read the same everywhere.
 *   - Only what is displayed changes: input values and <option> values sent to the services
 *     keep their English codes.
 *   - One approved translation per term, taken from the glossary.
 *
 * Source of truth: Banking_Integrated/shared-i18n. sync.js copies this file and glossary.js
 * into each app; don't edit the copies.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.BankI18n = api;
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const STORAGE_KEY = 'bank.lang';
  const ATTRIBUTES = ['placeholder', 'title', 'aria-label', 'alt'];
  const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'TEXTAREA', 'CODE', 'PRE', 'NOSCRIPT', 'SVG']);
  // Other front ends of the bank; links to them carry the chosen language.
  const SIBLING_ORIGINS = ['http://localhost:4200', 'http://localhost:4201', 'http://localhost:3000'];

  // Data that must come through untouched (rule 1). Order matters: longer patterns first.
  const PROTECTED = [
    /https?:\/\/[^\s]+/g,                                        // URLs
    /[\w.+-]+@[\w-]+(\.[\w-]+)+/g,                               // emails
    /(?<![\p{L}\p{N}])\/[\w{}.\/-]+/gu,                          // API paths: /fd-accounts
    /\b[a-z]+(?:-[a-z]+)*-service\b/g,                         // service names: fd-service
    /\d{4}-\d{2}-\d{2}(T[\d:.]+Z?)?/g,                           // ISO dates / timestamps
    /[₹$€£¥]\s?\d[\d,]*(\.\d+)?/g,                               // amounts with a currency symbol
    /[+-]?\d[\d,]*(\.\d+)?\s?%/g,                                // percentages
    /\b(?=[A-Z0-9_-]*\d)(?=[A-Z0-9_-]*[A-Z])[A-Z0-9][A-Z0-9_-]{1,}\b/g, // codes with digits: FD001000005, FDLAB1, LAB1-GENERAL
    /\b[A-Z][A-Z]+(?:_[A-Z]+)+\b/g,                              // SNAKE_CODES: SENIOR_CITIZEN, FDA_ID
    /\b[A-Z]{2,}\b/g,                                            // acronyms and ISO codes: INR, KYC, GL
    /[+-]?\d[\d,]*(\.\d+)?/g                                     // plain numbers
  ];

  let glossary = { languages: { en: { name: 'English' } }, keep: [], terms: [], phrases: [] };
  let phraseIndex = new Map();
  let termIndex = new Map();
  let termPattern = null;
  let patterns = [];
  /** Code-like text (CUST0042, INR, ₹1,000, 2026-05-01, 8.50): no lowercase letters, and a digit or a capitalised code. */
  // a digit, or a capitalised code that may be joined by - or _ (INR, FD-KWD, SENIOR_CITIZEN)
  const isCode = (text) => !/\p{Ll}/u.test(text) && (/\d/.test(text) || /^[A-Z]{2,}(?:[-_][A-Z]{2,})*$/.test(text));
  const PLACEHOLDER = /\{\d+(?::[a-z])?\}/;

  function normalize(text) {
    // A final full stop is ignored: services send the same message with or without one.
    return text.replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ').trim().replace(/[.。।]$/u, '').toLowerCase();
  }

  function escapeRegExp(text) {
    return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  function load(data) {
    glossary = data;
    termIndex = new Map(data.terms.map((entry) => [normalize(entry.en), entry]));
    // Phrases with {0}, {1} ... holes ("Welcome back, {0}") match any text in the holes and keep it as it is.
    // {0:c} only matches code-like text (a digit or a capitalised code, e.g. CUST0042, INR); {0:t} is translated too.
    patterns = data.phrases.filter((entry) => PLACEHOLDER.test(entry.en)).map((entry) => {
      const source = entry.en.replace(/\s+/g, ' ').trim().replace(/[.。।]$/u, '');
      const holes = [];
      const body = source.split(/(\{\d+(?::[a-z])?\})/).map((part) => {
        const hole = part.match(/^\{(\d+)(?::([a-z]))?\}$/);
        if (!hole) return escapeRegExp(part);
        holes.push({ n: Number(hole[1]), kind: hole[2] || '' });
        return '(.+?)';
      }).join('');
      return { entry, holes, size: source.replace(/\{[^}]*\}/g, '').length, re: new RegExp(`^${body}[.。।]?$`, 'isu') };
    }).sort((a, b) => b.size - a.size);
    phraseIndex = new Map(data.phrases.filter((entry) => !PLACEHOLDER.test(entry.en)).map((entry) => [normalize(entry.en), entry]));
    const keys = [...termIndex.keys()].sort((a, b) => b.length - a.length).map(escapeRegExp);
    termPattern = keys.length
      ? new RegExp(`(?<![\\p{L}\\p{N}])(?:${keys.join('|')})(?![\\p{L}\\p{N}])`, 'giu')
      : null;
  }

  /** Spans [start, end) of text that must not change. */
  function protectedSpans(text) {
    const spans = [];
    const taken = (s, e) => spans.some(([a, b]) => s < b && e > a);
    for (const word of glossary.keep || []) {
      const re = new RegExp(`(?<![\\p{L}\\p{N}])${escapeRegExp(word)}(?![\\p{L}\\p{N}])`, 'gu');
      for (const m of text.matchAll(re)) spans.push([m.index, m.index + m[0].length]);
    }
    for (const pattern of PROTECTED) {
      pattern.lastIndex = 0;
      for (const m of text.matchAll(pattern)) {
        const s = m.index;
        const e = s + m[0].length;
        if (!taken(s, e)) spans.push([s, e]);
      }
    }
    return spans;
  }

  /** Japanese doesn't separate words with spaces. */
  function tidy(text, lang) {
    if (lang !== 'ja') return text;
    const cjk = '\\u3000-\\u30ff\\u3400-\\u9fff\\uff00-\\uffef';
    return text.replace(new RegExp(`([${cjk}])\\s+(?=[${cjk}])`, 'gu'), '$1');
  }

  /** Translates one piece of English text. Unknown words stay English. */
  function translate(text, lang) {
    if (!text || lang === 'en' || !glossary.languages[lang]) return text;
    const lead = text.match(/^\s*/)[0];
    const trail = text.match(/\s*$/)[0];
    const core = text.slice(lead.length, text.length - trail.length);
    if (!core) return text;
    // A code written in capitals (ACTIVE, PAYOUT, INR) is data, even when a phrase matches it.
    if (/^[A-Z0-9_-]{2,}$/.test(core)) return text;

    // Decorations around a label (required-field star, colon, arrows) are kept as they are.
    const [, before, bare, after] = core.match(/^([←+]\s*)?(.*?)(\s*(?:[*:↗→…]|\.\.\.)\s*)?$/su);
    const phrase = phraseIndex.get(normalize(core)) || termIndex.get(normalize(core))
      || phraseIndex.get(normalize(bare)) || termIndex.get(normalize(bare));
    if (phrase && phrase[lang]) {
      const whole = phraseIndex.get(normalize(core)) || termIndex.get(normalize(core));
      return lead + (whole ? phrase[lang] : (before || '') + phrase[lang] + (after || '')) + trail;
    }
    // "Welcome back, {0}": the fixed words are translated, whatever fills the hole is kept.
    const collapsed = core.replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ');
    for (const { entry, holes, re } of patterns) {
      const hit = collapsed.match(re);
      if (!hit || !entry[lang]) continue;
      if (holes.some((h, i) => h.kind === 'c' && !isCode(hit[i + 1]))) continue;
      return lead + entry[lang].replace(/\{(\d+)(?::[a-z])?\}/g, (_, n) => {
        const at = holes.findIndex((h) => h.n === Number(n));
        if (at < 0) return '';
        return holes[at].kind === 't' ? translate(hit[at + 1], lang) : hit[at + 1];
      }) + trail;
    }
    // "Home | ManiVault", "Lab · Group 6 · FD Calculator Module", and several server messages joined with " • ":
    // each part on its own.
    if (/\s[|·•]\s/.test(core)) {
      return lead + core.split(/(\s[|·•]\s)/).map((part, i) => (i % 2 ? part : translate(part, lang))).join('') + trail;
    }
    if (!termPattern) return text;

    const spans = protectedSpans(core);
    let out = '';
    let last = 0;
    let leftover = false; // an English word that no glossary term covers
    const checkGap = (from, to) => {
      for (const w of core.slice(from, to).matchAll(/\p{Script=Latin}+/gu)) {
        const at = from + w.index;
        if (!spans.some(([a, b]) => at >= a && at < b)) leftover = true;
      }
    };
    termPattern.lastIndex = 0;
    for (const m of core.matchAll(termPattern)) {
      const s = m.index;
      const e = s + m[0].length;
      // A term may contain a protected token it names itself (e.g. "FD account"), but must
      // never cut through one (e.g. the "FD" inside FD001000005).
      if (spans.some(([a, b]) => (s > a && s < b) || (e > a && e < b))) continue;
      const entry = termIndex.get(normalize(m[0]));
      if (!entry || !entry[lang]) continue;
      checkGap(last, s);
      out += core.slice(last, s) + entry[lang];
      last = e;
    }
    checkGap(last, core.length);
    // A sentence is shown either fully translated or fully in English, never half and half.
    if (leftover || last === 0) return text;
    out += core.slice(last);
    return lead + tidy(out, lang) + trail;
  }

  // ---- Browser part ---------------------------------------------------------------------

  if (typeof document === 'undefined') {
    return { load, translate, protectedSpans };
  }

  // Gap report: messages shown in another language that the glossary doesn't cover. During testing they are
  // listed once each in the console ("[i18n] not in the glossary") and by BankI18n.missing().
  const MESSAGE_PLACES = '.err-text, .alert, [role="alert"], [role="status"], .hint, .sub, label, button, legend, h1, h2, h3, dialog, th';
  const missing = new Map(); // "lang|text" -> { lang, text }
  function noteMissing(text, el) {
    if (current === 'en') return;
    const core = text.replace(/\s+/g, ' ').trim();
    if (!core || isCode(core) || !/\p{Script=Latin}{2,}/u.test(core)) return;
    if (el && !(el.closest && el.closest(MESSAGE_PLACES))) return; // data in tables and lists is not a message
    const spans = protectedSpans(core);
    const latin = [...core.matchAll(/\p{Script=Latin}{2,}/gu)].some((w) => !spans.some(([a, b]) => w.index >= a && w.index < b));
    if (!latin) return;
    const key = `${current}|${core}`;
    if (missing.has(key)) return;
    missing.set(key, { lang: current, text: core });
    if (typeof console !== 'undefined') console.warn(`[i18n] not in the glossary (${current}): ${core}`);
  }

  const originals = new WeakMap(); // Text node -> { source, shown }
  const attrOriginals = new WeakMap(); // Element -> { [attr]: { source, shown } }
  let current = 'en';

  function readHashLang() {
    const params = new URLSearchParams(location.hash.slice(1));
    const lang = params.get('lang');
    if (!lang) return null;
    // Remove only our parameter; other apps read #token=... from the same hash.
    params.delete('lang');
    const rest = params.toString();
    history.replaceState(null, '', location.pathname + location.search + (rest ? `#${rest}` : ''));
    return lang;
  }

  function storedLang() {
    try { return localStorage.getItem(STORAGE_KEY); } catch { return null; }
  }

  function storeLang(lang) {
    try { localStorage.setItem(STORAGE_KEY, lang); } catch { /* private mode: per page only */ }
  }

  function excluded(el) {
    for (let node = el; node && node.nodeType === 1; node = node.parentElement) {
      if (SKIP_TAGS.has(node.tagName.toUpperCase())) return true;
      if (node.getAttribute('translate') === 'no' || node.classList.contains('notranslate')) return true;
      if (node.isContentEditable) return true;
    }
    return false;
  }

  function translateTextNode(node) {
    if (!node.parentElement || excluded(node.parentElement)) return;
    let record = originals.get(node);
    if (!record || node.data !== record.shown) {
      record = { source: node.data, shown: node.data }; // new or changed by the app
      originals.set(node, record);
    }
    const shown = translate(record.source, current);
    if (shown === record.source) noteMissing(record.source, node.parentElement);
    if (shown !== node.data) node.data = shown;
    record.shown = shown;
  }

  function translateAttributes(el) {
    if (excluded(el)) return;
    let records = attrOriginals.get(el);
    if (!records) { records = {}; attrOriginals.set(el, records); }
    const names = [...ATTRIBUTES];
    if (el.tagName === 'INPUT' && /^(button|submit|reset)$/i.test(el.type)) names.push('value');
    for (const name of names) {
      if (!el.hasAttribute(name)) continue;
      const value = el.getAttribute(name);
      let record = records[name];
      if (!record || value !== record.shown) record = records[name] = { source: value, shown: value };
      const shown = translate(record.source, current);
      if (shown === record.source && name !== 'value') noteMissing(record.source, null);
      if (shown !== value) el.setAttribute(name, shown);
      record.shown = shown;
    }
  }

  function translateTree(rootNode) {
    if (rootNode.nodeType === 3) { translateTextNode(rootNode); return; }
    if (rootNode.nodeType !== 1 && rootNode.nodeType !== 9) return;
    const start = rootNode.nodeType === 9 ? rootNode.body : rootNode;
    if (!start) return;
    if (start.nodeType === 1) translateAttributes(start);
    const walker = document.createTreeWalker(start, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      if (node.nodeType === 3) translateTextNode(node);
      else translateAttributes(node);
    }
  }

  function applyDirection() {
    const info = glossary.languages[current] || {};
    document.documentElement.lang = current;
    document.documentElement.dir = info.dir || 'ltr';
  }

  function setLanguage(lang) {
    current = glossary.languages[lang] ? lang : 'en';
    storeLang(current);
    applyDirection();
    translateTree(document);
    const title = document.querySelector('title');
    if (title) translateTree(title);
    const picker = document.getElementById('bank-lang-picker');
    if (picker) picker.value = current;
  }

  function addPicker() {
    const box = document.createElement('div');
    box.className = 'bank-lang';
    box.setAttribute('translate', 'no');
    box.innerHTML = '<label for="bank-lang-picker">🌐</label><select id="bank-lang-picker" aria-label="Language"></select>';
    const select = box.querySelector('select');
    for (const [code, info] of Object.entries(glossary.languages)) {
      const option = document.createElement('option');
      option.value = code;
      option.textContent = info.name;
      select.appendChild(option);
    }
    select.value = current;
    select.addEventListener('change', () => setLanguage(select.value));
    const style = document.createElement('style');
    style.textContent = `.bank-lang{position:fixed;bottom:12px;inset-inline-start:12px;z-index:2147483000;
      display:flex;gap:6px;align-items:center;background:#fff;color:#1f2937;border:1px solid #cbd5e1;
      border-radius:999px;padding:4px 10px;box-shadow:0 2px 8px rgba(0,0,0,.12);font:14px system-ui,sans-serif}
      .bank-lang select{border:0;background:transparent;font:inherit;color:inherit;cursor:pointer}`;
    document.head.appendChild(style);
    document.body.appendChild(box);
  }

  /** Links into the other front ends carry the language (alongside any #token=...). */
  function carryLanguageOnLinks() {
    document.addEventListener('click', (event) => {
      const link = event.target.closest && event.target.closest('a[href]');
      if (!link) return;
      let url;
      try { url = new URL(link.href, location.href); } catch { return; }
      if (url.origin === location.origin || !SIBLING_ORIGINS.includes(url.origin)) return;
      const params = new URLSearchParams(url.hash.slice(1));
      params.set('lang', current);
      url.hash = params.toString();
      link.href = url.toString();
    }, true);
  }

  function observe() {
    const observer = new MutationObserver((mutations) => {
      for (const m of mutations) {
        if (m.type === 'characterData') translateTextNode(m.target);
        else if (m.type === 'attributes') translateAttributes(m.target);
        else m.addedNodes.forEach(translateTree);
      }
    });
    observer.observe(document.documentElement, {
      subtree: true, childList: true, characterData: true,
      attributes: true, attributeFilter: [...ATTRIBUTES, 'value']
    });
  }

  function start() {
    if (!self.BANK_GLOSSARY) return;
    load(self.BANK_GLOSSARY);
    addPicker();
    setLanguage(current);
    observe();
    carryLanguageOnLinks();
  }

  // Read the language now, before the app's own scripts tidy up the URL hash.
  current = readHashLang() || storedLang() || 'en';
  if (self.BANK_GLOSSARY) load(self.BANK_GLOSSARY);
  applyDirection();
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();

  return {
    load, translate, protectedSpans, setLanguage, get language() { return current; },
    /** Messages shown since the page loaded that have no translation in the language they were shown in. */
    missing: () => [...missing.values()]
  };
});
