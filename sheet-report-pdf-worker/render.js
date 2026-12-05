// Usage: node render.js <input.html> <output.pdf>
// Exit codes: 0 ok, 3 no usable browser (not retryable), 4 render failure (retryable).
const { chromium } = require('playwright');
const fs = require('fs');

async function launch() {
  const attempts = [
    () => chromium.launch(),                       // browser downloaded by `npx playwright install chromium`
    () => chromium.launch({ channel: 'chrome' }),  // an installed Google Chrome, no download needed
    () => chromium.launch({ channel: 'msedge' }),
  ];
  for (const attempt of attempts) {
    try { return await attempt(); } catch { /* try the next one */ }
  }
  return null;
}

(async () => {
  const [input, output] = process.argv.slice(2);
  if (!input || !output) { console.error('usage: node render.js <input.html> <output.pdf>'); process.exit(4); }
  const browser = await launch();
  if (!browser) {
    console.error('No browser available for PDF rendering. Install Google Chrome, or run: npx playwright install chromium');
    process.exit(3);
  }
  try {
    const page = await browser.newPage();
    // The report HTML is self-contained; never let it reach the network.
    await page.route('**/*', route => (/^(https?|ftp):/i.test(route.request().url()) ? route.abort() : route.continue()));
    await page.setContent(fs.readFileSync(input, 'utf8'), { waitUntil: 'load', timeout: 30000 });
    await page.evaluate(() => document.fonts.ready);
    await page.pdf({ path: output, format: 'Letter', printBackground: true, margin: { top: '16mm', bottom: '16mm', left: '14mm', right: '14mm' } });
    console.log('rendered', output);
  } catch (e) {
    console.error('Render failed: ' + (e && e.message ? e.message : e));
    process.exit(4);
  } finally {
    await browser.close().catch(() => {});
  }
})();
