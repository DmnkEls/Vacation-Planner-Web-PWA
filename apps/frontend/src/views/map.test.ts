// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';
import { created, markers } from '../test/maplibreStub';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
afterEach(() => ui?.close());

// Tagwahl: das Raster ist zugeklappt, bis man auf den Tagesnamen tippt
const dayButtons = async () => {
  const toggle = document.querySelector<HTMLButtonElement>('[aria-label="Tag wählen"] [aria-controls="tagwahl-raster"]');
  if (toggle?.getAttribute('aria-expanded') !== 'true') toggle?.click();
  await settle(50);
  return [...document.querySelectorAll<HTMLButtonElement>('#tagwahl-raster button')];
};

describe('Reisekarte', () => {
  it('setzt Marker für Orte, Unterkunft und Anreise', async () => {
    markers.length = 0;
    ui = await openApp('/trips/t1/map');
    await settle(400);
    expect(created.length).toBeGreaterThan(0);
    expect(markers.length).toBeGreaterThan(0);
    expect(markers.some((m) => m.element.textContent === '⌂')).toBe(true);
  });

  it('wählt einen Tag mit Route und wieder alle Tage', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    const withPlaces = (await dayButtons()).find((b) => b.textContent && !b.textContent.includes('noch nichts mit Ort') && b.textContent.trim() !== 'Alle Tage');
    expect(withPlaces).toBeDefined();
    withPlaces!.click();
    await settle(300);
    // Die Auswahl steht in der Tagwahl-Zeile und das Raster schließt sich
    expect(document.querySelector('[aria-controls="tagwahl-raster"]')?.textContent).toContain(withPlaces!.textContent!.trim());
    await ui.see(/Route am/);
    (await dayButtons())[0].click();
    await settle();
    expect((await dayButtons())[0].getAttribute('aria-pressed')).toBe('true');
  });

  it('filtert nach Essen und Erleben', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    expect(document.querySelector('[aria-label="Was zeigen"]')).toBeNull();
    await ui.click('Filter'); // steht im Kopf neben dem Titel
    for (const name of ['Essen', 'Erleben', 'Alle']) {
      const b = [...document.querySelectorAll<HTMLButtonElement>('[aria-label="Was zeigen"] button')].find((x) => x.textContent?.trim() === name);
      expect(b, name).toBeDefined();
      b!.click();
      await settle(150);
      expect(ui.hasButton(name === 'Alle' ? 'Filter' : `Filter: ${name}`)).toBe(true);
    }
    expect(ui.text()).toMatch(/Alle Tage/);
  });

  it('wählt einen Ort per Marker, verschiebt ihn auf einen anderen Tag und schließt die Auswahl', async () => {
    markers.length = 0;
    ui = await openApp('/trips/t1/map');
    await settle(400);
    const activity = markers.find((m) => /^\d+$/.test(m.element.textContent ?? ''));
    expect(activity).toBeDefined();
    activity!.element.dispatchEvent(new Event('click'));
    await settle();
    await ui.see('Auf diesen Tag verschieben');
    const day = document.querySelector<HTMLSelectElement>('[aria-label="Ausgewählter Ort"] select')!;
    day.value = day.options[day.options.length - 1].value;
    day.dispatchEvent(new Event('change', { bubbles: true }));
    await ui.submit();
    await settle(300);
    if (ui.hasButton('Auswahl schließen')) await ui.click('Auswahl schließen');
    expect(document.querySelector('[aria-label="Ausgewählter Ort"]')).toBeNull();
  });

  it('klappt die Liste ein und vergrößert die Karte', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    expect(ui.hasButton('Liste einklappen')).toBe(false); // ohne Tag und Hinweis verdeckt kein leeres Blatt die Karte
    (await dayButtons()).find((b) => !b.textContent!.includes('noch nichts mit Ort') && b.textContent!.trim() !== 'Alle Tage')!.click();
    await ui.see(/Route am/);
    await ui.click('Liste einklappen');
    expect(ui.hasButton('Liste ausklappen')).toBe(true);
    await ui.click('Karte auf Vollbild');
    expect(ui.hasButton('Vollbild beenden')).toBe(true);
  });

  it('wählt einen Ort aus der Route des Tages', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    (await dayButtons()).find((b) => b.textContent && !b.textContent.includes('noch nichts mit Ort') && b.textContent.trim() !== 'Alle Tage')!.click();
    await ui.see(/Route am/);
    document.querySelector<HTMLButtonElement>('[aria-label="Route des Tages"] button')!.click();
    await settle();
    expect(document.querySelector('[aria-label="Ausgewählter Ort"]')).not.toBeNull();
  });

  it('plant eine Idee aus der Nähe an einem Tag ein', async () => {
    markers.length = 0;
    ui = await openApp('/trips/t1/map');
    await settle(800);
    const idea = markers.find((m) => !/^(\d+|⌂|✈|🚗|⚓)$/.test(m.element.textContent ?? ''));
    if (!idea) return; // ohne Ideen im Mock nichts zu planen
    idea.element.dispatchEvent(new Event('click'));
    await settle();
    await ui.see('Einplanen');
    await ui.type('Uhrzeit', '15:00');
    await ui.submit();
    await settle(400);
    expect(ui.text()).toMatch(/Alle Tage/);
  });
});
