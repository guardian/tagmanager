// Serves the built frontend with a stubbed API: run `npm run build` first.
const path = require('path');

const origin = 'http://tagmanager.test';
const buildDir = path.join(__dirname, '../public/build');

async function openApp(page, url, { config = {}, api = () => undefined } = {}) {
  await page.route('**/*', route => {
    const request = route.request();
    const { pathname } = new URL(request.url());

    if (pathname === '/app.js' || pathname === '/main.css') {
      return route.fulfill({ path: path.join(buildDir, pathname) });
    }
    if (request.resourceType() === 'document') {
      return route.fulfill({
        contentType: 'text/html',
        body: `<!DOCTYPE html>
          <meta charset="utf-8">
          <link rel="stylesheet" href="/main.css">
          <div id="react-mount"></div>
          <script type="application/json" id="config">${JSON.stringify(config)}</script>
          <script src="/app.js"></script>`,
      });
    }
    return route.fulfill({ json: api(pathname, request) ?? [] });
  });
  await page.goto(origin + url);
}

module.exports = { openApp };
