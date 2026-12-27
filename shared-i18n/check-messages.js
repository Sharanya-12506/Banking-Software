// Finds every validation, error, success and confirmation message a user can see, in the front ends and in the
// services' error responses, and checks each one is translated into every language. Run: node check-messages.js
// Exits non-zero when a message has no translation, and writes the full list to message-coverage.md.
//   node check-messages.js --list   also prints every message found
const fs = require('node:fs');
const path = require('node:path');
const i18n = require('./i18n.js');
const glossary = require('./glossary.js');

const root = path.resolve(__dirname, '..');
const languages = Object.keys(glossary.languages).filter((l) => l !== 'en');

// Front ends: Angular sources (inline templates included) and plain HTML/JS pages.
const FRONT_ENDS = [
  'banking-tech-lab-customer-module_Sharanya_final/frontend/src/app',
  'Group6_FD_ProductPricing_Integrated/Group6_FD_ProductPricing_Integrated/banking-frontend/src/app',
  'FD-Module-main/frontend'
];
// Services whose error messages reach the screen (shown as the server sent them).
const SERVICES = [
  'banking-tech-lab-customer-module_Sharanya_final/backend/src/main/java',
  'FD-Module-main/backend/fdservice/src/main/java',
  'Group6_FD_ProductPricing_Integrated/Group6_FD_ProductPricing_Integrated/product-service/src/main/java',
  'Group6_FD_ProductPricing_Integrated/Group6_FD_ProductPricing_Integrated/calculator-service/src/main/java'
];

function walk(dir, exts, out = []) {
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (!['node_modules', 'i18n', 'dist', 'target', '.angular'].includes(entry.name)) walk(full, exts, out);
    } else if (exts.some((e) => entry.name.endsWith(e)) && !entry.name.endsWith('.spec.ts')) {
      out.push(full);
    }
  }
  return out;
}

const found = new Map(); // message -> Set of "file:line"
function add(text, file, index, source) {
  let msg = text.replace(/\s+/g, ' ').trim();
  if (!msg || !/[A-Za-z]{2}/.test(msg)) return;
  if (/^[A-Z0-9_]+$/.test(msg)) return;          // a code, not a message
  if (/^[a-z][\w.-]*$/.test(msg)) return;        // an identifier or key
  if (/^(https?:|\/)/.test(msg)) return;
  if (/^[dMyHhmsa ,:.-]+$/.test(msg)) return;     // a date format such as 'd MMM y, HH:mm'
  const line = source.slice(0, index).split('\n').length;
  const where = `${path.relative(root, file).replace(/\\/g, '/')}:${line}`;
  if (!found.has(msg)) found.set(msg, new Set());
  found.get(msg).add(where);
}

/** A JS/TS string or template literal body, with ${...} turned into {0}, {1} ... holes. */
function literal(body) {
  let n = 0;
  return body.replace(/\$\{[^}]*\}/g, () => `{${n++}}`).replace(/\\'/g, "'").replace(/\\"/g, '"');
}

const STR = String.raw`'((?:[^'\\\n]|\\.)*)'|"((?:[^"\\\n]|\\.)*)"|` + '`((?:[^`\\\\]|\\\\.)*)`';
function strings(text) {
  return [...text.matchAll(new RegExp(STR, 'g'))].map((m) => literal(m[1] ?? m[2] ?? m[3] ?? ''));
}

/** The argument text of a JS/TS call whose "(" is at {@code open}, up to the matching ")" (quotes and `${}` aware). */
function jsCallArgs(src, open) {
  let depth = 0;
  let quote = null;
  for (let i = open; i < src.length; i++) {
    const ch = src[i];
    if (quote) {
      if (ch === '\\') { i++; continue; }
      if (ch === quote) quote = null;
      continue;
    }
    if (ch === "'" || ch === '"' || ch === '`') { quote = ch; continue; }
    if (ch === '(') depth++;
    if (ch === ')' && --depth === 0) return src.slice(open + 1, i);
  }
  return '';
}

