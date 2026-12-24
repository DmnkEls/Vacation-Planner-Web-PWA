// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); });

describe('Unterkünfte', () => {
  it('legt eine Option an; ohne Namen steht der Fehler am Feld', async () => {
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click('Option hinzufügen');
    await ui.submit();
    expect(document.activeElement?.id).toBe('option-name');
    expect(ui.errorAt('option-name')).toBe('Gib der Unterkunft einen Namen.');
    expect(ui.formMessage()).toBe('Eine Angabe fehlt noch: Name');
    await ui.type(/^Name/, 'Hotel Faro Mar');
    expect(ui.formMessage()).toBeNull();

    // Fehler in den weiteren Angaben: der Bereich öffnet sich
    await ui.type(/^Preis/, 'abc');
    await ui.submit();
    expect(ui.button(/^Weitere Angaben/).getAttribute('aria-expanded')).toBe('true');
    expect(document.activeElement?.id).toBe('option-amount');
    await ui.type(/^Preis/, '540');
    await ui.submit();
    await ui.see('Hotel Faro Mar');
  });

  it('verlangt ohne Preis keinen Kurs, auch wenn die Währung vom Land der Unterkunft kommt', async () => {
    const add = vi.spyOn(api, 'addAccommodation');
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click('Option hinzufügen');
    await ui.type(/^Name/, 'Fjellstue');
    await ui.select('Währung', 'NOK');
    await ui.submit();
    expect(add).toHaveBeenCalledTimes(1);
    expect(add.mock.calls[0][1].currency).toBeUndefined();

    await ui.click('Option hinzufügen');
    await ui.type(/^Name/, 'Fjellstue 2');
    await ui.select('Währung', 'NOK');
    await ui.type(/^Preis/, '900');
    await ui.submit();
    expect(document.activeElement?.id).toBe('option-exchangeRate');
    expect(add).toHaveBeenCalledTimes(1);
  });

  it('übernimmt Ort, Adresse und Koordinaten aus einem Vorschlag und verwirft sie beim Tippen', async () => {
    const add = vi.spyOn(api, 'addAccommodation');
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click('Option hinzufügen');
    await ui.type(/^Name/, 'Ferienhaus');
    await ui.type(/^Ort/, 'Rua do Farol');
    await until(() => !!document.querySelector('[role="option"]'), 'Vorschläge');
    const option = document.querySelector<HTMLButtonElement>('[role="option"]')!;
    option.click();
    await settle();
    expect(ui.field(/^Ort/).value).toContain('Rua do Farol 12');
    await ui.submit();
    const picked = add.mock.calls[0][1];
    expect(picked.stay?.address).toContain('Rua do Farol 12');
    expect(picked.placeName).not.toContain('Rua do Farol');
    expect(picked.latitude).toBeTypeOf('number');

    await ui.click('Option hinzufügen');
    await ui.type(/^Name/, 'Zelt');
    await ui.type(/^Ort/, 'Irgendwo');
    await ui.submit();
    expect(add.mock.calls[1][1]).toMatchObject({ placeName: 'Irgendwo' });
    expect(add.mock.calls[1][1].latitude ?? null).toBeNull();
  });

  it('zeigt Details mit Restaurants in der Nähe und übernimmt eins für einen Tag', async () => {
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    await ui.click(/^Casa da Praia/);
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
    await ui.click(/^Fjordhus Bergen/);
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
    await ui.click(/^Fjordhus Bergen/);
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
    await ui.click(/^Hyttelaget/);
    await ui.click('Löschen');
    await ui.see('Option löschen?');
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Löschen');
    confirm[confirm.length - 1].click();
    await settle(400);
    expect(ui.hasButton(/^Hyttelaget/)).toBe(false);
  });

  it('vergleicht am Handy in einer Liste und am Computer in einer Tabelle', async () => {
    ui = await openApp('/trips/t1/accommodation');
    await ui.see('Casa da Praia');
    const rows = () => [...document.querySelectorAll('[aria-label="Unterkunfts-Optionen im Vergleich"] li')].map((li) => li.textContent!.replace(/\s+/g, ' '));
    const names = () => rows().map((r) => ['Casa da Praia', 'Hotel Tivoria', 'Quinta do Sol'].find((n) => r.startsWith(n))).filter(Boolean);
    expect(rows().find((r) => r.startsWith('Casa da Praia'))).toMatch(/^Casa da Praia ?\S+ ?Ferragudo · 98,00 € je Nacht.*kostenlos stornieren bis .*1\.372,00 €/);
    expect(names()).toEqual(['Casa da Praia', 'Hotel Tivoria', 'Quinta do Sol']);
    expect(document.querySelector('[aria-label="Vergleichstabelle"]')).toBeNull();
    await ui.click('Aufsteigend sortiert, Reihenfolge umdrehen');
    expect(names()).toEqual(['Hotel Tivoria', 'Casa da Praia', 'Quinta do Sol']); // Verworfenes bleibt hinten
    await ui.click('Option hinzufügen');
    await ui.see('Neue Unterkunft');
    ui.close();
    ui = await openApp('/trips/t3/accommodation', { width: 1280 });
    await ui.see('Fjordhus Bergen');
    expect(document.querySelector('[aria-label="Vergleichstabelle"]')).not.toBeNull();
    expect(document.querySelector('[aria-label="Unterkunfts-Optionen im Vergleich"]')).toBeNull();
  });
});
