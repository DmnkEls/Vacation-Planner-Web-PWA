// Barrierefreiheits-Check (axe-core) gegen den Mock-Modus. Bricht bei „serious"/„critical" ab.
// CI: npm i --no-save playwright @axe-core/playwright && node scripts/a11y.mjs
import { chromium } from 'playwright';
import AxeBuilder from '@axe-core/playwright';

const base = process.env.BASE_URL ?? 'http://localhost:4173';
// Datum in n Tagen als ISO-Tag – die Mock-Reisen liegen relativ zum heutigen Tag (plusDays im Mock)
const isoInDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
// Reisedaten von t3 (Norwegen, Aktivitäten am zweiten Tag) so ändern, dass alle Aktivitäten herausfallen:
// Trip-Menü → Bearbeiten → „Von“ auf den dritten Tag. t3 ist eine Idee, es gibt keine Rückfrage.
async function shortenTrip(p) {
  await p.getByRole('button', { name: 'Trip-Menü' }).click();
  await p.getByRole('button', { name: 'Bearbeiten' }).click();
  await p.getByLabel('Von', { exact: true }).fill(isoInDays(98));
}
// Zeichenketten sind einfache Seiten, Objekte öffnen vorher einen Zustand (z. B. ein Auswahlfenster)
const pages = [
  '/login', '/', '/calendar', '/trips/t1', '/trips/t1/costs', '/trips/t1/accommodation', '/trips/t1/packing', '/trips/t1/people', '/trips/t2',
  '/trips/t3', '/trips/t3/accommodation', '/trips/t1/routes', '/trips/t3/routes', '/trips/t1/activities', '/trips/t2/activities', '/trips/t3/activities',
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Aktivität hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Aktivität hinzufügen', exact: true }).first().click(),
  },
  {
    path: '/trips/t3/activities',
    name: '/trips/t3/activities (Aktivität löschen)',
    action: (p) => p.getByRole('button', { name: 'Fjordkurs löschen', exact: true }).click(),
  },
  {
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Kostenposition bearbeiten)',
    action: (p) => p.getByRole('button', { name: 'Flüge Porto bearbeiten' }).click(),
  },
  {
    path: '/trips/t1/accommodation',
    name: '/trips/t1/accommodation (Option hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Option hinzufügen', exact: true }).click(),
  },
  {
    path: '/trips/t3/accommodation',
    name: '/trips/t3/accommodation (Option im Detail)',
    action: (p) => p.getByRole('button', { name: 'Fjordhus Bergen anzeigen' }).click(),
  },
  {
    path: '/trips/t3/accommodation',
    name: '/trips/t3/accommodation (Reihenfolge verschieben)',
    // #20: gespeicherte Reihenfolge mit den Schaltflächen „Höher“/„Tiefer“
    action: async (p) => {
      await p.getByLabel('Sortiert nach').selectOption('position');
      await p.getByRole('button', { name: 'Tiefer: Fjordhus Bergen in der Reihenfolge nach hinten schieben' }).click();
      await p.waitForTimeout(300);
    },
  },
  {
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Strecke hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Strecke hinzufügen', exact: true }).click(),
  },
  {
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Strecke im Detail)',
    action: (p) => p.getByRole('button', { name: /^Flug 09:30 bis 12:05, .* – Details anzeigen$/ }).first().click(),
  },
  {
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Ansicht Anreise)',
    action: (p) => p.getByRole('button', { name: 'Anreise', exact: true }).click(),
  },
  {
    path: '/trips/t3',
    name: '/trips/t3 (Zeitraum reservieren)',
    action: (p) => p.getByRole('button', { name: 'Zeitraum reservieren' }).first().click(),
  },
  {
    // Zeitraum reservieren mit dem zweiten Vorschlag (po3, später): Hinweis auf die Aktivitäten, die herausfallen
    path: '/trips/t3',
    name: '/trips/t3 (Zeitraum reservieren: Hinweis auf Aktivitäten außerhalb des Zeitraums)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Zeitraum reservieren' }).first().click();
      await p.getByRole('radio').nth(1).check();
      await p.getByRole('status').filter({ hasText: 'außerhalb des Reisezeitraums' }).waitFor();
    },
  },
  {
    // Reisedaten ändern: Hinweis auf Aktivitäten, die durch den neuen Zeitraum herausfallen
    path: '/trips/t3',
    name: '/trips/t3 (Reisedaten ändern: Hinweis auf Aktivitäten außerhalb des Zeitraums)',
    action: shortenTrip,
  },
  {
    // danach die Übersicht: die herausgefallenen Einträge bleiben sichtbar und bearbeitbar
    path: '/trips/t3',
    name: '/trips/t3/activities (Einträge außerhalb des Reisezeitraums)',
    action: async (p) => {
      await shortenTrip(p);
      await p.getByRole('button', { name: 'Sichern' }).click();
      await p.getByRole('link', { name: 'Aktivitäten' }).click();
      await p.getByRole('heading', { name: 'Außerhalb des Reisezeitraums' }).waitFor();
    },
  },
];

const browser = await chromium.launch();
let failures = 0;
for (const scheme of ['light', 'dark']) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, colorScheme: scheme, locale: 'de-DE' });
  for (const entry of pages) {
    const { path, name, action } = typeof entry === 'string' ? { path: entry } : entry;
    const label = name ?? path;
    const page = await ctx.newPage();
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(300);
    if (action) { await action(page); await page.waitForTimeout(450); }
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
    for (const v of violations) {
      const blocking = v.impact === 'serious' || v.impact === 'critical';
      if (blocking) failures++;
      console.log(`${blocking ? '✖' : '·'} [${scheme}] ${label} ${v.id} (${v.impact}): ${v.help}`);
      for (const n of v.nodes.slice(0, 3)) console.log(`    ${n.target.join(' ')}  ${(n.failureSummary ?? '').split('\n')[1] ?? ''}`);
    }
    await page.close();
  }
  await ctx.close();
}
await browser.close();
console.log(failures ? `${failures} blockierende Verstöße` : 'Keine blockierenden Verstöße');
process.exit(failures ? 1 : 0);
