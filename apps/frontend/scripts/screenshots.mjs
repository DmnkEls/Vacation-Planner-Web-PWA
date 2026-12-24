// Rendert alle Screens gegen den Mock-Modus (VITE_AUTH_MODE=mock) als PNG.
// Aufruf in CI: npm i --no-save playwright && npx playwright install --with-deps chromium
//               npm run build (mit VITE_AUTH_MODE=mock) && npx vite preview --port 4173 & node scripts/screenshots.mjs
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';

// Seit #169 wählt ein Kalender den Reisezeitraum: Feld öffnen, Beginn und Ende antippen (t3: Tag 98 bis 108 statt 96 bis 108).
const isoInDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
const spokenDay = (iso) => new Date(`${iso}T12:00:00`).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
async function tapDay(p, iso) {
  const day = p.getByRole('button', { name: spokenDay(iso), exact: true });
  for (let i = 0; i < 3 && !(await day.isVisible()); i++) {
    await p.getByRole('button', { name: 'Nächster Monat' }).click();
  }
  await day.click();
}
async function shortenTrip(p) {
  await p.getByRole('button', { name: 'Reise-Menü' }).click();
  await p.getByRole('button', { name: 'Bearbeiten' }).click();
  await p.getByRole('button', { name: /^Zeitraum: / }).click();
  await tapDay(p, isoInDays(98));
  await tapDay(p, isoInDays(108));
}

const base = process.env.BASE_URL ?? 'http://localhost:4173';
const out = process.env.OUT_DIR ?? 'screenshots';
mkdirSync(out, { recursive: true });

