// @vitest-environment happy-dom
// Übersicht einer Reise und „Jetzt“ mit den Beispieldaten: Portugal 2027 beginnt in 64 Tagen.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, clearOfflineData, type BookingReviewDto } from '../api/client';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

const steps = () => document.querySelector('section[aria-label="Als Nächstes"]');
const stepTitles = () => [...(steps()?.querySelectorAll('li a') ?? [])].map((a) => a.querySelector('.block')!.textContent!.replace(/\s/g, ' '));
const section = (label: string) => [...document.querySelectorAll('nav[aria-label="Bereiche"] a')].find((a) => a.textContent!.startsWith(label))!.textContent!.replace(/\s/g, ' ');

describe('Übersicht einer Reise', () => {
  it('zeigt höchstens drei nächste Schritte und alle auf Tipp', async () => {
    ui = await openApp('/trips/t1');
    await ui.see('Als Nächstes');
    await until(() => stepTitles().length === 3, 'drei Schritte');
    expect(stepTitles()).toEqual(['Reiseplan.pdf prüfen', 'Unterkunft auswählen', '300,00 € an den Veranstalter']);
    await ui.click('Alle anzeigen');
    expect(stepTitles().length).toBeGreaterThan(3);
    await ui.click('Weniger anzeigen');
    expect(stepTitles()).toHaveLength(3);
  });

  it('führt jeden Bereich mit seinem Stand', async () => {
    ui = await openApp('/trips/t1');
    await until(() => section('Packliste').includes('von'), 'Stand der Packliste');
    expect(section('Kosten')).toBe('Kosten1.638 € offen');
    expect(section('Unterkunft')).toBe('Unterkunft2 Optionen');
    expect(section('Personen')).toBe('Personen3 dabei');
    expect(section('Strecken')).toMatch(/^StreckenHinflug \d+\. \S+$/);
    expect(section('Karte')).toBe('Karte5 Orte');
    expect(document.querySelectorAll('nav[aria-label="Bereiche"] a')).toHaveLength(8);
  });

  it('öffnet Wetter und Sparplan als Fenster und zahlt dort ein', async () => {
    ui = await openApp('/trips/t1');
    await until(() => ui.hasButton(/^Wetter/) && ui.hasButton(/^Sparplan/), 'Kacheln');
    expect(document.querySelector('section[aria-label="Flüge"]')).toBeNull(); // der nächste Flug steht bei „Strecken“
    const icons = [...document.querySelectorAll('.tile')].map((t) => t.querySelector('svg[aria-hidden="true"] path')?.getAttribute('d'));
    expect(icons).toHaveLength(10);
    expect(new Set(icons).size).toBe(10); // jede Kachel hat ihr eigenes Symbol
    await ui.click(/^Wetter/);
    await ui.see('Wetterdaten:');
    await ui.click('Schließen');
    expect(ui.button(/^Sparplan/).textContent).toMatch(/600 von 1\.500\s€/);
    await ui.click(/^Sparplan/);
    await ui.type('Einzahlung', '50');
    await ui.click('Einzahlen');
    await until(() => /650 von/.test(ui.button(/^Sparplan/).textContent!), 'neuer Stand auf der Kachel');
  });

  it('markiert eine Zahlung als bezahlt, aktualisiert den Stand und nimmt es zurück', async () => {
    ui = await openApp('/trips/t1');
    await until(() => section('Kosten').includes('1.638'), 'offener Betrag');
    await ui.click(/^Bezahlt: 300,00 € an den Veranstalter/);
    await until(() => section('Kosten').includes('1.338'), 'kleinerer Betrag');
    expect(stepTitles()).not.toContain('300,00 € an den Veranstalter');
    await ui.see('Veranstalter, Rate 1 als bezahlt markiert');
    await ui.click('Rückgängig');
    await until(() => section('Kosten').includes('1.638'), 'alter Betrag');
    expect(stepTitles()).toContain('300,00 € an den Veranstalter');
  });

  it('bestätigt Eingetragenes aus einem Import', async () => {
    ui = await openApp('/trips/t1');
    await until(() => stepTitles().length === 3, 'Schritte');
    await ui.click('Alle anzeigen');
    const before = stepTitles().length;
    await ui.click(/^Bestätigen: /);
    await until(() => stepTitles().length === before - 1, 'ein Schritt weniger');
  });

  it.each([
    ['Aktivität', 'trip-activities', 'Neue Aktivität'],
    ['Ausgabe', 'trip-costs', 'Ausgabe'],
    ['Strecke', 'trip-routes', 'Neue Strecke'],
  ])('„+“ → %s öffnet dort das leere Formular, ohne „neu“ in der Adresse', async (label, name, dialog) => {
    ui = await openApp('/trips/t1');
    await ui.click('Hinzufügen');
    await ui.link(label);
    await until(() => ui.router.currentRoute.value.name === name, 'Seitenwechsel');
    await until(() => !!document.querySelector('[role="dialog"]')?.textContent?.includes(dialog), 'Formular');
    expect(document.querySelectorAll('[role="dialog"]')).toHaveLength(1);
    const { path, query } = ui.router.currentRoute.value;
    expect([path, 'neu' in query]).toEqual([`/trips/t1/${name.replace('trip-', '')}`, false]);
  });

  it('nimmt Mail-Text an und zeigt, dass er gelesen wird', async () => {
    ui = await openApp('/trips/t1');
    await ui.click('Hinzufügen');
    await ui.click('Mail-Text einfügen');
    await ui.click('Text auswerten');
    await ui.see('Füge den Text der Bestätigung ein.');
    await ui.type('Text der Bestätigung', 'Ihre Buchung LH 1172 am 25.02.');
    await ui.click('Text auswerten');
    await until(() => !document.querySelector('[role="dialog"]'), 'geschlossenes Blatt');
    await until(() => !!steps()?.textContent?.includes('Geteilter Text wird ausgewertet'), 'Hinweis zum Lesen');
  });

  it('bietet Betrachtern nichts zum Ändern an', async () => {
    ui = await openApp('/trips/t2');
    await ui.see('Unterkunft auswählen');
    expect(ui.hasButton('Hinzufügen')).toBe(false);
    expect(ui.hasButton(/^Bezahlt/)).toBe(false);
    expect(ui.hasButton('Zeitraum hinzufügen')).toBe(false);
  });

  it('stellt bei einer Idee die Zeiträume vor die nächsten Schritte und lässt sie bei archivierten Reisen weg', async () => {
    ui = await openApp('/trips/t3');
    await ui.see('Unterkunft auswählen');
    expect(ui.text()).toMatch(/Mögliche Zeiträume.*Als Nächstes.*Aktivitäten/);
    ui.close();
    ui = await openApp('/trips/t6');
    await until(() => section('Packliste').length > 0, 'Kacheln');
    await settle(200);
    expect(steps()).toBeNull();
    expect(ui.hasButton('Hinzufügen')).toBe(false);
  });
});

