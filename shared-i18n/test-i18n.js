// Engine tests: run with `node test-i18n.js`.
const assert = require('node:assert/strict');
const i18n = require('./i18n.js');
const glossary = require('./glossary.js');

i18n.load(glossary);
const t = i18n.translate;
let passed = 0;
function check(name, fn) {
  fn();
  passed++;
  console.log(`ok - ${name}`);
}

check('English is returned unchanged', () => {
  assert.equal(t('Open Fixed Deposit Account', 'en'), 'Open Fixed Deposit Account');
});

check('a whole phrase uses its glossary translation', () => {
  assert.equal(t('Open Fixed Deposit Account', 'hi'), 'सावधि जमा खाता खोलें');
  assert.equal(t('Open Fixed Deposit Account', 'ja'), '定期預金口座の開設');
  assert.equal(t('Open Fixed Deposit Account', 'ar'), 'فتح حساب وديعة لأجل');
});

check('matching ignores case and extra spaces, and keeps surrounding whitespace', () => {
  assert.equal(t('  open   ACCOUNT ', 'hi'), '  खाता खोलें ');
});

check('label decorations (required star, arrows, colon) are kept', () => {
  assert.equal(t('Principal Amount *', 'hi'), 'मूलधन राशि *');
  assert.equal(t('← Portal', 'ja'), '← ポータル');
  assert.equal(t('FD calculator ↗', 'ar'), 'حاسبة FD ↗');
  assert.equal(t('Selected add-ons:', 'hi'), 'चुने गए अतिरिक्त लाभ:');
});

check('terms are translated inside a sentence only when every word is covered', () => {
  assert.equal(t('fixed deposit interest', 'hi'), 'सावधि जमा ब्याज');
  // "Your" and "was renewed" are not in the glossary: the sentence stays wholly English, never half and half.
  assert.equal(t('Your fixed deposit was renewed', 'hi'), 'Your fixed deposit was renewed');
});

check('a phrase with {0} holes translates the fixed words and keeps what fills the holes', () => {
  assert.equal(t('Welcome back, sharanya', 'hi'), 'आपका फिर से स्वागत है, sharanya');
  assert.equal(t('Page 2 of 9 · 85 in total', 'ja'), '2 / 9 ページ · 全85件');
  assert.equal(t('Welcome back, Ana.', 'ar'), 'مرحبًا بعودتك، Ana');
  assert.equal(t('Welcome back, ', 'en'), 'Welcome back, ');
  // {0:c} holes only take codes (a digit or a capitalised code), so ordinary text is never half-translated.
  assert.equal(t('Customer CUST0042', 'hi'), 'ग्राहक CUST0042');
  assert.equal(t('Customer details', 'hi'), 'Customer details');
  assert.equal(t('Savings Account - US Dollar', 'hi'), 'Savings Account - US Dollar');
  assert.equal(t('Accounts in INR', 'ja'), 'INRの口座');
  // {0:t} holes are translated too.
  assert.equal(t('Maturity amount after 12 months', 'hi'), '12 महीने के बाद परिपक्वता राशि');
});

check('account numbers and codes are never translated', () => {
  const text = 'Rate LAB1-GENERAL belongs to product FDLAB1, not FD001';
  for (const lang of ['hi', 'ja', 'ar']) {
    const out = t(text, lang);
    for (const code of ['LAB1-GENERAL', 'FDLAB1', 'FD001']) assert.ok(out.includes(code), `${lang}: ${out}`);
  }
  assert.ok(t('FD001000005', 'hi') === 'FD001000005');
  assert.ok(t('Account SB0010000001 interest', 'ja').includes('SB0010000001'));
});

check('a term never cuts through an account number', () => {
  // "FD account" is a term, but FD001000005 must stay whole.
  assert.ok(t('FD001000005 account', 'hi').startsWith('FD001000005 '));
});

check('amounts, percentages, currency codes and dates keep their exact form and 0-9 digits', () => {
  const text = 'Interest 1,23,456.78 INR at 7.50% from 2028-01-01, principal ₹25,000';
  for (const lang of ['hi', 'ja', 'ar']) {
    const out = t(text, lang);
    for (const token of ['1,23,456.78', 'INR', '7.50%', '2028-01-01', '₹25,000']) {
      assert.ok(out.includes(token), `${lang} lost ${token}: ${out}`);
    }
    assert.ok(!/[०-९٠-٩]/.test(out), `${lang} used non-Latin digits: ${out}`);
  }
});

check('status codes and snake-case codes stay as they are', () => {
  assert.equal(t('ACTIVE', 'hi'), 'ACTIVE');
  assert.ok(t('category SENIOR_CITIZEN', 'ja').includes('SENIOR_CITIZEN'));
});

check('names kept by the glossary are never translated', () => {
  assert.equal(t('Welcome to ManiVault', 'ja'), 'ManiVaultへようこそ');
  assert.ok(t('ManiVault account', 'hi').startsWith('ManiVault '));
});