// Fristen drei Wochen später: Die erste Rate ist überfällig. Die Beispieldaten entstehen beim Laden, deshalb läuft erst danach die Uhr vor.
async function overdue(p) {
  await p.clock.setFixedTime(Date.now() + 24 * 86_400_000);
  await p.getByRole('link', { name: /Mehr/ }).first().click();
  await p.getByRole('link', { name: /^Fristen/ }).first().click();
  await p.getByText('Vor 4 Tagen fällig').waitFor();
}
const screens = [
  { name: 'login', path: '/login' },
  { name: 'trips', path: '/' },
  { name: 'calendar', path: '/calendar' },
  { name: 'calendar-year', path: '/calendar?ansicht=jahr' },
  // Tab „Mehr“ (#84): Urlaubstage, Vorlagen, Profil mit Abmelden
  { name: 'more', path: '/more' },
  { name: 'trip-idea-periods', path: '/trips/t3' },
  {
    // Zeitraum reservieren (#18): Auswahl aus den gesammelten Zeiträumen
    name: 'trip-reserve-sheet',
    path: '/trips/t3',
    action: (p) => p.getByRole('button', { name: 'Zeitraum reservieren' }).first().click(),
  },
  {
    // Zeitraum reservieren mit dem zweiten Vorschlag: Hinweis auf die Aktivitäten, die aus dem Zeitraum fallen
    name: 'trip-reserve-period-warning',
    path: '/trips/t3',
    action: async (p) => {
      await p.getByRole('button', { name: 'Zeitraum reservieren' }).first().click();
      await p.getByRole('radio').nth(1).check();
      await p.getByRole('status').filter({ hasText: 'außerhalb des Reisezeitraums' }).waitFor();
    },
  },
  { name: 'trips-new', path: '/', action: (p) => p.getByRole('button', { name: 'Neue Reise' }).click() },
  {
    name: 'trips-new-place',
    path: '/',
    action: async (p) => {
      await p.getByRole('button', { name: 'Neue Reise' }).click();
      await p.getByLabel('Reiseziel').fill('Lissabon');
      await p.getByRole('option').first().waitFor();
    },
  },
  { name: 'trip-overview', path: '/trips/t1' },
  { name: 'trip-weather', path: '/trips/t1', action: async (p) => { const tile = p.getByRole('button', { name: /^Wetter/ }); if (await tile.count()) await tile.click(); } },
  { name: 'calendar-month', path: '/calendar', action: (p) => p.getByRole('button', { name: /^Frei und Feiertage/ }).click() },
  { name: 'world-list', path: '/welt', action: (p) => p.getByRole('tab', { name: /^Länder/ }).click() },
  { name: 'trip-packing-suggestions', path: '/trips/t1/packing', action: (p) => p.getByRole('button', { name: /^Vorschläge/ }).click() },
  { name: 'trip-add', path: '/trips/t1', action: (p) => p.getByRole('button', { name: 'Hinzufügen', exact: true }).click() },
  { name: 'now', path: '/jetzt' },
  { name: 'trip-costs', path: '/trips/t1/costs' },
  { name: 'trip-costs-expenses', path: '/trips/t1/costs?ansicht=ausgaben' },
  { name: 'trip-costs-settlement', path: '/trips/t1/costs?ansicht=ausgleich' },
  { name: 'trip-costs-item', path: '/trips/t1/costs', action: (p) => p.getByRole('button', { name: /^Surfkurs/ }).click() },
  { name: 'trip-costs-add', path: '/trips/t1/costs?ansicht=ausgaben', action: (p) => p.getByRole('button', { name: 'Ausgabe hinzufügen' }).click() },
  {
    // Info-Kreis (#51): geöffnete Erklärung unter dem Begriff, in Hell/Dunkel und auf Telefon/Desktop
    name: 'trip-costs-infotip',
    path: '/trips/t1/costs?ansicht=ausgleich',
    action: (p) => p.getByRole('button', { name: 'Erklärung zu Wer trägt was' }).hover(),
  },
  {
    // Kosten verteilen (#27): Anteile je Person mit Vorschau des Betrags, der auf sie entfällt
    name: 'trip-costs-shares',
    path: '/trips/t1/costs',
    action: async (p) => {
      await p.getByRole('button', { name: 'Geplante Kosten hinzufügen' }).click();
      await p.getByRole('button', { name: /^Weitere Angaben/ }).click();
      await p.getByRole('button', { name: 'Mit Anteilen', exact: true }).click();
      await p.getByLabel('Titel', { exact: true }).fill('Mietwagen');
      await p.getByRole('textbox', { name: 'Geschätzt' }).fill('450');
      await p.getByLabel('Anteil von Ben').fill('2');
      await p.getByLabel('Anteil von Clara').fill('1');
    },
  },
  { name: 'trip-costs-item-new', path: '/trips/t1/costs', action: (p) => p.getByRole('button', { name: 'Geplante Kosten hinzufügen' }).click() },
  { name: 'trip-packing', path: '/trips/t1/packing' },
  // Packlisten-Vorlagen (#50): Verwaltung, Vorlage anlegen, anhängen und ableiten von der Packliste aus
  { name: 'packing-templates', path: '/packing-templates' },
  { name: 'import', path: '/import' },
  { name: 'import-text', path: '/import', action: (p) => p.getByRole('button', { name: 'Text einfügen' }).click() },
  { name: 'import-failed', path: '/import', action: (p) => p.getByRole('button', { name: /^Mietwagen\.pdf/ }).click() },
  // Meine Adresse: Vorschläge beim Tippen, danach die gespeicherte Adresse
  { name: 'home-address', path: '/zuhause' },
  { name: 'home-address-hits', path: '/zuhause', action: async (p) => { await p.getByLabel('Adresse suchen').fill('Burgplatz 19'); await p.getByRole('button', { name: /^Burgplatz 19/ }).first().waitFor(); } },
  {
    name: 'home-address-saved',
    path: '/zuhause',
    action: async (p) => {
      await p.getByLabel('Adresse suchen').fill('Burgplatz 19');
      await p.getByRole('button', { name: /^Burgplatz 19/ }).first().click();
      await p.getByRole('button', { name: 'Ändern' }).waitFor();
      await p.evaluate(() => localStorage.removeItem('vp.homeAddress')); // gilt sonst auch für die folgenden Bilder
    },
  },
  { name: 'packing-templates-new', path: '/packing-templates', action: (p) => p.getByRole('button', { name: 'Neue Vorlage', exact: true }).click() },
  { name: 'trip-packing-attach', path: '/trips/t1/packing', action: (p) => p.getByRole('button', { name: /Vorlage anhängen/ }).click() },
  {
    name: 'trip-packing-derive',
    path: '/trips/t1/packing',
    action: (p) => p.getByRole('button', { name: 'Als Vorlage speichern' }).click(),
  },
  { name: 'trip-accommodation', path: '/trips/t1/accommodation' },
  { name: 'trip-accommodation-foreign', path: '/trips/t3/accommodation' },
  {
    // Unterkünfte der Reise (#20): gespeicherte Folge mit Höher/Tiefer
    name: 'trip-accommodation-order',
    path: '/trips/t3/accommodation',
    action: (p) => p.getByLabel('Sortieren nach').selectOption('position'),
  },
  { name: 'trip-accommodation-new', path: '/trips/t1/accommodation', action: (p) => p.getByRole('button', { name: 'Option hinzufügen', exact: true }).click() },
  { name: 'trip-accommodation-option', path: '/trips/t3/accommodation', action: (p) => p.getByRole('button', { name: /^Fjordhus Bergen/ }).click() },
  {
    // Restaurants in der Nähe (#24): Liste aus OpenStreetMap im Detail-Blatt einer Unterkunft mit Koordinaten
    name: 'trip-accommodation-restaurants',
    path: '/trips/t1/accommodation',
    action: async (p) => {
      await p.getByRole('button', { name: /^Casa da Praia/ }).click();
      await p.getByText('© OpenStreetMap-Mitwirkende').first().waitFor();
      // Überschrift, Filter und die ersten Einträge ins Bild holen (das Blatt scrollt innen)
      await p.locator('section[aria-label="Restaurants in der Nähe"]').evaluate((el) => el.scrollIntoView({ block: 'start' }));
    },
  },
  {
    // #24/#23: Lokal für einen Reisetag übernehmen – Tag, optionale Uhrzeit, dann Bestätigung mit Link in den Tagesplan
    name: 'trip-accommodation-restaurant-adopt',
    path: '/trips/t1/accommodation',
    action: async (p) => {
      await p.getByRole('button', { name: /^Casa da Praia/ }).click();
      await p.getByText('© OpenStreetMap-Mitwirkende').first().waitFor();
      await p.getByRole('button', { name: /für einen Tag übernehmen$/ }).first().click();
      await p.getByLabel('Uhrzeit (optional)').fill('19:30');
      await p.getByRole('button', { name: 'In den Tagesplan übernehmen' }).click();
      await p.getByRole('link', { name: 'im Tagesplan ansehen' }).waitFor();
      await p.getByRole('status').first().evaluate((el) => el.scrollIntoView({ block: 'center' }));
    },
  },
  { name: 'trip-routes', path: '/trips/t1/routes' },
  { name: 'trip-routes-foreign', path: '/trips/t3/routes' },
  {
    // Am Handy Reiter, am Computer die Auswahl „Ansicht“
    name: 'trip-routes-departure',
    path: '/trips/t1/routes',
    action: (p) => p.getByRole('tab', { name: 'Abreise' }).or(p.getByRole('button', { name: 'Abreise', exact: true })).click(),
  },
  { name: 'trip-routes-detail', path: '/trips/t1/routes', action: (p) => p.locator('section button.row').first().click() },
  { name: 'trip-routes-new', path: '/trips/t1/routes', action: (p) => p.getByRole('button', { name: 'Strecke hinzufügen', exact: true }).click() },
  { name: 'trip-activities', path: '/trips/t1/activities' },
  { name: 'trip-activities-foreign', path: '/trips/t3/activities' },
  {
    name: 'trip-activities-new',
    path: '/trips/t1/activities',
    action: (p) => p.getByRole('button', { name: 'Aktivität hinzufügen', exact: true }).first().click(),
  },
  {
    // Fremdwährung mit erfasstem Kurs: 4.500 NOK zu 0,085 sind 382,50 EUR
    name: 'trip-activities-edit',
    path: '/trips/t3/activities',
    action: async (p) => {
      await p.getByRole('button', { name: /Fjordkurs/ }).click();
      await p.getByRole('button', { name: 'Bearbeiten' }).click();
    },
  },
  { name: 'trip-activities-item', path: '/trips/t1/activities', action: (p) => p.getByRole('button', { name: /^Strandtag/ }).click() },
  {
    // Reisedaten von t3 verkürzt (Aktivitäten am zweiten Tag, „Von“ auf den dritten Tag): Hinweis im Formular
    // auf die Einträge, die dadurch aus dem Reisezeitraum fallen
    name: 'trip-edit-period-warning',
    path: '/trips/t3',
    action: async (p) => {
      await shortenTrip(p);
      await p.getByRole('status').filter({ hasText: 'außerhalb des Reisezeitraums' }).waitFor();
    },
  },
  {
    // Reisedaten von t3 verkürzt (Aktivitäten am zweiten Tag, „Von“ auf den dritten Tag): die Einträge
    // außerhalb des Reisezeitraums bleiben in der Übersicht sichtbar und bearbeitbar
    name: 'trip-activities-outside',
    path: '/trips/t3',
    action: async (p) => {
      await shortenTrip(p);
      await p.getByRole('button', { name: 'Änderungen sichern' }).click();
      await p.getByRole('link', { name: 'Aktivitäten' }).click();
      await p.getByRole('heading', { name: 'Außerhalb des Reisezeitraums' }).waitFor();
    },
  },
  // Fristen (#22): Liste je Reise, Erinnerung einstellen, Übersicht über alle Reisen
  { name: 'trip-deadlines', path: '/trips/t1/deadlines' },
  { name: 'trip-deadlines-reminder', path: '/trips/t1/deadlines', action: (p) => p.getByRole('button', { name: /^Erinnerung/ }).click() },
  // Push (#28): das Fenster hinter der Zeile mit geöffnetem Info-Kreis
  {
    name: 'trip-deadlines-push',
    path: '/trips/t1/deadlines',
    action: async (p) => {
      await p.getByRole('button', { name: 'Push-Benachrichtigung', exact: true }).click();
      await p.getByRole('button', { name: 'Erklärung zu Push-Benachrichtigung' }).hover();
    },
  },
  { name: 'deadlines-all', path: '/deadlines' },
  { name: 'deadlines-events', path: '/deadlines?ansicht=termine' },
  { name: 'deadlines-late', path: '/deadlines', action: overdue },
  {
    name: 'deadlines-paid',
    path: '/deadlines',
    action: async (p) => {
      await p.getByRole('button', { name: /^Bezahlt/ }).first().click();
      await p.getByRole('button', { name: 'Rückgängig' }).waitFor();
    },
  },
  // Urlaubstage (#33): Seite, Einstellungen (Kontingent, Arbeitstage, Region) und Eintrag hinzufügen
  { name: 'leave', path: '/leave' },
  { name: 'leave-proposal', path: '/leave', action: async (p) => { await p.getByRole('tab', { name: 'Empfehlung' }).click(); await p.locator('ol button').first().click(); } },
  { name: 'leave-settings', path: '/leave', action: (p) => p.getByRole('button', { name: 'Einstellungen', exact: true }).click() },
  { name: 'leave-entry', path: '/leave', action: (p) => p.getByRole('button', { name: 'Hinzufügen', exact: true }).click() },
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

/** Ein Bild. Hängt die Seite, hält es fest, was dort zu sehen war (Protokoll und Bild), und wirft. */
async function shoot(ctx, s, file) {
  const page = await ctx.newPage();
  const messages = [];
  page.on('console', (m) => { if (m.type() === 'error') messages.push(m.text()); });
  page.on('pageerror', (e) => messages.push(e.message));
  page.on('requestfailed', (r) => messages.push(`${r.failure()?.errorText} ${r.url()}`));
  try {
    await page.goto(base + s.path, { waitUntil: 'networkidle' });
    await page.evaluate(() => localStorage.removeItem('vp.mockOffline'));
    await page.waitForTimeout(400);
    if (s.action) { await s.action(page); await page.waitForTimeout(450); }
    await page.screenshot({ path: `${out}/${file}.png`, fullPage: !s.action });
  } catch (e) {
    const text = await page.locator('body').innerText({ timeout: 2000 }).catch(() => 'nicht lesbar');
    console.log(`✖ ${file}: ${String(e.message ?? e).split('\n').slice(0, 3).join(' ')}`);
    console.log(`  Seite: ${page.url()}`);
    console.log(`  Text: ${text.replace(/\s+/g, ' ').slice(0, 400) || 'leer'}`);
    if (messages.length) console.log(`  Meldungen: ${messages.slice(-5).join(' | ').slice(0, 600)}`);
    await page.screenshot({ path: `${out}/_fehler-${file}.png`, timeout: 5000 }).catch(() => {});
    throw e;
  } finally {
    await page.close();
  }
}

for (const vp of viewports) {
  for (const scheme of ['light', 'dark']) {
    const newContext = () => browser.newContext({ viewport: { width: vp.width, height: vp.height }, colorScheme: scheme, locale: 'de-DE', deviceScaleFactor: 2 });
    let ctx = await newContext();
    for (const s of screens) {
      const file = `${s.name}-${vp.name}-${scheme}`;
      try {
        await shoot(ctx, s, file);
      } catch {
        // Ein seltener Aussetzer soll keine Veröffentlichung aufhalten: einmal neu, in einem frischen Browser-Kontext.
        // Scheitert auch das, bricht das Skript ab.
        await ctx.close();
        ctx = await newContext();
        await shoot(ctx, s, file);
        console.log(`${process.env.GITHUB_ACTIONS ? '::warning title=Screenshot wiederholt::' : ''}${file} klappte erst beim zweiten Versuch`);
      }
      count++;
    }
    await ctx.close();
  }
}
await browser.close();
console.log(`${count} Screenshots in ${out}/`);