describe('Übersicht bei langsamer Verbindung', () => {
  const tiles = () => document.querySelector('nav[aria-label="Bereiche"]');
  const above = () => !!(steps()!.compareDocumentPosition(tiles()!) & Node.DOCUMENT_POSITION_FOLLOWING);
  /** Unterkünfte und Importe antworten erst nach `answer()`; auf Wunsch mit anderem Inhalt. */
  function slowly(change: { stays?: []; reviews?: BookingReviewDto[] } = {}) {
    let answer!: () => void;
    const gate = new Promise<void>((resolve) => { answer = resolve; });
    const stays = api.listAccommodation;
    const reviews = api.bookingReviews;
    vi.spyOn(api, 'listAccommodation').mockImplementation(async (id) => { await gate; return change.stays ?? stays(id); });
    vi.spyOn(api, 'bookingReviews').mockImplementation(async (id) => { await gate; return change.reviews ?? reviews(id); });
    return async () => { answer(); await settle(200); };
  }
  async function openedBefore() {
    ui = await openApp('/trips/t3');
    await until(() => stepTitles().length === 1, 'ein Schritt');
    ui.close();
  }
  afterEach(() => vi.restoreAllMocks());

  it('zeigt nach kurzem Warten den letzten bekannten Stand, die Schritte über den Kacheln', async () => {
    await openedBefore();
    const answer = slowly();
    ui = await openApp('/trips/t3');
    expect(tiles()).toBeNull(); // schnelle Antworten sollen nicht erst Altes zeigen
    await until(() => !!tiles(), 'Kacheln');
    expect(stepTitles()).toEqual(['Unterkunft auswählen']);
    expect(section('Aktivitäten')).toBe('Aktivitäten3 geplant');
    await answer();
    expect(stepTitles()).toEqual(['Unterkunft auswählen']);
    expect(above()).toBe(true);
  });

  it('lässt neue Schritte hinter „Alle anzeigen“, damit die Kacheln stehen bleiben', async () => {
    await openedBefore();
    const review = (itemId: string) => ({ itemId, kind: 'STAY', summary: `Hotel ${itemId}`, source: 'PDF' }) as unknown as BookingReviewDto;
    const answer = slowly({ reviews: [review('a'), review('b')] });
    ui = await openApp('/trips/t3');
    await until(() => !!tiles(), 'Kacheln');
    await answer();
    expect(stepTitles()).toEqual(['Unterkunft auswählen']);
    await ui.click('Alle anzeigen');
    expect(stepTitles()).toHaveLength(3);
  });

  it('hält den Platz frei, wenn die Schritte inzwischen erledigt sind', async () => {
    await openedBefore();
    vi.spyOn(HTMLElement.prototype, 'offsetHeight', 'get').mockReturnValue(115);
    const answer = slowly({ stays: [] });
    ui = await openApp('/trips/t3');
    await until(() => !!tiles(), 'Kacheln');
    await answer();
    expect(steps()).toBeNull();
    const note = [...document.querySelectorAll('p')].find((p) => p.textContent === 'Gerade ist nichts zu tun.')!;
    expect(note.parentElement!.style.minHeight).toBe('115px');
  });

  it('wartet beim ersten Öffnen kurz und stellt späte Schritte unter die Kacheln', async () => {
    clearOfflineData();
    const answer = slowly();
    ui = await openApp('/trips/t3');
    await settle(500);
    expect(tiles()).toBeNull();
    await ui.see('Lade …');
    await until(() => !!tiles(), 'Kacheln', 4000);
    expect(section('Unterkunft')).toBe('Unterkunft…'); // nicht „noch nichts“: Das weiß die Seite noch nicht
    expect(section('Personen')).toBe('Personennur du');
    expect(steps()).toBeNull();
    await answer();
    expect(stepTitles()).toEqual(['Unterkunft auswählen']);
    expect(above()).toBe(false);
  }, 10_000);
});

