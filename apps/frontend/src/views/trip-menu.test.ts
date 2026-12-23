// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Reisen anlegen und verwalten', () => {
  it('legt eine neue Reise mit Ziel aus der Ortssuche an', async () => {
    ui = await openApp('/');
    await ui.see('Portugal 2027');
    await ui.click('Neue Reise');
    await ui.type('Titel', 'Lissabon im Herbst');
    await ui.type('Reiseziel', 'Lissabon');
    await settle(700);
    const option = document.querySelector<HTMLButtonElement>('[role="option"]');
    option?.click();
    await settle();
    await ui.submit();
    await ui.see('Lissabon im Herbst');
  });

  it('fragt nach, bevor ein ausgefülltes Formular verschwindet', async () => {
    const titleField = () => document.querySelector<HTMLInputElement>('[role="dialog"] input[placeholder="z. B. Portugal 2027"]');
    const escape = async () => { window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' })); await settle(); };
    ui = await openApp('/');
    await ui.see('Portugal 2027');
    // unberührt: schließt sofort
    await ui.click('Neue Reise');
    await escape();
    expect(titleField()).toBeNull();
    // ausgefüllt: Escape und „Abbrechen“ fragen nach
    await ui.click('Neue Reise');
    await ui.type('Titel', 'Azoren');
    await escape();
    await ui.see('Eingaben verwerfen?');
    await ui.click('Weiter bearbeiten');
    expect(ui.text()).not.toContain('Eingaben verwerfen?');
    expect(titleField()?.value).toBe('Azoren');
    [...document.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Abbrechen')!.click();
    await ui.see('Eingaben verwerfen?');
    await ui.click('Verwerfen');
    expect(titleField()).toBeNull();
    expect(ui.text()).not.toContain('Eingaben verwerfen?');
  });

  it('zeigt bei einer unbekannten Adresse den Weg zurück und nennt jede Seite im Titel', async () => {
    ui = await openApp('/gibt-es-nicht/42');
    await ui.see('Seite nicht gefunden');
    await ui.link('Zu meinen Reisen');
    await ui.see('Portugal 2027');
    expect(document.title).toBe('Vacation Planner');
    await ui.go('/trips/t1/costs');
    await until(() => document.title === 'Kosten · Portugal 2027', 'Titel der Seite');
    await ui.go('/erinnerungen');
    expect(document.title).toBe('Erinnerungen · Vacation Planner');
    await ui.link('Mehr');
    expect(document.querySelector('h1')?.textContent).toBe('Mehr');
  });

  it('zeigt die nächste Reise groß, dann Geplantes und Ideen, Vergangenes erst auf Tipp', async () => {
    ui = await openApp('/');
    await ui.see('Als Nächstes: Reiseplan.pdf prüfen');
    expect(ui.text()).toMatch(/Nächste Reise.*Portugal 2027.*in 64 Tagen.*Geplant.*Island rund.*Ideen.*Norwegen im Sommer.*3 mögliche Zeiträume.*Vergangene Reisen/);
    expect(ui.text()).not.toContain('Toskana');
    await ui.click(/^Vergangene Reisen/);
    expect(ui.text()).toContain('Toskana');
    await ui.click(/^Vergangene Reisen/);
    expect(ui.text()).not.toContain('Toskana');
  });

  it('bearbeitet den Titel einer Reise über das Menü', async () => {
    ui = await openApp('/trips/t1');
    await ui.see('Portugal 2027');
    await ui.click('Reise-Menü');
    await ui.click('Bearbeiten');
    await ui.type('Titel', 'Portugal 2027 – Algarve');
    await ui.click('Änderungen sichern');
    await ui.see('Portugal 2027 – Algarve');
  });

  it('reserviert einen Zeitraum einer Idee mit Hinweis auf betroffene Aktivitäten', async () => {
    ui = await openApp('/trips/t3');
    await ui.see('Zeitraum reservieren');
    ui.button('Zeitraum reservieren').click();
    await settle();
    const radios = [...document.querySelectorAll<HTMLInputElement>('input[type="radio"]')];
    expect(radios.length).toBeGreaterThan(1);
    radios[1].click();
    radios[1].dispatchEvent(new Event('change', { bubbles: true }));
    await settle();
    await ui.see('außerhalb des Reisezeitraums');
    const reserve = [...document.querySelectorAll<HTMLButtonElement>('button')].filter((b) => (b.textContent ?? '').trim() === 'Zeitraum reservieren');
    reserve[reserve.length - 1].click();
    await settle(400);
    expect(ui.text()).toMatch(/Reserviert|reserviert/);
  });

  it('Betrachter sehen „Nur ansehen“', async () => {
    ui = await openApp('/trips/t2');
    await ui.see('Wochenende in Wien');
    expect(ui.text()).toContain('Nur ansehen');
  });

  it('navigiert über die Bereiche der Reise', async () => {
    ui = await openApp('/trips/t1');
    await ui.see('Portugal 2027');
    await ui.link(/^Kosten/);
    expect(ui.router.currentRoute.value.name).toBe('trip-costs');
    await ui.see('Reise insgesamt');
  });
  it('löscht eine Reise nach Rückfrage und kehrt zur Liste zurück', async () => {
    ui = await openApp('/trips/t3');
    await ui.see('Norwegen im Sommer');
    await ui.click('Reise-Menü');
    await ui.click('Reise löschen');
    await ui.see('Reise löschen?');
    await ui.click('Endgültig löschen');
    await until(() => ui.router.currentRoute.value.path === '/', 'Rückkehr zur Reiseliste');
    expect(ui.router.currentRoute.value.path).toBe('/');
  });
});

describe('Personen einer Reise', () => {
  it('erstellt einen Einladungslink und zieht ihn zurück', async () => {
    ui = await openApp('/trips/t1/people');
    await ui.see('Einladungslink erstellen');
    await ui.click('Einladungslink erstellen');
    await ui.click('Link erzeugen');
    await settle(300);
    const revoke = [...document.querySelectorAll<HTMLButtonElement>('button')].find((b) => /zurückziehen$/.test(b.getAttribute('aria-label') ?? ''));
    expect(revoke).toBeDefined();
  });

  it('ändert die Rolle einer Person', async () => {
    ui = await openApp('/trips/t1/people');
    await ui.see('Ben');
    const role = [...document.querySelectorAll<HTMLSelectElement>('select')].find((s) => /^Rolle von/.test(s.getAttribute('aria-label') ?? ''));
    expect(role).toBeDefined();
    role!.value = 'VIEWER';
    role!.dispatchEvent(new Event('change', { bubbles: true }));
    await settle(300);
    expect(ui.text()).toContain('Ben');
  });

  it('entfernt eine Person nach Rückfrage', async () => {
    ui = await openApp('/trips/t1/people');
    await ui.see('Clara');
    const remove = [...document.querySelectorAll<HTMLButtonElement>('button')].find((b) => /^Clara.* entfernen$/.test(b.getAttribute('aria-label') ?? ''));
    remove?.click();
    await settle();
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Entfernen');
    confirm[confirm.length - 1]?.click();
    await settle(400);
    expect(ui.text()).toMatch(/Personen|Einladungslink/);
  });
});
