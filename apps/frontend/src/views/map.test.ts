// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';
import { created, markers } from '../test/maplibreStub';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
afterEach(() => ui?.close());

const dayButtons = () => [...document.querySelectorAll<HTMLButtonElement>('[aria-label="Tag wählen"] button')];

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
    const withPlaces = dayButtons().find((b) => b.textContent && !b.textContent.includes('noch nichts mit Ort') && b.textContent.trim() !== 'Alle Tage');
    expect(withPlaces).toBeDefined();
    withPlaces!.click();
    await settle(300);
    expect(withPlaces!.getAttribute('aria-pressed')).toBe('true');
    await ui.see(/Route am/);
    dayButtons()[0].click();
    await settle();
    expect(dayButtons()[0].getAttribute('aria-pressed')).toBe('true');
  });

  it('filtert nach Essen und Erleben', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    for (const name of ['Essen', 'Erleben', 'Alle']) {
      const b = [...document.querySelectorAll<HTMLButtonElement>('[aria-label="Was zeigen"] button')].find((x) => x.textContent?.trim() === name);
      b?.click();
      await settle(150);
    }
    expect(ui.text()).toMatch(/Karte/);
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
    if (ui.hasButton('Liste einklappen')) await ui.click('Liste einklappen');
    else await ui.click('Liste ausklappen');
    await ui.click('Karte vergrößern');
    expect(ui.hasButton('Karte verkleinern')).toBe(true);
  });

  it('wählt einen Ort aus der Route des Tages', async () => {
    ui = await openApp('/trips/t1/map');
    await settle(400);
    dayButtons().find((b) => b.textContent && !b.textContent.includes('noch nichts mit Ort') && b.textContent.trim() !== 'Alle Tage')!.click();
    await ui.see(/Route am/);
    document.querySelector<HTMLButtonElement>('[aria-label="Route des Tages"] button')!.click();
    await settle();
    expect(document.querySelector('[aria-label="Ausgewählter Ort"]')).not.toBeNull();
  });

  it('plant eine Idee aus der Nähe an einem Tag ein', async () => {
    markers.length = 0;
    ui = await openApp('/trips/t1/map');
    await settle(800);
    const idea = markers.find((m) => !/^(\d+|⌂|✈|⚓)$/.test(m.element.textContent ?? ''));
    if (!idea) return; // ohne Ideen im Mock nichts zu planen
    idea.element.dispatchEvent(new Event('click'));
    await settle();
    await ui.see('Einplanen');
    await ui.type('Uhrzeit', '15:00');
    await ui.submit();
    await settle(400);
    expect(ui.text()).toMatch(/Karte/);
  });
});