function scanFrontEnd(file) {
  const src = fs.readFileSync(file, 'utf8');
  // 1. Template text of message elements: errors, banners, hints that report state, empty states.
  const tagText = /<(div|p|span|li|td)\b[^>]*class="[^"]*\b(err-text|alert|error|empty|muted)\b[^"]*"[^>]*>([^<]*?)<\/\1>/g;
  for (const m of src.matchAll(tagText)) {
    const inner = m[3];
    // {{ cond ? 'a' : 'b' }} inside a message element: each quoted branch is a message
    if (inner.includes('{{')) {
      const expr = inner.replace(/^[^{]*\{\{|\}\}[^}]*$/g, '');
      if (/['"`]/.test(expr)) for (const s of strings(expr)) add(s, file, m.index, src);
      else add(inner.replace(/\{\{[^}]*\}\}/g, '{0}'), file, m.index, src);
    } else {
      add(inner, file, m.index, src);
    }
  }
  // 2. Messages set from code: error.set('…'), message.set('…'), notice / ok / warn signals.
  for (const m of src.matchAll(/\b(\w*(?:[Ee]rror|[Mm]essage|[Nn]otice|[Mm]sg|[Ww]arn|[Ss]uccess|[Ii]nfo))\.set\(([^;]*?)\)\s*[;,}]/g)) {
    for (const s of strings(m[2])) add(s, file, m.index, src);
  }
  // 3. Field message maps: [messages]="{ required: '…', pattern: '…' }" and validators returning a message.
  for (const m of src.matchAll(/\b(required|minlength|maxlength|min|max|pattern|email|mismatch|customerId|format|invalid|date|range)\s*:\s*('(?:[^'\\]|\\.)*')/g)) {
    for (const s of strings(m[2])) add(s, file, m.index, src);
  }
  // 4. Helper calls that carry a message: fail('field', '…'), this.act(…, '…'), and the browser's own pop-ups
  //    confirm / prompt / alert (passed through inLanguage(), since the engine can't see them).
  for (const m of src.matchAll(/\b(fail|act|run|confirmed|confirm|alert|prompt|toast|inLanguage)\(/g)) {
    const args = jsCallArgs(src, m.index + m[0].length - 1);
    for (const s of strings(args)) if (/\s/.test(s) && /[a-z]/.test(s)) add(s, file, m.index, src);
  }
  // 5. Confirmation pop-ups: title / message / confirmLabel / reasonLabel.
  for (const m of src.matchAll(/\b(title|message|confirmLabel|reasonLabel)\s*:\s*([^,\n]+)/g)) {
    for (const s of strings(m[2])) if (/\s/.test(s)) add(s, file, m.index, src);
  }
  // 6. Messages built in helpers: return '…' / return `…` inside functions named *Message / *Error / *Hint.
  for (const fn of src.matchAll(/(?:function\s+|\b)(\w*(?:Message|Error|error|message|Hint|hint))\s*\([^)]*\)\s*(?::\s*[\w|<> ]+)?\s*\{([\s\S]*?)\n\}/g)) {
    for (const m of fn[2].matchAll(/return\s+([^;]+);/g)) for (const s of strings(m[1])) if (/\s/.test(s)) add(s, file, fn.index, src);
    for (const m of fn[2].matchAll(/case\s+'[^']+'\s*:\s*return\s+([^;]+);/g)) for (const s of strings(m[1])) add(s, file, fn.index, src);
  }
}

/** Splits Java source text at top-level separators (commas or plus signs), keeping strings and brackets whole. */
function splitTop(text, sep) {
  const parts = [];
  let depth = 0, cur = '', inStr = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inStr) { cur += ch; if (ch === '\\') { cur += text[++i] ?? ''; } else if (ch === '"') inStr = false; continue; }
    if (ch === '"') { inStr = true; cur += ch; continue; }
    if ('([{'.includes(ch)) depth++;
    if (')]}'.includes(ch)) depth--;
    if (ch === sep && depth === 0) { parts.push(cur); cur = ''; continue; }
    cur += ch;
  }
  parts.push(cur);
  return parts.map((p) => p.trim());
}

