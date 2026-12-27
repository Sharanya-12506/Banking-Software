/**
 * Browser pop-ups (confirm, prompt) are not part of the page, so the translation engine (public/i18n/i18n.js) never
 * sees them. Pass their text through this first: it comes back in the language picked on the page (from the shared
 * glossary), or unchanged in English.
 */
export function inLanguage(text: string): string {
  const engine = (globalThis as { BankI18n?: { translate(text: string, lang: string): string; language: string } }).BankI18n;
  return engine ? engine.translate(text, engine.language) : text;
}
