// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.useRealTimers(); });

const view = () => ui.router.currentRoute.value.query.ansicht;
const activeTab = () => document.querySelector('[role="tab"][aria-selected="true"]')?.textContent?.trim();
const panel = () => document.getElementById('cost-panel')?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
const heading = (name: string) => [...document.querySelectorAll('h2')].find((h) => h.textContent?.trim() === name);
/** Zeilen unter einer Überschrift, z. B. „Offen“. */
const rows = (name: string) => [...(heading(name)?.nextElementSibling?.querySelectorAll('li') ?? [])].map((r) => r.textContent?.replace(/\s+/g, ' ').trim() ?? '');
const openPage = async (query = '') => {
  ui = await openApp(`/trips/t1/costs${query}`);
  await until(() => !document.querySelector('#cost-panel [role="status"]'), 'Kosten geladen');
};

describe('Kosten: Reiter', () => {
  it('beginnt mit „Geplant“ und wechselt per Tipp und Pfeiltaste, ohne Einträge im Verlauf', async () => {
    await openPage();
    expect(activeTab()).toBe('Geplant');
    expect(ui.text()).toContain('Reise insgesamt');
    await ui.click('Ausgaben');
    expect([activeTab(), view()]).toEqual(['Ausgaben', 'ausgaben']);
    expect(panel()).toContain('Mietwagen');
    document.querySelector('[role="tablist"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    await settle();
    expect([activeTab(), document.activeElement?.textContent?.trim()]).toEqual(['Ausgleich', 'Ausgleich']);
    expect(panel()).toMatch(/So gleicht ihr aus/);
    expect(document.getElementById('cost-panel')?.getAttribute('aria-labelledby')).toBe('cost-tab-ausgleich');
    document.querySelector('[role="tablist"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Home', bubbles: true }));
    await settle();
    expect(activeTab()).toBe('Geplant');
  });

  it('beginnt während der Reise mit „Ausgaben“; ein Link auf eine Zahlung führt trotzdem zu „Geplant“', async () => {
    const day = new Date();
    day.setDate(day.getDate() + 65); // zweiter Reisetag von „Portugal 2027“
    vi.useFakeTimers({ toFake: ['Date'], now: day, shouldAdvanceTime: true });
    await openPage();
    expect(activeTab()).toBe('Ausgaben');
    await ui.go('/trips/t1/deadlines');
    await until(() => ui.hasButton(/^Surfkurs.*Zahlung/), 'Frist');
    await ui.click(/^Surfkurs.*Zahlung/);
    await until(() => ui.router.currentRoute.value.name === 'trip-costs', 'Kosten');
    await until(() => activeTab() === 'Geplant', 'Reiter');
  });
});

