// Renders the Play Store screenshots: frame.html around every captured screen, per language.
//   node marketing/store-screenshots/render.js            → every language
//   node marketing/store-screenshots/render.js en tr      → only these
// Output: out/<lang>/NN-<shot>.jpg, 1080x1920 (JPEG keeps the repository small; Play takes JPEG or PNG).
// A screen that was not captured is left out.
const fs = require('fs');
const http = require('http');
const path = require('path');
const { chromium } = require('playwright');

const DIR = __dirname;
// The order they appear in on Google Play: the first two or three are what most people see.
const SHOTS = ['rehearse', 'hide', 'handsfree', 'import', 'studio', 'practice', 'cast'];
const LANGS = ['en', 'tr', 'es', 'de', 'fr', 'pt', 'it'];

// The page reads the screen back from a canvas, which a file:// page may not do: serve the folder.
function serve() {
  const server = http.createServer((request, response) => {
    const file = path.join(DIR, decodeURIComponent(new URL(request.url, 'http://x').pathname));
    if (!file.startsWith(DIR) || !fs.existsSync(file)) {
      response.writeHead(404).end();
      return;
    }
    const type = file.endsWith('.html') ? 'text/html; charset=utf-8' : 'image/png';
    response.writeHead(200, { 'Content-Type': type });
    fs.createReadStream(file).pipe(response);
  });
  return new Promise(resolve => server.listen(0, '127.0.0.1', () => resolve(server)));
}

(async () => {
  const langs = process.argv.length > 2 ? process.argv.slice(2) : LANGS;
  const server = await serve();
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  for (const lang of langs) {
    const out = path.join(DIR, 'out', lang);
    fs.rmSync(out, { recursive: true, force: true });
    fs.mkdirSync(out, { recursive: true });
    let number = 0;
    for (const shot of SHOTS) {
      if (!fs.existsSync(path.join(DIR, 'screens', lang, `${shot}.png`))) {
        console.log(`${lang}/${shot}: no screen, left out`);
        continue;
      }
      await page.goto(`${base}/frame.html?lang=${lang}&shot=${shot}`);
      await page.evaluate(() => window.ready);
      await page.evaluate(() => document.fonts.ready);
      const file = path.join(out, `${String(++number).padStart(2, '0')}-${shot}.jpg`);
      await page.screenshot({ path: file, type: 'jpeg', quality: 94 });
      console.log(file);
    }
  }
  await browser.close();
  server.close();
})();