/** The argument list of a call whose "(" is at {@code open}: the text up to the matching ")". */
function callArgs(src, open) {
  let depth = 0, inStr = false;
  for (let i = open; i < src.length; i++) {
    const ch = src[i];
    if (inStr) { if (ch === '\\') i++; else if (ch === '"') inStr = false; continue; }
    if (ch === '"') { inStr = true; continue; }
    if (ch === '(') depth++;
    if (ch === ')' && --depth === 0) return src.slice(open + 1, i);
  }
  return '';
}

/** A Java string expression: "a" + x + "b" -> "a{0}b"; String.format("%s") -> {0}. Null when it has no text. */
function javaMessage(expr) {
  let n = 0;
  const pieces = splitTop(expr, '+');
  if (!pieces.some((p) => /^"/.test(p))) return null;
  return pieces.map((p) => {
    const lit = p.match(/^"((?:[^"\\]|\\.)*)"$/);
    return lit ? lit[1].replace(/\\"/g, '"').replace(/\\n/g, ' ') : `{${n++}}`;
  }).join('').replace(/%s|%d/g, () => `{${n++}}`);
}

// Start-up configuration errors and internal checks no customer or officer ever sees.
const INTERNAL = /jwt|secret|SHA-256|JVM|SMTP_HOST|must contain at least 32|disagree with the calculated quote|disagrees with planned balance|is not set$|is not available|\{\}|penalty settings must be|Unsupported currency decimals|FD_GL_ACCOUNTS|reference and subject are required|Invalid internal key/i;

function scanService(file) {
  const src = fs.readFileSync(file, 'utf8');
  const take = (expr, index) => {
    const msg = expr && javaMessage(expr);
    if (msg && /\s/.test(msg) && !INTERNAL.test(msg)) add(msg, file, index, src);
  };
  // throw new XxxException("…" + x + "…", CODE): the first argument is the message
  for (const m of src.matchAll(/new\s+(\w*(?:Exception|Error))\s*\(/g)) {
    if (/^(RuntimeException|UnsupportedOperationException|NullPointerException)$/.test(m[1])) continue;
    take(splitTop(callArgs(src, m.index + m[0].length - 1), ',')[0], m.index);
  }
  // bean validation messages
  for (const m of src.matchAll(/message\s*=\s*"((?:[^"\\]|\\.)*)"/g)) add(m[1], file, m.index, src);
  // messages kept in constants: ..._MESSAGE = "…"
  for (const m of src.matchAll(/\b[A-Z_]*MESSAGE\s*=\s*\n?\s*("(?:[^"\\]|\\.)*"(?:\s*\+\s*"(?:[^"\\]|\\.)*")*)/g)) take(m[1], m.index);
  // error-response helpers: ApiResponse.error("…"), new ErrorResponse("CODE", "…"), body.put("message", "…")
  for (const m of src.matchAll(/(?:\.error|ErrorResponse|put)\s*\(/g)) {
    const args = splitTop(callArgs(src, m.index + m[0].length - 1), ',');
    if (m[0].startsWith('put') && args[0] !== '"message"') continue;
    take(args.length > 1 && /^"[A-Z_]+"$/.test(args[0]) || m[0].startsWith('put') ? args[1] : args[0], m.index);
  }
  // factories such as OtpException: new X(CODE, HttpStatus.X, "…")
  for (const m of src.matchAll(/HttpStatus\.\w+\s*,\s*\n?\s*("(?:[^"\\]|\\.)*"(?:\s*\+\s*"(?:[^"\\]|\\.)*")*)\s*\)/g)) take(m[1], m.index);
}

for (const dir of FRONT_ENDS) for (const f of walk(path.join(root, dir), ['.ts', '.html', '.js'])) scanFrontEnd(f);
for (const dir of SERVICES) for (const f of walk(path.join(root, dir), ['.java'])) scanService(f);

