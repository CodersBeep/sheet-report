const { chromium } = require('playwright');
const fs = require('fs');

(async () => {
  const input = process.argv[2];
  const output = process.argv[3];
  const html = fs.readFileSync(input, 'utf8');
  const browser = await chromium.launch();
  const page = await browser.newPage();
  await page.setContent(html, { waitUntil: 'networkidle' });
  await page.pdf({ path: output, format: 'A4' });
  await browser.close();
  console.log('rendered', output);
})();