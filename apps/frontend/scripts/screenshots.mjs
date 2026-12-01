// Rendert alle Screens gegen den Mock-Modus (VITE_AUTH_MODE=mock) als PNG.
// Aufruf in CI: npm i --no-save playwright && npx playwright install --with-deps chromium
//               npm run build (mit VITE_AUTH_MODE=mock) && npx vite preview --port 4173 & node scripts/screenshots.mjs
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';

const base = process.env.BASE_URL ?? 'http://localhost:4173';
const out = process.env.OUT_DIR ?? 'screenshots';
mkdirSync(out, { recursive: true });

const screens = [
  { name: 'login', path: '/login' },
  { name: 'trips', path: '/' },
  { name: 'calendar', path: '/calendar' },
  { name: 'trip-idea-periods', path: '/trips/t3' },
  {
    // Zeitraum reservieren (#18): Auswahl aus den gesammelten Zeiträumen
    name: 'trip-reserve-sheet',
    path: '/trips/t3',
    action: (p) => p.getByRole('button', { name: 'Zeitraum reservieren' }).first().click(),
  },
  { name: 'trips-new', path: '/', action: (p) => p.getByRole('button', { name: 'Neuer Trip' }).click() },
  {
    name: 'trips-new-place',
    path: '/',
    action: async (p) => {
      await p.getByRole('button', { name: 'Neuer Trip' }).click();
      await p.getByLabel('Reiseziel').fill('Lissabon');
      await p.getByRole('option').first().waitFor();
    },
  },
  { name: 'trip-overview', path: '/trips/t1' },
  { name: 'trip-costs', path: '/trips/t1/costs' },
  { name: 'trip-costs-add', path: '/trips/t1/costs', action: (p) => p.getByRole('button', { name: 'Ausgabe hinzufügen' }).click() },
  { name: 'trip-packing', path: '/trips/t1/packing' },
  { name: 'trip-accommodation', path: '/trips/t1/accommodation' },
  { name: 'trip-accommodation-foreign', path: '/trips/t3/accommodation' },
  {
    // Unterkünfte der Reise (#20): gespeicherte Folge mit Höher/Tiefer
    name: 'trip-accommodation-order',
    path: '/trips/t3/accommodation',
    action: (p) => p.getByLabel('Sortiert nach').selectOption('position'),
  },
  { name: 'trip-accommodation-new', path: '/trips/t1/accommodation', action: (p) => p.getByRole('button', { name: 'Option hinzufügen', exact: true }).click() },
  { name: 'trip-accommodation-option', path: '/trips/t3/accommodation', action: (p) => p.getByRole('button', { name: 'Fjordhus Bergen anzeigen' }).click() },
  { name: 'trip-routes', path: '/trips/t1/routes' },
  { name: 'trip-routes-foreign', path: '/trips/t3/routes' },
  { name: 'trip-routes-arrival', path: '/trips/t1/routes', action: (p) => p.getByRole('button', { name: 'Anreise', exact: true }).click() },
  { name: 'trip-routes-detail', path: '/trips/t1/routes', action: (p) => p.getByRole('button', { name: /^Flug 09:30 bis 12:05, .* – Details anzeigen$/ }).first().click() },
  { name: 'trip-routes-new', path: '/trips/t1/routes', action: (p) => p.getByRole('button', { name: 'Strecke hinzufügen', exact: true }).click() },
  { name: 'trip-people', path: '/trips/t1/people' },
  { name: 'trip-invite', path: '/trips/t1/people', action: (p) => p.getByRole('button', { name: 'Einladungslink erstellen' }).click() },
  { name: 'trip-viewer', path: '/trips/t2' },
  {
    // Offline erfassen: erst online laden (Cache füllen), dann Offline simulieren und Eintrag hinzufügen
    name: 'trip-packing-offline',
    path: '/trips/t1/packing',
    action: async (p) => {
      await p.evaluate(() => localStorage.setItem('vp.mockOffline', '1'));
      await p.getByLabel('Neuer Eintrag').fill('Sonnenhut');
      await p.getByRole('button', { name: 'Hinzufügen' }).click();
    },
  },
];
const viewports = [
  { name: 'phone', width: 390, height: 844 },
  { name: 'desktop', width: 1280, height: 800 },
];

const browser = await chromium.launch();
let count = 0;
for (const vp of viewports) {
  for (const scheme of ['light', 'dark']) {
    const ctx = await browser.newContext({ viewport: { width: vp.width, height: vp.height }, colorScheme: scheme, locale: 'de-DE', deviceScaleFactor: 2 });
    for (const s of screens) {
      const page = await ctx.newPage();
      await page.goto(base + s.path, { waitUntil: 'networkidle' });
      await page.evaluate(() => localStorage.removeItem('vp.mockOffline'));
      await page.waitForTimeout(400);
      if (s.action) { await s.action(page); await page.waitForTimeout(450); }
      await page.screenshot({ path: `${out}/${s.name}-${vp.name}-${scheme}.png`, fullPage: !s.action });
      await page.close();
      count++;
    }
    await ctx.close();
  }
}
await browser.close();
console.log(`${count} Screenshots in ${out}/`);
