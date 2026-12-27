# Languages (English, Hindi, Japanese, Arabic)

Glossary-based translation for the portal (4200), FD pages (3000) and FD calculator (4201).
No translation service is used: every translated word comes from `glossary.js`.

| File | What it is |
|---|---|
| `glossary.js` | The single glossary. Rows are `[English, Hindi, Japanese, Arabic]`. |
| `i18n.js` | The engine: translates the page, adds the 🌐 language picker, carries the language between apps. |
| `check-glossary.js` | Checks the business rules below. |
| `test-i18n.js` | Engine tests. |
| `check-messages.js` | Finds every validation, error, success and confirmation message in the front ends and the services' error responses, and fails if one has no translation in every language. Writes the full list to `message-coverage.md`. |
| `sync.js` | Runs the check, then copies `i18n.js` and `glossary.js` into each app. |

## Adding or changing a word

1. Edit `glossary.js` here (never the copies inside the apps).
   - `phrases`: a whole label, button, heading or message. Only translated when it is the entire text.
   - `terms`: a banking keyword that may also be translated inside sentences. Don't put everyday
     words here ("Home", "Open"), or they would be translated inside names and addresses.
2. Run `node test-i18n.js`, then `node sync.js` (it runs `check-glossary.js` and `check-messages.js` first and
   copies nothing if either fails). The apps pick up the files without a rebuild.

## Messages (validation, errors, confirmations)

- A new message in an app or a service needs a glossary row before `node sync.js` passes: run
  `node check-messages.js` to see which are missing (`--list` prints every message found).
- A part that changes (a name, number, date or code) is a hole: `{0}` keeps it as it is, `{0:c}` only matches
  code-like text, `{0:t}` is translated too (e.g. a field name in "{0:t} saved.").
- Browser pop-ups (`confirm`, `prompt`) are not part of the page: pass their text through `inLanguage()`
  (portal `core/i18n.ts`) so they follow the chosen language.
- While testing in Hindi, Japanese or Arabic, any message the glossary doesn't cover is logged once in the
  browser console as `[i18n] not in the glossary (hi): …`, and `BankI18n.missing()` lists them all.

## Business rules

- Account numbers, product/rate codes, currency codes, capitalised status codes, amounts,
  percentages, dates, emails, URLs and API paths are never translated. Digits stay 0-9.
- Only what is displayed changes. Values sent to the services (form inputs, `<option value>`) stay as they are.
- One approved translation per term; acronyms such as FD, KYC and OTP are kept in every language.
- Anything missing from the glossary is shown in English.
- Mark data that must never be translated with `translate="no"` or `class="notranslate"`.
- Arabic switches the page to right-to-left.
