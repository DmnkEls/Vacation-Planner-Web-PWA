// Barrierefreiheits-Check (axe-core) gegen den Mock-Modus. Bricht bei „serious"/„critical" ab.
// Dazu kommt die Trefferfläche des Reise-Menüs im Reisekopf: mindestens 44 × 44 px, auch bei 320 px.
// CI: npm i --no-save playwright @axe-core/playwright && node scripts/a11y.mjs
import { chromium } from 'playwright';
import AxeBuilder from '@axe-core/playwright';
import { hitAreaViolations } from './lib/hit-area.mjs';

/** WCAG 2.0 A/AA, dazu: Der Name eines Bedienelements enthält seinen sichtbaren Text (in axe noch als experimentell geführt). */
const axe = (page) => new AxeBuilder({ page }).options({
  runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa'] },
  rules: { 'label-content-name-mismatch': { enabled: true } },
});
const base = process.env.BASE_URL ?? 'http://localhost:4173';
// Datum in n Tagen als ISO-Tag – die Mock-Reisen liegen relativ zum heutigen Tag (plusDays im Mock)
const isoInDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
// Reisedaten von t3 (Norwegen, Aktivitäten am zweiten Tag) so ändern, dass alle Aktivitäten herausfallen:
// Reise-Menü → Bearbeiten → „Von“ auf den dritten Tag. t3 ist eine Idee, es gibt keine Rückfrage.
// Seit #169 wählt ein Kalender den Zeitraum: Feld öffnen, Beginn und Ende antippen (Tag 98 bis 108 statt 96 bis 108).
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
// Fristen drei Wochen später: Die erste Rate ist überfällig. Die Beispieldaten entstehen beim Laden, deshalb läuft erst danach die Uhr vor.
async function overdue(p) {
  await p.clock.setFixedTime(Date.now() + 24 * 86_400_000);
  await p.getByRole('link', { name: /Mehr/ }).first().click();
  await p.getByRole('link', { name: /^Fristen/ }).first().click();
  await p.getByText('Vor 4 Tagen fällig').waitFor();
}
const TRIP_MENU = 'button[aria-label="Reise-Menü"]';
// Zeichenketten sind einfache Seiten, Objekte öffnen vorher einen Zustand (z. B. ein Auswahlfenster)
const pages = [
  '/login', '/', '/jetzt', '/calendar', '/calendar?ansicht=jahr', '/deadlines', '/more', '/leave', '/trips/t1', '/trips/t1/costs',
  '/trips/t1/costs?ansicht=ausgaben', '/trips/t1/costs?ansicht=ausgleich', '/trips/t1/accommodation', '/trips/t1/packing', '/trips/t1/people',
  '/trips/t1/deadlines', '/trips/t3/deadlines', '/trips/t2/deadlines', '/trips/t2',
  '/trips/t3', '/trips/t3/accommodation', '/trips/t1/routes', '/trips/t3/routes', '/trips/t1/activities', '/trips/t2/activities', '/trips/t3/activities',
  '/welt', '/trips/t1/map', '/trips/t6', '/zuhause',
  {
    path: '/zuhause',
    name: '/zuhause (Vorschläge)',
    action: async (p) => {
      await p.getByLabel('Adresse suchen').fill('Burgplatz 19');
      await p.getByRole('button', { name: /^Burgplatz 19/ }).first().waitFor();
    },
  },
  {
    path: '/zuhause',
    name: '/zuhause (Adresse gespeichert, nur Ort)',
    action: async (p) => {
      await p.getByLabel('Adresse suchen').fill('Duisburg');
      await p.getByRole('button', { name: /nur Ort$/ }).first().click();
      await p.getByRole('button', { name: 'Ändern' }).waitFor();
    },
    // Die Adresse liegt im Browser-Kontext – wieder löschen, damit sie nicht in Folgeseiten wirkt.
    check: async (p) => { await p.evaluate(() => localStorage.removeItem('vp.homeAddress')); return []; },
  },
  {
    path: '/',
    name: '/ (vergangene Reisen aufgeklappt)',
    action: (p) => p.getByRole('button', { name: /^Vergangene Reisen/ }).click(),
  },
  {
    path: '/trips/t1',
    name: '/trips/t1 (alle nächsten Schritte, Fenster Wetter)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Alle anzeigen' }).click();
      await p.getByRole('button', { name: /^Wetter/ }).click();
    },
  },
  {
    path: '/trips/t1',
    name: '/trips/t1 (Hinzufügen, Mail-Text)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('button', { name: 'Mail-Text einfügen' }).click();
    },
  },
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Aktivität hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Aktivität hinzufügen', exact: true }).first().click(),
  },
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Tour hinzufügen: Fehler, alles aufgeklappt)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Aktivität hinzufügen', exact: true }).first().click();
      await p.getByRole('button', { name: /^Tour/ }).click();
      await p.getByRole('button', { name: 'Stopp hinzufügen' }).click();
      await p.getByRole('button', { name: /^Weitere Angaben/ }).click();
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('alert').filter({ hasText: 'Eine Angabe fehlt noch' }).waitFor();
    },
  },
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Tag ohne Programm)',
    action: (p) => p.getByRole('tab').last().click(),
  },
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Idee im Detail)',
    action: (p) => p.getByRole('button', { name: /^Strandtag/ }).click(),
  },
  {
    path: '/trips/t1/activities',
    name: '/trips/t1/activities (Ideen in der Nähe)',
    action: (p) => p.getByRole('button', { name: 'Ideen in der Nähe suchen' }).click(),
  },
  {
    path: '/trips/t3/activities',
    name: '/trips/t3/activities (Aktivität löschen)',
    action: async (p) => {
      await p.getByRole('button', { name: /Fjordkurs/ }).click();
      await p.getByRole('button', { name: 'Aktivität löschen' }).click();
    },
  },
  {
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Summe aufgeklappt)',
    action: (p) => p.getByRole('button', { name: /^Reise insgesamt/ }).click(),
  },
  {
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Geplante Kosten im Detail)',
    action: (p) => p.getByRole('button', { name: /^Surfkurs/ }).click(),
  },
  {
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Geplante Kosten bearbeiten)',
    action: async (p) => {
      await p.getByRole('button', { name: /^Flüge Porto/ }).click();
      await p.getByRole('button', { name: 'Bearbeiten' }).click();
    },
  },
  {
    path: '/trips/t1/costs?ansicht=ausgaben',
    name: '/trips/t1/costs (Ausgabe im Detail)',
    action: (p) => p.getByRole('button', { name: /^Mietwagen/ }).click(),
  },
  {
    path: '/trips/t1/accommodation',
    name: '/trips/t1/accommodation (Option hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Option hinzufügen', exact: true }).click(),
  },
  {
    path: '/trips/t1/accommodation',
    name: '/trips/t1/accommodation (Option hinzufügen: Fehler, alles aufgeklappt)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Option hinzufügen', exact: true }).click();
      await p.getByRole('button', { name: /^Weitere Angaben/ }).click();
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('alert').filter({ hasText: 'Eine Angabe fehlt noch' }).waitFor();
    },
  },
  {
    path: '/trips/t3/accommodation',
    name: '/trips/t3/accommodation (Option im Detail)',
    action: (p) => p.getByRole('button', { name: /^Fjordhus Bergen/ }).click(),
  },
  {
    path: '/trips/t1/accommodation',
    name: '/trips/t1/accommodation (Restaurants in der Nähe, nur offene)',
    // #24: Liste aus OpenStreetMap mit Filter, Herkunft und Abrufzeitpunkt
    action: async (p) => {
      await p.getByRole('button', { name: /^Casa da Praia/ }).click();
      await p.getByText('© OpenStreetMap-Mitwirkende').first().waitFor();
      await p.getByRole('button', { name: 'Nur jetzt geöffnete' }).click();
    },
  },
  {
    path: '/trips/t1/accommodation',
    name: '/trips/t1/accommodation (Restaurant für einen Tag übernehmen)',
    // #24/#23: Auswahl Tag + optionale Uhrzeit, Bestätigung mit Link in den Tagesplan
    action: async (p) => {
      await p.getByRole('button', { name: /^Casa da Praia/ }).click();
      await p.getByText('© OpenStreetMap-Mitwirkende').first().waitFor();
      await p.getByRole('button', { name: /für einen Tag übernehmen$/ }).first().click();
      await p.getByRole('combobox', { name: 'Reisetag für das Lokal' }).waitFor();
      await p.getByRole('button', { name: 'Als Idee übernehmen' }).click();
      await p.getByRole('link', { name: 'im Tagesplan ansehen' }).waitFor();
    },
  },
  {
    path: '/trips/t3/accommodation',
    name: '/trips/t3/accommodation (Reihenfolge verschieben)',
    // #20: gespeicherte Reihenfolge mit den Schaltflächen „Höher“/„Tiefer“
    action: async (p) => {
      await p.getByLabel('Sortieren nach').selectOption('position');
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
    // Fehlende Angaben: Meldung an jedem Feld und über dem Knopf, dazu alle Verkehrsmittel und die weiteren Angaben
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Strecke hinzufügen: Fehler, alles aufgeklappt)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Strecke hinzufügen', exact: true }).click();
      await p.getByRole('button', { name: /^Weitere Angaben/ }).click();
      await p.getByRole('button', { name: /^Mehr …/ }).click();
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('alert').filter({ hasText: 'Angaben fehlen noch' }).waitFor();
    },
  },
  {
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Strecke im Detail)',
    action: (p) => p.locator('section button.row').first().click(),
  },
  {
    path: '/trips/t1/routes',
    name: '/trips/t1/routes (Reiter Unterwegs)',
    action: (p) => p.getByRole('tab', { name: 'Unterwegs' }).click(),
  },
  { path: '/deadlines', name: '/deadlines (Zahlung überfällig)', action: overdue },
  // Fenster und Reiter, die Platz auf dem Bildschirm sparen
  ...[
    ['/trips/t1', 'Sparplan', 'button', /^Sparplan/],
    ['/calendar', 'Zeichen im Kalender', 'button', 'Zeichen im Kalender'],
    ['/calendar', 'Frei und Feiertage', 'button', /^Frei und Feiertage/],
    ['/welt', 'Reiter Länder', 'tab', /^Länder/],
    ['/welt', 'Bucketlist', 'button', 'Bucketlist'],
    ['/trips/t1/map', 'Filter', 'button', 'Filter'],
    ['/trips/t1/deadlines', 'Erledigt aufgeklappt', 'button', /^Erledigt/],
    ['/deadlines', 'Reiter Termine', 'tab', /^Termine/],
    ['/deadlines', 'gerade bezahlt', 'button', /^Bezahlt/],
    ['/trips/t1/packing', 'Vorschläge', 'button', /^Vorschläge/],
    ['/leave', 'Reiter Empfehlung', 'tab', 'Empfehlung'],
  ].map(([path, name, role, target]) => ({ path, name: `${path} (${name})`, action: (p) => p.getByRole(role, { name: target }).first().click() })),
  {
    path: '/leave',
    name: '/leave (Empfehlung: Vorschlag aufgeklappt, Suche ändern)',
    action: async (p) => {
      await p.getByRole('tab', { name: 'Empfehlung' }).click();
      await p.locator('ol button').first().click();
      await p.getByRole('button', { name: 'Ändern' }).click();
    },
  },
  {
    path: '/trips/t1/packing',
    name: '/trips/t1/packing (Liste teilen)',
    action: async (p) => {
      await p.getByRole('button', { name: /^Liste teilen/ }).click();
      await p.getByRole('button', { name: 'Link erstellen' }).click();
      await p.getByText('Aktiver Link seit').waitFor();
    },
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
      await p.getByRole('button', { name: 'Änderungen sichern' }).click();
      await p.getByRole('link', { name: 'Aktivitäten' }).click();
      await p.getByRole('heading', { name: 'Außerhalb des Reisezeitraums' }).waitFor();
    },
  },
  {
    // Info-Kreise (#51): Formular mit den Kreisen (Label-Zuordnung über for/id)
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Geplante Kosten hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Geplante Kosten hinzufügen' }).click(),
  },
  {
    path: '/trips/t1/costs',
    name: '/trips/t1/costs (Geplante Kosten hinzufügen: Fehler, alles aufgeklappt)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Geplante Kosten hinzufügen' }).click();
      await p.getByRole('button', { name: /^Weitere Angaben/ }).click();
      await p.getByRole('button', { name: 'Mit Anteilen' }).click();
      await p.getByRole('checkbox', { name: 'bezahlt' }).check();
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('alert').filter({ hasText: 'Zwei Angaben fehlen noch' }).waitFor();
    },
  },
  {
    path: '/trips/t1/costs?ansicht=ausgaben',
    name: '/trips/t1/costs (Ausgabe hinzufügen: Fehler)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Ausgabe hinzufügen' }).click();
      await p.getByRole('button', { name: 'Hinzufügen', exact: true }).click();
      await p.getByRole('alert').filter({ hasText: 'Eine Angabe fehlt noch' }).waitFor();
    },
  },
  {
    path: '/',
    name: '/ (Neue Reise)',
    action: (p) => p.getByRole('button', { name: 'Neue Reise' }).click(),
  },
  {
    // Info-Kreis (#51): mit geöffnetem Kreis – Text, Kontrast, Verweis
    path: '/trips/t1/costs?ansicht=ausgleich',
    name: '/trips/t1/costs (Info-Kreis offen)',
    action: (p) => p.getByRole('button', { name: 'Erklärung zu Wer trägt was' }).hover(),
    // Review zu PR #54: Die Trefferfläche ist ein 44-px-Quadrat – die Ecke (außerhalb des 22-px-Kreises um die
    // Mitte) muss den Knopf treffen, nicht das Element dahinter.
    check: async (p) => {
      const hit = await p.evaluate(() => {
        const button = document.querySelector('.info-tip');
        const r = button.getBoundingClientRect();
        const corner = document.elementFromPoint(r.left + r.width / 2 - 21, r.top + r.height / 2 - 21);
        return {
          cornerHits: corner === button || button.contains(corner),
          radius: getComputedStyle(button, '::before').borderRadius,
        };
      });
      const problems = [];
      if (!hit.cornerHits) problems.push('Die Ecke der 44-px-Trefferfläche des Info-Kreises trifft den Knopf nicht.');
      if (hit.radius !== '0px') problems.push(`Trefferfläche des Info-Kreises ist rund (border-radius ${hit.radius}).`);
      return problems;
    },
  },
  {
    // Offline-Status mit Info-Kreis (Review zu PR #54): Der Kreis darf nicht in der Live-Region stehen –
    // Screenreader würden die Erklärung sonst als Statusmeldung vorlesen.
    path: '/trips/t1/packing',
    name: '/trips/t1/packing (Offline-Status mit Info-Kreis)',
    action: async (p) => {
      await p.evaluate(() => localStorage.setItem('vp.mockOffline', '1'));
      await p.reload({ waitUntil: 'networkidle' });
      await p.getByRole('status').filter({ hasText: 'Offline.' }).waitFor();
    },
    check: async (p) => {
      const problems = [];
      if (await p.locator('[role="status"] .info-tip').count()) problems.push('Der Info-Kreis liegt innerhalb der Status-Live-Region.');
      const label = await p.locator('[role="status"]').first().innerText();
      if (!label.startsWith('Offline.')) problems.push(`Die Status-Region beginnt nicht mit dem Statustext, sondern mit „${label.slice(0, 40)}“.`);
      // Die Simulation gilt im Browser-Kontext – wieder abschalten, damit sie nicht in Folgeseiten wirkt.
      await p.evaluate(() => localStorage.removeItem('vp.mockOffline'));
      return problems;
    },
  },
  {
    // Fristen (#22): Erinnerung einstellen – Auswahlfenster mit Umschaltknöpfen
    path: '/trips/t1/deadlines',
    name: '/trips/t1/deadlines (Erinnerung einstellen)',
    action: (p) => p.getByRole('button', { name: /^Erinnerung/ }).click(),
  },
  {
    // Push (#28): das Fenster hinter der Zeile mit geöffnetem Info-Kreis
    path: '/trips/t1/deadlines',
    name: '/trips/t1/deadlines (Info-Kreis Push offen)',
    action: async (p) => {
      await p.getByRole('button', { name: 'Push-Benachrichtigung', exact: true }).click();
      await p.getByRole('button', { name: 'Erklärung zu Push-Benachrichtigung' }).hover();
    },
  },
  {
    // Urlaubstage (#33): Einstellungen – Auswahlfenster mit Kontingent, Umschaltknöpfen für die Arbeitstage und Region
    path: '/leave',
    name: '/leave (Einstellungen)',
    action: (p) => p.getByRole('button', { name: 'Einstellungen', exact: true }).click(),
  },
  {
    // Urlaubstage (#33): Eintrag hinzufügen – Auswahlfenster mit Datum, Art und Hinweis
    path: '/leave',
    name: '/leave (Eintrag hinzufügen)',
    action: (p) => p.getByRole('button', { name: 'Hinzufügen', exact: true }).click(),
  },
  // Packlisten-Vorlagen (#50): Seite, Vorlage anlegen, Packliste mit Vorlage anhängen
  '/packing-templates',
  '/import',
  { path: '/import', name: '/import (Fenster „Text einfügen“)', action: (p) => p.getByRole('button', { name: 'Text einfügen' }).click() },
  { path: '/import', name: '/import (Fenster zum Eintrag)', action: (p) => p.getByRole('button', { name: /^Mietwagen\.pdf/ }).click() },
  {
    path: '/packing-templates',
    name: '/packing-templates (Vorlage anlegen)',
    action: (p) => p.getByRole('button', { name: 'Neue Vorlage', exact: true }).click(),
  },
  {
    path: '/trips/t1/packing',
    name: '/trips/t1/packing (Vorlage anhängen)',
    action: (p) => p.getByRole('button', { name: /Vorlage anhängen/ }).click(),
  },
  {
    path: '/trips/t1/packing',
    name: '/trips/t1/packing (Als Vorlage speichern)',
    action: (p) => p.getByRole('button', { name: 'Als Vorlage speichern' }).click(),
  },
  {
    // Kalender (#68): „Heute“ als Nachbarzelle des angezeigten Monats. Der Kalender zeigt den Monat der nächsten
    // Reise (Mock: plusDays(12)); mit fester Uhrzeit am 31.12. beginnt das Januarraster am 28.12., der 31.12. ist
    // dann Zelle „today outside“. Gewartet wird auf genau diese Zelle, damit das Szenario wirklich geprüft wird.
    path: '/calendar',
    name: '/calendar (Heute in einer Nachbarzelle, fester 31.12.)',
    fixedTime: new Date(2026, 11, 31, 12),
    action: (p) => p.locator('td.today.outside .cal-daynum').waitFor(),
  },
];

