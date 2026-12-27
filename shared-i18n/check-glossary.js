// Checks glossary.js against the translation business rules. Run: node check-glossary.js
// Exits non-zero (and sync.js refuses to copy) when a rule is broken.
const glossary = require('./glossary.js');

const languages = Object.keys(glossary.languages).filter((l) => l !== 'en');
const problems = [];

// Data that must read the same in every language: numbers, amounts, percentages, emails,
// acronyms and codes (FD, KYC, FDA_ID, A1234567) and the never-translate names.
function lockedTokens(text) {
  const found = new Set();
  const patterns = [
    /[\w.+-]+@[\w-]+(\.[\w-]+)+/g,
    /\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b/g,
    /\b(?=[A-Z0-9]*\d)[A-Z][A-Z0-9]+\b/g,
    /\b[A-Z]{2,}\b/g,
    /\d[\d,]*(\.\d+)?/g
  ];
  for (const pattern of patterns) for (const m of text.matchAll(pattern)) found.add(m[0]);
  for (const word of glossary.keep) if (text.includes(word)) found.add(word);
  return found;
}

const seen = new Map(); // normalized English -> [list, entry]
for (const list of ['terms', 'phrases']) {
  for (const entry of glossary[list]) {
    const where = `${list}: "${entry.en}"`;
    for (const lang of languages) {
      if (!entry[lang] || !entry[lang].trim()) {
        problems.push(`${where} has no ${lang} translation`);
        continue;
      }
      const holes = (text) => [...text.matchAll(/\{(\d+)(?::[a-z])?\}/g)].map((m) => m[1]).sort().join(',');
      if (holes(entry.en) !== holes(entry[lang])) {
        problems.push(`${where}: ${lang} "${entry[lang]}" must use the same {0}, {1} ... holes`);
      }
      for (const token of lockedTokens(entry.en)) {
        if (!entry[lang].includes(token)) problems.push(`${where}: ${lang} "${entry[lang]}" drops "${token}"`);
      }
    }
    const key = entry.en.replace(/\s+/g, ' ').trim().toLowerCase();
    const earlier = seen.get(key);
    if (earlier && earlier[0] === list) {
      problems.push(`${where} is listed twice in ${list}`);
    } else if (earlier) {
      for (const lang of languages) {
        if (earlier[1][lang] !== entry[lang]) {
          problems.push(`"${entry.en}" has two ${lang} translations: "${earlier[1][lang]}" (terms) / "${entry[lang]}" (phrases)`);
        }
      }
    }
    seen.set(key, [list, entry]);
  }
}

if (problems.length) {
  console.error(`Glossary check failed (${problems.length}):\n  - ${problems.join('\n  - ')}`);
  process.exit(1);
}
console.log(`Glossary OK: ${glossary.terms.length} terms, ${glossary.phrases.length} phrases, `
  + `languages ${Object.keys(glossary.languages).join(', ')}.`);