describe('Jetzt', () => {
  it('zeigt die nächste Reise und darunter, was in welchem Monat ansteht', async () => {
    ui = await openApp('/jetzt');
    await ui.see('300,00 € an den Veranstalter');
    expect(ui.text()).toContain('in 64 Tagen, ab ');
    expect(ui.text()).toContain('Portugal 2027 · Rate 1 von 2');
    expect(ui.text()).toMatch(/Flug Hamburg → \S+/);
    expect(ui.text()).toContain('Stornofrist: Fjordhus Bergen');
    await ui.click(/^Bezahlt: 300,00 €/);
    await until(() => !ui.hasButton(/^Bezahlt: 300,00 €/), 'Zahlung verschwunden');
    await ui.click('Rückgängig');
    await until(() => ui.hasButton(/^Bezahlt: 300,00 €/), 'Zahlung wieder da');
    await ui.link(/^.*Flug Hamburg/);
    expect(ui.router.currentRoute.value.name).toBe('trip-routes');
  });
});

describe('Mitten in der Reise', () => {
  const realNow = Date.now();
  beforeEach(() => {
    const day = new Date(realNow);
    day.setDate(day.getDate() + 65); // zweiter Reisetag von „Portugal 2027“
    vi.useFakeTimers({ toFake: ['Date'], now: day, shouldAdvanceTime: true });
  });
  afterEach(() => { vi.useRealTimers(); });

  it('steht die laufende Reise oben, mit „Heute“ als erster Zeile, und „Jetzt“ führt direkt in den Tagesplan', async () => {
    ui = await openApp('/');
    await ui.see(/Läuft gerade.*Portugal 2027.*Tag 2 von 15/);
    await ui.link(/^Portugal 2027/);
    await until(() => ui.router.currentRoute.value.name === 'trip', 'Übersicht');
    await ui.link(/^Heute/);
    await until(() => ui.router.currentRoute.value.name === 'trip-today', 'Tagesplan');
    await ui.go('/jetzt');
    await until(() => ui.router.currentRoute.value.name === 'trip-today', 'Umleitung');
  });
});