// Optionale Eingrenzung für die lokale Iteration: A11Y_ONLY="<Text>" prüft nur Einträge, deren Pfad oder Name den Text enthält.
// Der vollständige Lauf (ohne die Variable) bleibt das Maß für CI und Commit.
const only = process.env.A11Y_ONLY ?? '';

const browser = await chromium.launch();
let failures = 0;
for (const scheme of ['light', 'dark']) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, colorScheme: scheme, locale: 'de-DE' });
  for (const entry of only ? pages.filter((e) => (typeof e === 'string' ? e : (e.name ?? e.path)).includes(only)) : pages) {
    const { path, name, action, fixedTime } = typeof entry === 'string' ? { path: entry } : entry;
    const label = name ?? path;
    const page = await ctx.newPage();
    // Feste Uhrzeit (Date.now/new Date) für datumsabhängige Szenarien; Timer laufen weiter.
    if (fixedTime) await page.clock.setFixedTime(fixedTime);
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(300);
    if (action) { await action(page); await page.waitForTimeout(450); }
    if (entry.check) {
      for (const problem of await entry.check(page)) {
        failures++;
        console.log(`✖ [${scheme}] ${label}: ${problem}`);
      }
    }
    const { violations } = await axe(page).analyze();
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
// Überlauf auf schmalen Screens (320 und 360 px, hell): Karte, Gruppe und Dialog dürfen nicht breiter sein als ihr
// Inhalt – .card schneidet mit overflow: hidden rechts ab. Regression für die Vergleichstabelle der Unterkünfte.
// In denselben Breiten läuft auch axe, weil Regeln wie „Scrollfläche muss fokussierbar sein“ erst dort zuschlagen.
for (const width of [320, 360]) {
  const ctx = await browser.newContext({ viewport: { width, height: 844 }, locale: 'de-DE' });
  for (const entry of pages) {
    const { path, name, action, fixedTime } = typeof entry === 'string' ? { path: entry } : entry;
    const label = name ?? path;
    if (only && !label.includes(only)) continue;
    const page = await ctx.newPage();
    if (fixedTime) await page.clock.setFixedTime(fixedTime);
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(300);
    if (action) { await action(page); await page.waitForTimeout(450); }
    // entry.check läuft hier wie in der Hauptschleife – manche Prüfungen räumen ihre Simulation auf (Offline-Flag).
    if (entry.check) {
      for (const problem of await entry.check(page)) {
        failures++;
        console.log(`✖ [${width}px] ${label}: ${problem}`);
      }
    }
    const wide = await page.evaluate(() =>
      [...document.querySelectorAll('.card, .group, [role=dialog]')]
        .filter((e) => e.scrollWidth > e.clientWidth + 1)
        .map((e) => `${e.tagName}.${String(e.className).slice(0, 30)} ${e.scrollWidth}>${e.clientWidth}`));
    for (const w of wide) {
      failures++;
      console.log(`✖ [${width}px] ${label} läuft aus der Karte: ${w}`);
    }
    const { violations } = await axe(page).analyze();
    for (const v of violations) {
      const blocking = v.impact === 'serious' || v.impact === 'critical';
      if (blocking) failures++;
      console.log(`${blocking ? '✖' : '·'} [${width}px] ${label} ${v.id} (${v.impact}): ${v.help}`);
      for (const n of v.nodes.slice(0, 3)) console.log(`    ${n.target.join(' ')}  ${(n.failureSummary ?? '').split('\n')[1] ?? ''}`);
    }
    await page.close();
  }
  await ctx.close();
}
// Computer: Seitenleiste, Reiter der Reise und zwei Spalten gibt es erst ab 1024 px (lib/useWide.ts). Geprüft wird an der
// Grenze und bei üblicher Breite, je einmal hell und dunkel, dazu, dass weder die Seite noch die Reiter überlaufen.
const widePages = [
  '/', '/jetzt', '/welt', '/calendar', '/calendar?ansicht=jahr', '/more', '/deadlines', '/leave', '/trips/t1', '/trips/t2', '/trips/t3', '/trips/t6', '/trips/t1/activities', '/trips/t1/routes',
  '/trips/t1/accommodation', '/trips/t1/map', '/trips/t1/costs', '/trips/t1/costs?ansicht=ausgaben', '/trips/t1/costs?ansicht=ausgleich',
  '/trips/t1/deadlines', '/trips/t1/packing', '/trips/t1/people',
  {
    path: '/trips/t1/map',
    name: '/trips/t1/map (Tag gewählt)',
    action: async (p) => {
      await p.locator('[aria-controls="tagwahl-raster"]').click();
      await p.locator('#tagwahl-raster button').nth(2).click();
      await p.getByText(/^Route am/).waitFor();
    },
  },
];
for (const [width, scheme] of [[1024, 'light'], [1280, 'dark']]) {
  const ctx = await browser.newContext({ viewport: { width, height: 800 }, colorScheme: scheme, locale: 'de-DE' });
  for (const entry of widePages) {
    const { path, name, action } = typeof entry === 'string' ? { path: entry } : entry;
    const label = name ?? path;
    if (only && !label.includes(only)) continue;
    const page = await ctx.newPage();
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(300);
    if (action) { await action(page); await page.waitForTimeout(450); }
    const over = await page.evaluate(() => {
      const bar = document.querySelector('nav[aria-label="Bereiche der Reise"]');
      const found = [...document.querySelectorAll('.card, .group')].filter((e) => e.scrollWidth > e.clientWidth + 1).map((e) => e.className.slice(0, 40));
      if (document.documentElement.scrollWidth > window.innerWidth) found.push('Seite');
      if (bar && bar.scrollWidth > bar.clientWidth) found.push('Reiter der Reise');
      if (location.pathname.startsWith('/trips/') && !bar) found.push('Reiter der Reise fehlen');
      if (document.querySelectorAll('h1').length !== 1) found.push(`${document.querySelectorAll('h1').length} Hauptüberschriften`);
      return found;
    });
    for (const o of over) {
      failures++;
      console.log(`✖ [${width}px ${scheme}] ${label}: ${o}`);
    }
    const { violations } = await axe(page).analyze();
    for (const v of violations) {
      const blocking = v.impact === 'serious' || v.impact === 'critical';
      if (blocking) failures++;
      console.log(`${blocking ? '✖' : '·'} [${width}px ${scheme}] ${label} ${v.id} (${v.impact}): ${v.help}`);
      for (const n of v.nodes.slice(0, 3)) console.log(`    ${n.target.join(' ')}  ${(n.failureSummary ?? '').split('\n')[1] ?? ''}`);
    }
    await page.close();
  }
  await ctx.close();
}
// Kurze Seiten: Mit den Beispieldaten passen diese Seiten auf einen Bildschirm (installierte App auf einem iPhone 15:
// 393 × 793 px, unten 34 px für die Home-Leiste). Wächst eine darüber hinaus, scrollt sie nur wegen ihres Aufbaus.
const shortPages = [
  '/', '/welt', '/calendar', '/calendar?ansicht=jahr', '/more', '/trips/t1', '/trips/t1/activities', '/trips/t1/routes', '/trips/t1/accommodation', '/trips/t1/map',
  '/trips/t1/costs', '/trips/t1/deadlines', '/trips/t1/packing', '/trips/t1/people', '/deadlines', '/leave', '/zuhause', '/import',
  { path: '/deadlines', name: '/deadlines (Reiter Termine)', action: (p) => p.getByRole('tab', { name: /^Termine/ }).click() },
  { path: '/leave', name: '/leave (Reiter Empfehlung)', action: (p) => p.getByRole('tab', { name: 'Empfehlung' }).click() },
];
const phone = await browser.newContext({ viewport: { width: 393, height: 793 }, locale: 'de-DE' });
for (const entry of shortPages) {
  const { path, name, action } = typeof entry === 'string' ? { path: entry } : entry;
  const label = name ?? path;
  if (only && !label.includes(only)) continue;
  const page = await phone.newPage();
  await page.goto(base + path, { waitUntil: 'networkidle' });
  await page.addStyleTag({ content: ':root { --safe-bottom: 34px !important; }' });
  if (action) await action(page);
  await page.waitForTimeout(450);
  const over = await page.evaluate(() => document.documentElement.scrollHeight - window.innerHeight);
  if (over > 0) {
    failures++;
    console.log(`✖ [393 × 793] ${label}: ${over} px zu lang für einen Bildschirm`);
  }
  // Zeilen, die seitlich wischen, geben senkrecht nicht nach: Ein paar Pixel zu viel Inhalt, und sie wackeln unter dem Finger.
  const loose = await page.evaluate(() => [...document.querySelectorAll('body *')]
    .filter((e) => /auto|scroll/.test(getComputedStyle(e).overflowY) && e.clientHeight > 0)
    .map((e) => ({ px: e.scrollHeight - e.clientHeight, what: e.getAttribute('aria-label') ?? e.className }))
    .filter((e) => e.px > 0 && e.px <= 16));
  for (const e of loose) {
    failures++;
    console.log(`✖ [393 × 793] ${label}: „${e.what}“ lässt sich ${e.px} px senkrecht schieben`);
  }
  await page.close();
}
await phone.close();
// #43: Das Reise-Menü bleibt auf jeder Reiseansicht 44 px hoch treffbar, auch auf schmalen Phones.
// Die Trefferfläche hängt nicht am Farbschema, deshalb nur einmal.
// Die Reise „t2" steht im Mock unter „Nur ansehen" – dort gibt es das Menü richtigerweise nicht.
// Auf der Karte steht am Handy an dieser Stelle der Filter.
const tripViews = pages.filter((entry) => typeof entry === 'string' && /^\/trips\/t[13](\/|$)/.test(entry) && !entry.endsWith('/map'));
const ctx2 = await browser.newContext({ viewport: { width: 390, height: 844 }, colorScheme: 'light', locale: 'de-DE' });
for (const width of [320, 360, 390]) {
  for (const path of tripViews) {
    if (only && !path.includes(only)) continue;
    const page = await ctx2.newPage();
    await page.setViewportSize({ width, height: 844 });
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(250);
    // Erst wenn der Reisekopf dasteht, wird gemessen – fehlt das Menü, ist das selbst ein Befund.
    const present = await page.locator(TRIP_MENU).first().waitFor({ timeout: 5000 }).then(() => true, () => false);
    if (!present) {
      failures++;
      console.log(`✖ [${width}px] ${path}: Reise-Menü fehlt`);
      await page.close();
      continue;
    }
    const small = await hitAreaViolations(page, { only: TRIP_MENU });
    for (const s of small) {
      failures++;
      console.log(`✖ [${width}px] ${path}: Reise-Menü treffbar nur ${s.width}×${s.height} px (${s.need} < 44)`);
    }
    await page.close();
  }
}
await ctx2.close();
await browser.close();
console.log(failures ? `${failures} blockierende Befunde` : 'Keine blockierenden Befunde');
process.exit(failures ? 1 : 0);
