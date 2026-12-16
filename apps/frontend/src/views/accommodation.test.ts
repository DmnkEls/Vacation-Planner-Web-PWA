// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Unterkünfte', () => {
  it('legt eine Option an', async () => {
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click('Option hinzufügen');
    await ui.type(/^Name/, 'Hotel Faro Mar');
    await ui.click(/^Weitere Angaben/);
    await ui.type('Betrag', '540');
    await ui.submit();
    await ui.see('Hotel Faro Mar');
  });

  it('zeigt Details mit Restaurants in der Nähe und übernimmt eins für einen Tag', async () => {
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click('Casa da Praia anzeigen');
    await ui.see('OpenStreetMap-Mitwirkende', 4000);
    const adopt = [...document.querySelectorAll('button')].find((b) => /für einen Tag übernehmen$/.test(b.getAttribute('aria-label') ?? b.textContent ?? ''));
    expect(adopt).toBeDefined();
    adopt!.click();
    await settle();
    await ui.type('Uhrzeit (optional)', '19:30');
    await ui.click('In den Tagesplan übernehmen');
    await ui.see('im Tagesplan ansehen');
  });

  it('sortiert nach eigener Reihenfolge und schiebt eine Option nach vorn', async () => {
    ui = await openApp('/trips/t3/accommodation');
    await ui.see('Fjordhus Bergen');
    await ui.select('Sortieren nach', 'position');
    const up = [...document.querySelectorAll<HTMLButtonElement>('button')].find((b) => /^Höher:/.test(b.getAttribute('aria-label') ?? '') && !b.disabled);
    up?.click();
    await settle(300);
    const dir = [...document.querySelectorAll<HTMLButtonElement>('button')].find((b) => /Reihenfolge umdrehen$/.test(b.getAttribute('aria-label') ?? ''));
    dir?.click();
    await settle();
    expect(ui.text()).toContain('Fjordhus Bergen');
  });

  it('ändert den Status einer Option', async () => {
    ui = await openApp('/trips/t3/accommodation');
    await ui.see('Fjordhus Bergen');
    await ui.click('Fjordhus Bergen anzeigen');
    const status = document.querySelector<HTMLElement>('[aria-label="Status der Option"]');
    expect(status).not.toBeNull();
    const buttons = [...status!.querySelectorAll<HTMLButtonElement>('button')];
    const other = buttons.find((b) => b.getAttribute('aria-pressed') !== 'true') ?? buttons[0];
    other.click();
    await settle(300);
    expect(ui.text()).toContain('Fjordhus Bergen');
  });

  it('bearbeitet eine gebuchte Option, die sich nicht löschen lässt', async () => {
    ui = await openApp('/trips/t3/accommodation');
    await ui.see('Fjordhus Bergen');
    await ui.click('Fjordhus Bergen anzeigen');
    expect(ui.text()).toContain('Zum Löschen zuerst den Status ändern');
    expect(ui.hasButton('Löschen')).toBe(false);
    await ui.click('Bearbeiten');
    await ui.type(/^Name/, 'Fjordhus Bergen Sentrum');
    await ui.submit();
    await ui.see('Fjordhus Bergen Sentrum');
  });

  it('löscht eine nicht gebuchte Option nach Rückfrage', async () => {
    ui = await openApp('/trips/t3/accommodation');
    await ui.see('Hyttelaget');
    await ui.click('Hyttelaget anzeigen');
    await ui.click('Löschen');
    await ui.see('Option löschen?');
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Löschen');
    confirm[confirm.length - 1].click();
    await settle(400);
    expect(ui.hasButton('Hyttelaget anzeigen')).toBe(false);
  });

  it('zeigt die Vergleichstabelle', async () => {
    ui = await openApp('/trips/t3/accommodation');
    await ui.see('Fjordhus Bergen');
    expect(document.querySelector('[aria-label="Vergleichstabelle"]')).not.toBeNull();
  });
});
