// Copies the translation engine and glossary into every front end's static folder.
// Run after editing glossary.js or i18n.js: node sync.js
// The glossary and the message coverage are checked first; nothing is copied if either fails.
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const here = __dirname;
const root = path.resolve(here, '..');
const targets = [
  'FD-Module-main/frontend/i18n',                                                        // FD pages (3000)
  'banking-tech-lab-customer-module_Sharanya_final/frontend/public/i18n',                // portal (4200)
  'Group6_FD_ProductPricing_Integrated/Group6_FD_ProductPricing_Integrated/banking-frontend/public/i18n' // calculator (4201)
];

execFileSync(process.execPath, [path.join(here, 'check-glossary.js')], { stdio: 'inherit' });
// Every validation and error message the apps can show must be translated; see message-coverage.md.
execFileSync(process.execPath, [path.join(here, 'check-messages.js')], { stdio: 'inherit' });

for (const target of targets) {
  const dir = path.join(root, target);
  fs.mkdirSync(dir, { recursive: true });
  for (const file of ['i18n.js', 'glossary.js']) {
    fs.copyFileSync(path.join(here, file), path.join(dir, file));
  }
  console.log(`copied to ${target}`);
}