describe('Kosten: Geplant', () => {
  it('trennt Offenes von Bezahltem und zeigt Kategorien erst auf Tipp', async () => {
    await openPage();
    expect(rows('Offen')).toHaveLength(2);
    expect(rows('Offen')[0]).toMatch(/^Veranstalter.*300,00 € fällig am.*1\.500,00 € offen/);
    expect(rows('Offen')[1]).toMatch(/^Surfkurs.*letzte Rate am.*138,00 € offen.*von 230,00 €/);
    expect(rows('Bezahlt')).toEqual([expect.stringMatching(/^Flüge Porto.*476,00 € bezahlt/)]);
    const details = () => document.getElementById('cost-details')!.style.display !== 'none';
    expect(details()).toBe(false);
    await ui.click(/^Reise insgesamt/);
    expect(details()).toBe(true);
    expect(document.getElementById('cost-details')!.textContent).toMatch(/Anreise & Transport.*Davon gebucht 476,00.*Davon geschätzt/s);
  });

  it('führt vom eigenen Stand zum Ausgleich', async () => {
    await openPage();
    await ui.click(/^Du (bekommst zurück|zahlst noch)/);
    expect(activeTab()).toBe('Ausgleich');
  });

  it('bezahlt eine Rate im Detail und nimmt sie mit „Rückgängig“ zurück', async () => {
    await openPage();
    const before = rows('Offen')[0];
    await ui.click(/^Veranstalter/);
    expect(document.querySelector('[role="dialog"]')?.textContent).toMatch(/Sonstiges, geschätzt.*Rate 1, fällig am.*Rate 2, fällig am.*Verteilung, gleichmäßig/s);
    await ui.click(/^Bezahlt: Rate 1/);
    await ui.see('Veranstalter, Rate 1 als bezahlt markiert');
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    await until(() => /1\.200,00 € offen.*von 1\.500,00 €/.test(rows('Offen').find((r) => r.startsWith('Veranstalter')) ?? ''), 'Rate ist gebucht');
    await ui.click('Rückgängig');
    await until(() => rows('Offen')[0] === before, 'Rate ist wieder offen');
  });

  it('zeigt bei bezahlten Raten, wann und von wem, und bei Fremdwährung den Originalbetrag', async () => {
    await openPage();
    await ui.click(/^Surfkurs/);
    const text = document.querySelector('[role="dialog"]')!.textContent!.replace(/\s+/g, ' ');
    expect(text).toMatch(/250,00 \$ zum Kurs 0,92/);
    expect(text).toMatch(/92,00 € \(100,00 \$\).*Rate 1, bezahlt am .* von Ben/);
    expect(text).toMatch(/Verteilung, Anteile 2 : 1 : 0/);
  });

  it('legt geplante Kosten mit Anteilen an', async () => {
    await openPage();
    await ui.click('Geplante Kosten hinzufügen');
    await ui.submit();
    expect(ui.formMessage()).toBe('Zwei Angaben fehlen noch: Titel und Geschätzt');
    await ui.type(/^Titel/, 'Mietwagen Algarve');
    await ui.type('Geschätzt', '450');
    await ui.click(/^Weitere Angaben/);
    await ui.click('Mit Anteilen');
    await ui.submit();
    expect(ui.formMessage()).toBe('Bitte prüfen: Verteilung');
    await ui.type('Anteil von Ben', '2');
    await ui.type('Anteil von Clara', '1');
    await ui.submit();
    await ui.see('Mietwagen Algarve');
    expect(rows('Offen').at(-1)).toMatch(/^Mietwagen Algarve.*Unterkunft, noch ohne Termin/);
  });

  it('verlangt bei fremder Währung den Kurs; zurück in Reisewährung stört ein alter Kurs nicht', async () => {
    await openPage();
    await ui.click('Geplante Kosten hinzufügen');
    await ui.type(/^Titel/, 'Museumspass');
    await ui.type('Geschätzt', '30');
    await ui.click(/^Weitere Angaben/);
    await ui.select('Währung', 'USD');
    await ui.submit();
    expect(ui.formMessage()).toBe('Bitte prüfen: Kurs: 1 USD in EUR');
    await ui.type(/^Kurs: 1 USD/, '0,92');
    await ui.select('Währung', 'EUR');
    await ui.submit();
    await ui.see('Museumspass');
    expect(ui.formMessage()).toBeNull();
  });

  it('zeigt eine unvollständige Zahlung an ihrem Feld', async () => {
    await openPage();
    await ui.click('Geplante Kosten hinzufügen');
    await ui.type(/^Titel/, 'Ferienhaus');
    await ui.type('Geschätzt', '900');
    await ui.click(/^Weitere Angaben/);
    await ui.type('Zahlung 1: Betrag', '0');
    await ui.submit();
    expect(document.activeElement?.id).toBe('cost-payment-0-amount');
    expect(ui.errorAt('cost-payment-0-amount')).toBe('Der Betrag einer Zahlung muss größer als 0 sein.');
    expect(ui.formMessage()).toBe('Bitte prüfen: Zahlung 1: Betrag');
  });

  it('bearbeitet aus dem Detail heraus: Danach stehen dort die neuen Werte, Löschen schließt alles', async () => {
    await openPage();
    await ui.click(/^Surfkurs/);
    await ui.click('Bearbeiten');
    await ui.type(/^Titel/, 'Surfkurs am Strand');
    await ui.submit();
    await until(() => document.querySelectorAll('[role="dialog"]').length === 1, 'Formular zu');
    expect(document.querySelector('[role="dialog"]')?.getAttribute('aria-label')).toBe('Surfkurs am Strand');
    await ui.click('Bearbeiten');
    await ui.click('Geplante Kosten löschen');
    await ui.click('Löschen');
    await until(() => !document.querySelector('[role="dialog"]'), 'alles zu');
    expect(rows('Offen').some((r) => r.startsWith('Surfkurs'))).toBe(false);
  });
});