check('everyday words are only translated as a whole label, not inside data', () => {
  // "Home" and "Open" are phrases, not terms: an address or name keeps them.
  assert.equal(t('Home', 'hi'), 'होम');
  assert.equal(t('12 Home Street', 'hi'), '12 Home Street');
  assert.equal(t('Open Market Road', 'ar'), 'Open Market Road');
});

check('emails and URLs are untouched', () => {
  const out = t('Contact admin@bank.example via http://localhost:4200/account', 'hi');
  assert.ok(out.includes('admin@bank.example') && out.includes('http://localhost:4200/account'), out);
});

check('Japanese joins translated words without spaces', () => {
  assert.equal(t('fixed deposit interest', 'ja'), '定期預金利息');
});

check('a curly apostrophe matches a straight one in the glossary', () => {
  assert.equal(t('Bank-wide fixed deposit figures, and any customer\u2019s portfolio.', 'hi'), t("Bank-wide fixed deposit figures, and any customer's portfolio.", 'hi'));
});

check('an unknown language falls back to English', () => {
  assert.equal(t('Open account', 'xx'), 'Open account');
});

check('API paths and service names are not translated', () => {
  assert.equal(t('fd-service · POST /fd-accounts', 'hi'), 'fd-service · POST /fd-accounts');
  assert.ok(t('built by the product-service team', 'ja').includes('product-service'));
  assert.equal(t('Dr/Cr', 'hi'), 'नामे/जमा');
});

check('text joined by | or · is translated part by part', () => {
  assert.equal(t('Home | ManiVault', 'hi'), 'होम | ManiVault');
  assert.equal(t('Banking Technology Lab (CSF 3142) · Group 6 · FD Calculator Module', 'ja'),
    '銀行テクノロジーラボ (CSF 3142) · Group 6 · FD計算ツールモジュール');
});

check('validation messages are translated, with or without a final full stop', () => {
  assert.equal(t('Enter your username', 'hi'), 'अपना उपयोगकर्ता नाम दर्ज करें');
  assert.equal(t('Enter your password', 'ja'), 'パスワードを入力してください');
  assert.equal(t('Passwords do not match', 'ar'), t('Passwords do not match.', 'ar'));
  assert.equal(t('Invalid username or password', 'ar'), 'اسم المستخدم أو كلمة المرور غير صحيحة');
});

check('messages with a variable part keep it unchanged and in place', () => {
  assert.equal(t('Username must be between 3 and 50 characters', 'hi'), 'उपयोगकर्ता नाम 3 से 50 वर्णों के बीच होना चाहिए');
  assert.equal(t('Too many failed login attempts. Try again in 3 minutes.', 'ja'), 'ログインの失敗が多すぎます。3分後にもう一度お試しください。');
  assert.equal(t('Customer not found: CUST00000042', 'ar'), 'لم يتم العثور على العميل: CUST00000042');
  assert.equal(t("Username 'priya_k' is already registered", 'hi'), "उपयोगकर्ता नाम 'priya_k' पहले से पंजीकृत है");
  assert.equal(t('We sent a 6-digit code to a***@gmail.com. It expires in 10 minutes.', 'ja'),
    'a***@gmail.comに6桁のコードを送信しました。有効期限は10分です。');
  assert.equal(t('Resend code in 42s', 'ar'), 'إعادة إرسال الرمز بعد 42 ث');
});

check('amounts in any currency keep their symbol, code and decimals', () => {
  assert.equal(t('The minimum deposit is ¥100,000', 'ja'), '最低預入額は ¥100,000 です');
  assert.equal(t('Minimum deposit for FD-KWD is 100.000 KWD.', 'hi'), 'FD-KWD के लिए न्यूनतम जमा 100.000 KWD है।');
  assert.equal(t('JPY amounts can\'t have decimals', 'ar'), 'لا يمكن أن تحتوي مبالغ JPY على كسور عشرية');
  assert.equal(t('Fees for FD-INR', 'hi'), 'FD-INR के शुल्क');
});

check('a translated hole: the sentence a service appends is translated too', () => {
  assert.equal(t('The phone number does not match the one the bank has on record. Use the details the bank holds for you, or ask your branch to update them.', 'hi'),
    'फ़ोन नंबर बैंक के रिकॉर्ड में दर्ज नंबर से मेल नहीं खाता। बैंक के पास दर्ज अपने विवरण का उपयोग करें, या अपनी शाखा से उन्हें अपडेट करने के लिए कहें।');
  assert.equal(t('Name saved.', 'ja'), '氏名を保存しました。');
});

check('several server messages joined with • are translated one by one', () => {
  assert.equal(t('Username is required • Password is required', 'hi'), 'उपयोगकर्ता नाम आवश्यक है • पासवर्ड आवश्यक है');
});

check('a message missing from the glossary stays English (and is reported in the browser)', () => {
  assert.equal(t('This message is not in the glossary', 'hi'), 'This message is not in the glossary');
});

check('Arabic is right to left', () => {
  assert.equal(glossary.languages.ar.dir, 'rtl');
});

console.log(`\n${passed} passed`);