// Messages built from a fixed set of words: each real variant is checked instead of the template.
const VARIANTS = {
  '{0} for {1} {2}.': ['SB000123 for Asha Rao approved.', 'SB000123 for Asha Rao rejected.', 'SB000123 for Asha Rao closed.',
    'SB000123 for Asha Rao kept open; the customer will see your reason.'],
  '{0} saved.': ['Name saved.', 'Address saved.', 'Contact saved.', 'KYC document saved.', 'Internal identification saved.'],
  '{0} "{1}" created.': ['BANK_OFFICER "ravi" created.', 'ADMIN "ravi" created.'],
  'Allowed: {0} to {1} {2}.': ['Allowed: 1 to 120 months.', 'Allowed: 7 to 3650 days.', 'Allowed: 1 to 10 years.'],
  'A customer cannot be activated until their KYC is complete. Missing: {0}': [
    'A customer cannot be activated until their KYC is complete. Missing: an address, a mobile number, an email address, a proof of ID'],
  'The email address and phone number do not match the ones the bank has on record.{0}': [
    'The email address and phone number do not match the ones the bank has on record. Use the details the bank holds for you, or ask your branch to update them.'],
  'The email address does not match the one the bank has on record.{0}': [
    'The email address does not match the one the bank has on record. Use the details the bank holds for you, or ask your branch to update them.'],
  'The phone number does not match the one the bank has on record.{0}': [
    'The phone number does not match the one the bank has on record. Use the details the bank holds for you, or ask your branch to update them.'],
  'This {0} is already registered to another customer': ['This mobile number is already registered to another customer'],
  'Moved forward {0} day{1} to 00:00:00; end of day ran for every day passed.': [
    'Moved forward 1 day to 00:00:00; end of day ran for every day passed.',
    'Moved forward 3 days to 00:00:00; end of day ran for every day passed.'],
  "Close {0}? Interest to date is credited and the balance {1}. This can't be undone.": [
    "Close SB000123? Interest to date is credited and the balance paid out in cash. This can't be undone.",
    "Close SB000123? Interest to date is credited and the balance moved to SB000456. This can't be undone."]
};

// A message counts as translated when the engine turns it into each language (a sample value fills each hole).
i18n.load(glossary);
const sample = (msg) => msg.replace(/\{(\d+)\}/g, (_, n) => ['CUST00000042', '2026-10-27', '3', 'FDLAB1'][Number(n) % 4]);
const rows = [...found.entries()].sort((a, b) => a[0].localeCompare(b[0]));
const missing = [];
for (const [msg, where] of rows) {
  const texts = VARIANTS[msg] || [sample(msg)];
  const gaps = languages.filter((lang) => texts.some((text) => i18n.translate(text, lang) === text));
  if (gaps.length) missing.push({ msg, where: [...where], gaps });
}

const lines = [
  '# Message coverage',
  '',
  `Generated by \`node check-messages.js\`: ${rows.length} user-facing messages found in the front ends and the`,
  `services' error responses; ${missing.length} without a translation in every language.`,
  '',
  '| Message | Where | Missing in |',
  '|---|---|---|'
];
for (const [msg, where] of rows) {
  const gap = missing.find((m) => m.msg === msg);
  lines.push(`| ${msg.replace(/\|/g, '\\|')} | ${[...where].slice(0, 2).join(', ')}${where.size > 2 ? ` (+${where.size - 2})` : ''} | ${gap ? gap.gaps.join(', ') : '—'} |`);
}
fs.writeFileSync(path.join(__dirname, 'message-coverage.md'), lines.join('\n') + '\n');

if (process.argv.includes('--list')) for (const [msg] of rows) console.log(msg);
if (missing.length) {
  console.error(`Untranslated messages (${missing.length} of ${rows.length}):`);
  for (const m of missing) console.error(`  - "${m.msg}" [${m.gaps.join(',')}] ${m.where[0]}`);
  process.exit(1);
}
console.log(`Messages OK: all ${rows.length} user-facing messages are translated into ${languages.join(', ')}.`);
