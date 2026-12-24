// @vitest-environment happy-dom
// Kurze Seiten: Was nicht auf den Bildschirm passt, liegt hinter Zeilen und Knöpfen, die ein Fenster öffnen.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { SUBDIVISIONS } from '../lib/calendar';
import { openApp, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); localStorage.clear(); });

const dialog = () => document.querySelector('[role="dialog"]');
const inDialog = () => dialog()?.textContent?.replace(/\s+/g, ' ') ?? '';
const title = () => document.querySelector('h1')!.textContent!.replace(/\s+/g, ' ').trim();

describe('Kalender', () => {
  it('nennt im Titel den Monat, blättert und führt zurück zu heute', async () => {
    ui = await openApp('/calendar');
    await ui.see('Reisen in diesem Monat');
    const start = title();
    expect(start).toMatch(/^Kalender, \S+ \d{4}$/);
    await ui.click('Nächster Monat');
    const next = title();
    expect(next).not.toBe(start);
    if (!ui.hasButton('Heute')) await ui.click('Nächster Monat');
    await ui.click('Heute');
    const now = new Date().toLocaleDateString('de-DE', { month: 'long', year: 'numeric' });
    expect(title()).toBe(`Kalender, ${now}`);
    expect(ui.hasButton('Heute')).toBe(false);
  });

  it('erklärt die Zeichen und zeigt Feiertage und freie Tage im Fenster', async () => {
    ui = await openApp('/calendar');
    await ui.see(/freie Werktage?, (1 Feiertag|\d+ Feiertage|keine Feiertage)/);
    await ui.click('Zeichen im Kalender');
    expect(inDialog()).toMatch(/Möglicher Zeitraum.*Reserviert.*Gebucht.*Feiertag/);
    await ui.click('Schließen');
    await ui.click(/^Frei und Feiertage/);
    expect(inDialog()).toMatch(/fest vergeben.*Längster freier Block.*Bundesland/);
    await ui.select('Bundesland', SUBDIVISIONS.find((s) => s.label === 'Bayern')!.code);
    expect(ui.field<HTMLSelectElement>('Bundesland').value).toBe(SUBDIVISIONS.find((s) => s.label === 'Bayern')!.code);
  });

  it('zeigt das Jahr mit einer Zeile je Monat, blättert jahrweise und öffnet einen Monat', async () => {
    ui = await openApp('/calendar', { width: 393 });
    await ui.see('Reisen in diesem Monat');
    const year = Number(title().slice(-4));
    await ui.click('Jahr');
    await until(() => title() === `Kalender, ${year}`, 'Jahr im Titel');
    const rows = () => [...document.querySelectorAll('#calendar-panel li button')].map((b) => b.querySelector('.sr-only')!.textContent!);
    expect(rows()).toHaveLength(12);
    expect(rows()[0]).toMatch(new RegExp(`^Januar ${year}\\. `));
    expect(rows().join(' ')).toMatch(/Portugal 2027, festgelegt, /);
    expect(rows().join(' ')).toMatch(/Norwegen im Sommer, möglich, /);
    await ui.click('Nächstes Jahr');
    expect(title()).toBe(`Kalender, ${year + 1}`);
    await ui.click(new RegExp(`^März ${year + 1}`));
    await until(() => title() === `Kalender, März ${year + 1}`, 'Monat');
    await ui.see('Reisen in diesem Monat');
  });
});

describe('Mehr', () => {
  it('führt alle Seiten in einer Liste, darunter Einstellungen und Profil', async () => {
    ui = await openApp('/more');
    const links = [...document.querySelectorAll('main ul a')].map((a) => a.textContent!.trim());
    expect(links).toEqual(['Fristen', 'Urlaubstage', 'Packlisten-Vorlagen', expect.stringMatching(/^Benachrichtigungen/), 'Erinnerungen', 'Meine Adresse', 'Buchung importieren']);
    await ui.select('Umrechnen in', 'USD');
    expect(ui.field<HTMLSelectElement>('Umrechnen in').value).toBe('USD');
    expect(ui.hasButton('Abmelden')).toBe(true);
  });
});

describe('Fristen', () => {
  it('hat Erinnerung und Push als Zeilen mit eigenem Fenster', async () => {
    ui = await openApp('/trips/t1/deadlines');
    await until(() => ui.hasButton('Push-Benachrichtigung'), 'Zeilen');
    expect(ui.button(/^Erinnerung/).textContent).toContain('7 und 2 Tage vorher');
    await ui.click('Push-Benachrichtigung');
    expect(inDialog()).toContain('Was auf dem Handy erscheint.');
  });

  it('lässt Betrachter die Erinnerung nur lesen', async () => {
    ui = await openApp('/trips/t2/deadlines');
    await ui.see('Tage vorher');
    expect(ui.hasButton(/^Erinnerung/)).toBe(false);
  });
});

describe('Packliste', () => {
  it('nennt den Stand über der Liste und öffnet Vorschläge und Teilen im Fenster', async () => {
    ui = await openApp('/trips/t1/packing');
    await ui.see('2 von 4 eingepackt');
    await until(() => ui.hasButton(/^Vorschläge/), 'Vorschläge');
    expect(ui.button(/^Vorschläge/).textContent).toMatch(/\d neue/);
    await ui.click(/^Vorschläge/);
    const adopt = () => [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')].filter((b) => /übernehmen$/.test(b.getAttribute('aria-label') ?? ''));
    const names = adopt().map((b) => b.getAttribute('aria-label')!.replace(/ übernehmen$/, ''));
    expect(names.length).toBeGreaterThan(0);
    for (let left = names.length; left > 0; left--) {
      adopt()[0].click();
      await until(() => adopt().length === left - 1, 'ein Vorschlag weniger');
    }
    expect(inDialog()).toContain('Alle Vorschläge stehen auf der Liste.');
    await ui.click('Schließen');
    expect(ui.hasButton(names[0])).toBe(true);
    await ui.see(`2 von ${4 + names.length} eingepackt`);
    await ui.click(/^Liste teilen/);
    await ui.click('Link erstellen');
    await ui.see('Aktiver Link seit');
    expect(ui.button(/^Liste teilen/).textContent).toContain('1 Link');
  });
});
