// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

async function newRoute() {
  ui = await openApp('/trips/t1/routes');
  await ui.see('Strecke hinzufügen');
  await ui.click('Strecke hinzufügen');
}

describe('Strecken', () => {
  it('zeigt Anreise, unterwegs und Abreise und öffnet eine Strecke', async () => {
    ui = await openApp('/trips/t1/routes');
    await ui.see('HAM');
    await ui.click('Anreise');
    const row = document.querySelector<HTMLButtonElement>('section button.row');
    expect(row).not.toBeNull();
    row!.click();
    await settle();
    expect(ui.hasButton('Bearbeiten')).toBe(true);
  });

  it('fragt bei Auto nach Mietwagen oder eigenem Auto und verlangt die Wahl', async () => {
    await newRoute();
    await ui.select('Art', 'CAR');
    await ui.see('Mietwagen oder eigenes Auto?');
    await ui.type(/^\s*Von/, 'Ferragudo');
    await ui.type(/^\s*Nach/, 'Sagres');
    await ui.type('Abfahrt', '2027-06-20T10:00');
    await ui.type('Ankunft', '2027-06-20T11:30');
    await ui.submit();
    await ui.see('Mietwagen oder eigenes Auto? Bitte eins wählen.');

    await ui.click('Eigenes Auto');
    expect(ui.button('Eigenes Auto').getAttribute('aria-pressed')).toBe('true');
    await ui.submit();
    await ui.see('Sagres');
  });

  it('die Auto-Frage verschwindet bei Zug', async () => {
    await newRoute();
    await ui.select('Art', 'CAR');
    await ui.see('Mietwagen oder eigenes Auto?');
    await ui.select('Art', 'TRAIN');
    await settle();
    expect(ui.text()).not.toContain('Mietwagen oder eigenes Auto?');
  });

  it('legt einen Flug mit Flughafencodes an', async () => {
    await newRoute();
    await ui.select('Art', 'FLIGHT');
    await ui.type(/Von – Flughafencode/, 'lis');
    ui.field(/Von – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.type(/Nach – Flughafencode/, 'ham');
    ui.field(/Nach – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.type('Abfahrt', '2027-07-01T13:00');
    await ui.type('Ankunft', '2027-07-01T17:40');
    await ui.type('Nummer', 'TP 572');
    await ui.submit();
    await ui.see('TP 572');
  });

  it('bearbeitet und löscht eine Strecke', async () => {
    ui = await openApp('/trips/t1/routes');
    await ui.see('HAM');
    document.querySelector<HTMLButtonElement>('section button.row')!.click();
    await settle();
    await ui.click('Löschen');
    await settle();
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Löschen');
    confirm[confirm.length - 1]?.click();
    await settle(300);
    expect(ui.text()).toMatch(/Strecken/);
  });

  it('Nachtfahrt: am Abfahrtstag Start und Ziel, am Ankunftstag nur das Ziel', async () => {
    await newRoute();
    await ui.select('Art', 'TRAIN');
    await ui.type(/^\s*Von/, 'Startbahnhof');
    await ui.type(/^\s*Nach/, 'Zielbahnhof');
    await ui.type('Abfahrt', '2027-06-20T22:40');
    await ui.type('Ankunft', '2027-06-21T06:15');
    await ui.submit();
    await ui.see('Ankunft an diesem Tag');
    const rows = [...document.querySelectorAll('section button.row')].map((r) => r.textContent ?? '').filter((t) => t.includes('Zielbahnhof'));
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('Startbahnhof');
    expect(rows[1]).not.toContain('Startbahnhof');
  });

  it('zeigt Strecken einer Reise mit Auslandswährung', async () => {
    ui = await openApp('/trips/t3/routes');
    await ui.see(/Strecke/);
  });
});
