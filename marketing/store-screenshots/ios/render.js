// Renders the App Store screenshots (iPhone 6.9", 1320x2868) from the captured screens.
//   node marketing/store-screenshots/ios/render.js        → every language
//   node marketing/store-screenshots/ios/render.js tr     → only this one
const fs = require('fs');
const http = require('http');
const path = require('path');
const { chromium } = require('playwright');

const DIR = __dirname;
const FONTS = path.join(DIR, '../../../app/src/main/assets/fonts');
// The order on the App Store: the first three show in the search results.
const SHOTS = ['rehearsal', 'ready', 'add', 'tools', 'memorize', 'voices'];
const LANGS = ['en', 'tr'];

function serve() {
  const server = http.createServer((request, response) => {
    const name = path.normalize(decodeURIComponent(new URL(request.url, 'http://x').pathname));
    const file = name.startsWith('/fonts/') ? path.join(FONTS, name.slice(7)) : path.join(DIR, name);
    if (!fs.existsSync(file)) {
      response.writeHead(404).end();
      return;
    }
    const types = { '.html': 'text/html; charset=utf-8', '.ttf': 'font/ttf', '.png': 'image/png' };
    response.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
    fs.createReadStream(file).pipe(response);
  });
  return new Promise(resolve => server.listen(0, '127.0.0.1', () => resolve(server)));
}

(async () => {
  const langs = process.argv.length > 2 ? process.argv.slice(2) : LANGS;
  const server = await serve();
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1320, height: 2868 }, deviceScaleFactor: 1 });
  for (const lang of langs) {
    const out = path.join(DIR, 'out', lang);
    fs.mkdirSync(out, { recursive: true });
    for (const [i, shot] of SHOTS.entries()) {
      await page.goto(`http://127.0.0.1:${server.address().port}/frame.html?lang=${lang}&shot=${shot}`);
      await page.evaluate(() => window.ready);
      const file = path.join(out, `${String(i + 1).padStart(2, '0')}-${shot}.jpg`);
      await page.screenshot({ path: file, type: 'jpeg', quality: 93 });
      console.log(file);
    }
  }
  await browser.close();
  server.close();
})();
