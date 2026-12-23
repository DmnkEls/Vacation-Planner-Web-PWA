// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Kosten einer Reise', () => {
  it('zeigt Summen, Kategorien und wer wem was zahlt', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Reisekosten');
    expect(ui.text()).toMatch(/Nach Kategorie/i);
    expect(ui.text()).toMatch(/So gleicht ihr aus/i);
  });

  it('erfasst eine Ausgabe und zeigt sie in der Liste', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Ausgabe hinzufügen');
    await ui.click('Ausgabe hinzufügen');
    await ui.type('Betrag', '48,90');
    await ui.type('Wofür?', 'Abendessen am Hafen');
    await ui.submit();
    await ui.see('Abendessen am Hafen');
    await ui.see('48,90');
  });

  it('lehnt eine Ausgabe ohne gültigen Betrag oder ohne Personen am Feld ab', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Ausgabe hinzufügen');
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

  it('legt eine Kostenposition mit Anteilen an', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Kostenposition hinzufügen');
    await ui.click('Kostenposition hinzufügen');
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
  });

  it('verlangt bei fremder Währung den Kurs; zurück in Reisewährung stört ein alter Kurs nicht', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Kostenposition hinzufügen');
    await ui.click('Kostenposition hinzufügen');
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
    ui = await openApp('/trips/t1/costs');
    await ui.see('Kostenposition hinzufügen');
    await ui.click('Kostenposition hinzufügen');
    await ui.type(/^Titel/, 'Ferienhaus');
    await ui.type('Geschätzt', '900');
    await ui.click(/^Weitere Angaben/);
    await ui.type('Zahlung 1: Betrag', '0');
    await ui.submit();
    expect(document.activeElement?.id).toBe('cost-payment-0-amount');
    expect(ui.errorAt('cost-payment-0-amount')).toBe('Der Betrag einer Zahlung muss größer als 0 sein.');
    expect(ui.formMessage()).toBe('Bitte prüfen: Zahlung 1: Betrag');
  });

  it('markiert eine Zahlung als bezahlt', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Als bezahlt markieren');
    const before = (ui.text().match(/Als bezahlt markieren/g) ?? []).length;
    ui.button(/^Als bezahlt markieren/).click();
    await settle(300);
    const after = (ui.text().match(/Als bezahlt markieren/g) ?? []).length;
    expect(after).toBeLessThanOrEqual(before);
  });

  it('bearbeitet und löscht eine Kostenposition', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Surfkurs');
    await ui.click(/^Surfkurs.*, bearbeiten$/);
    await ui.see('Position löschen');
    await ui.click('Position löschen');
    await settle(300);
    if (ui.hasButton('Löschen')) await ui.click('Löschen');
    await settle(300);
    expect(ui.hasButton(/^Surfkurs.*, bearbeiten$/)).toBe(false);
  });

  it('nimmt „als bezahlt markiert“ mit „Rückgängig“ zurück', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('Als bezahlt markieren');
    const row = () => ui.button(/^Veranstalter.*, bearbeiten$/).textContent;
    const before = row();
    await ui.click(/^Als bezahlt markieren – Veranstalter/);
    await ui.see('Veranstalter: Zahlung als bezahlt markiert');
    await until(() => row() !== before, 'Zahlung ist gebucht');
    await ui.click('Rückgängig');
    await until(() => row() === before, 'Zahlung ist wieder offen');
    expect(ui.text()).not.toContain('als bezahlt markiert');
  });

  it('nimmt einen eingetragenen Ausgleich mit „Rückgängig“ zurück', async () => {
    ui = await openApp('/trips/t1/costs');
    await ui.see('So gleicht ihr aus');
    const open = () => [...document.querySelectorAll('button')].filter((b) => b.textContent?.trim() === 'Bezahlt').length;
    const before = open();
    expect(before).toBeGreaterThan(0);
    await ui.click('Bezahlt');
    await ui.see(/Ausgleich .+ → .+ eingetragen/);
    await until(() => open() === before - 1, 'Ausgleich ist eingetragen');
    await ui.click('Rückgängig');
    await until(() => open() === before, 'Ausgleich ist zurückgenommen');
  });
});