describe('Kosten: Ausgaben', () => {
  it('erfasst eine Ausgabe und zeigt sie in der Liste', async () => {
    await openPage('?ansicht=ausgaben');
    await ui.click('Ausgabe hinzufügen');
    await ui.type('Betrag', '48,90');
    await ui.type('Wofür?', 'Abendessen am Hafen');
    await ui.submit();
    await until(() => /Abendessen am Hafen.*48,90/.test(panel()), 'neue Ausgabe');
  });

  it('lehnt eine Ausgabe ohne gültigen Betrag oder ohne Personen am Feld ab', async () => {
    await openPage('?ansicht=ausgaben');
    await ui.click('Ausgabe hinzufügen');
    await ui.type('Wofür?', 'Nichts');
    for (const b of document.querySelectorAll<HTMLButtonElement>('#expense-participants button[aria-pressed="true"]')) b.click();
    await ui.submit();
    expect(ui.formMessage()).toBe('Zwei Angaben fehlen noch: Betrag und Aufteilen auf');
    expect(ui.errorAt('expense-participants')).toBe('Wähl mindestens eine Person.');
    document.querySelector<HTMLButtonElement>('#expense-participants button')!.click();
    await ui.type('Betrag', '0');
    await ui.submit();
    expect(document.activeElement?.id).toBe('expense-amount');
    expect(ui.errorAt('expense-amount')).toBe('Bitte einen gültigen Betrag eingeben, z. B. 12,50.');
    expect(ui.formMessage()).toBe('Bitte prüfen: Betrag');
  });

  it('zeigt die Aufteilung und löscht erst nach einem zweiten Tipp, mit „Rückgängig“', async () => {
    await openPage('?ansicht=ausgaben');
    await ui.click(/^Mietwagen/);
    expect(document.querySelector('[role="dialog"]')?.textContent).toMatch(/96,50.*Bezahlt von Ben.*Aufgeteilt auf.*48,25.*48,25/s);
    await ui.click('Ausgabe löschen');
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(panel()).not.toContain('Mietwagen');
    await ui.click('Rückgängig');
    await until(() => panel().includes('Mietwagen'), 'Ausgabe ist wieder da');
  });

  it('„+“ unter „Ausgleich“ legt eine Ausgabe an und zeigt danach die Liste', async () => {
    await openPage('?ansicht=ausgleich');
    await ui.click('Ausgabe hinzufügen');
    expect(activeTab()).toBe('Ausgaben');
    expect(document.querySelector('[role="dialog"]')?.getAttribute('aria-label')).toBe('Neue Ausgabe');
  });
});

describe('Kosten: Ausgleich', () => {
  it('nimmt einen eingetragenen Ausgleich mit „Rückgängig“ zurück', async () => {
    await openPage('?ansicht=ausgleich');
    expect(panel()).toMatch(/Wer trägt was.*Anteil.*gezahlt.*offen/);
    const open = () => [...document.querySelectorAll('button')].filter((b) => b.textContent?.trim().startsWith('Bezahlt')).length;
    const before = open();
    expect(before).toBeGreaterThan(0);
    await ui.click(/^Bezahlt: /);
    await ui.see(/Ausgleich .+ → .+ eingetragen/);
    await until(() => open() === before - 1, 'Ausgleich ist eingetragen');
    await ui.click('Rückgängig');
    await until(() => open() === before, 'Ausgleich ist zurückgenommen');
  });
});

describe('Kosten: nur ansehen', () => {
  it('zeigt ohne Schreibrecht kein „+“, und eine leere Reise erklärt sich', async () => {
    ui = await openApp('/trips/t2/costs');
    await ui.see('Noch nichts geplant');
    expect(ui.hasButton('Geplante Kosten hinzufügen')).toBe(false);
    await ui.click('Ausgaben');
    await ui.see('Noch keine Ausgaben');
    expect(ui.hasButton('Ausgabe hinzufügen')).toBe(false);
  });
});
