// @vitest-environment happy-dom
// Reise am Computer (ab 1024 px): Reiter statt Zurück-Link, zwei Spalten, Kartenvorschau. Am Handy bleibt der alte Aufbau.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, until, type OpenApp } from '../test/app';
import { created, markers } from '../test/maplibreStub';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

const WIDE = { width: 1280 };
let ui: OpenApp;
afterEach(() => ui?.close());

const tabs = () => [...document.querySelectorAll<HTMLAnchorElement>('nav[aria-label="Bereiche der Reise"] a')];
const current = () => tabs().filter((a) => a.getAttribute('aria-current') === 'page').map((a) => a.textContent!.trim());
const headings = () => [...document.querySelectorAll('h1')].map((h) => h.textContent!.trim());
const text = (selector: string) => document.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
const resize = async (width: number) => {
  window.dispatchEvent(new Event('resize')); // happy-dom hält jede Abfrage anfangs für falsch und meldet sonst den ersten Wechsel nicht
  (window as unknown as { happyDOM: { setViewport: (v: { width: number }) => void } }).happyDOM.setViewport({ width });
  await settle(100);
};

describe('Reise am Computer', () => {
  it('zeigt die Übersicht und alle Bereiche als Reiter und wechselt zwischen ihnen', async () => {
    ui = await openApp('/trips/t1', WIDE);
    await until(() => tabs().length === 9, 'neun Reiter');
    expect(tabs().map((a) => a.textContent!.trim()))
      .toEqual(['Übersicht', 'Aktivitäten', 'Strecken', 'Unterkunft', 'Karte', 'Kosten', 'Fristen', 'Packliste', 'Personen']);
    expect(current()).toEqual(['Übersicht']);
    expect(headings()).toEqual(['Portugal 2027']);
    tabs()[5].click();
    await until(() => current().join() === 'Kosten', 'Reiter Kosten');
    expect(headings()).toEqual(['Portugal 2027: Kosten']);
  });

  it('ersetzt die Bereichsliste durch Karte und Kosten', async () => {
    markers.length = 0;
    ui = await openApp('/trips/t1', WIDE);
    await until(() => !!document.querySelector('section[aria-label="Kosten"]') && markers.length > 0, 'Karte und Kosten');
    expect(text('section[aria-label="Kosten"] a')).toMatch(/^568 € bezahlt ?1\.638 € offen$/);
    expect(document.querySelector('nav[aria-label="Bereiche"]')).toBeNull();
    expect(document.querySelector('a[aria-label="Karte öffnen"]')?.getAttribute('href')).toBe('/trips/t1/map');
    expect(markers.some((m) => m.element.textContent === '⌂')).toBe(true);
    // Flughäfen fehlen, sonst zeigte die Vorschau halb Europa
    expect(markers.some((m) => m.element.className.includes('map-pin-route'))).toBe(false);
  });

  it('sagt, wenn nichts ansteht', async () => {
    ui = await openApp('/trips/t6', WIDE);
    await ui.see('Gerade ist nichts zu tun');
  });

  it('hebt in der Seitenleiste den Bereich und die offene Reise hervor', async () => {
    ui = await openApp('/trips/t1', WIDE);
    await until(() => !!document.querySelector('.side-item.current'), 'offene Reise');
    expect(text('.side-item.current')).toContain('Portugal 2027');
    expect(document.querySelector('.side-item.current')!.getAttribute('aria-current')).toBe('page');
    expect(text('.side-item.active')).toBe('Reisen');
    expect(document.querySelector('.side-item.active')!.getAttribute('aria-current')).toBe('true');
  });

  it('zeigt die Karte unter den Reitern mit nur einer Überschrift und das Feld erst nach der Wahl', async () => {
    ui = await openApp('/trips/t1/map', WIDE);
    await until(() => current().join() === 'Karte', 'Reiter Karte');
    await settle(400);
    expect(headings()).toEqual(['Portugal 2027: Karte']);
    expect(document.body.textContent).not.toMatch(/Route am/);
    document.querySelector<HTMLButtonElement>('[aria-controls="tagwahl-raster"]')!.click();
    await settle(50);
    [...document.querySelectorAll<HTMLButtonElement>('#tagwahl-raster button')]
      .find((b) => b.textContent!.trim() !== 'Alle Tage' && !b.textContent!.includes('noch nichts mit Ort'))!.click();
    await ui.see(/Route am/);
  });

  it('wechselt mit der Breite den Aufbau und behält den Knopf der Unterseite', async () => {
    ui = await openApp('/trips/t1/costs', WIDE);
    const add = () => document.querySelectorAll('#trip-head-actions button').length;
    await until(() => add() === 1, '„+“ im Kopf');
    await resize(390);
    expect(headings()).toEqual(['Kosten']);
    expect(tabs()).toHaveLength(0);
    expect(add()).toBe(1);
    await resize(1280);
    expect(headings()).toEqual(['Portugal 2027: Kosten']);
    expect(add()).toBe(1);
  });
});

describe('Reise am Handy', () => {
  it('lädt auf der Übersicht keine Karte und zeigt keine Reiter', async () => {
    created.length = 0;
    ui = await openApp('/trips/t1');
    await until(() => document.querySelectorAll('nav[aria-label="Bereiche"] a').length === 8, 'Bereichsliste');
    await settle(300);
    expect(created).toHaveLength(0);
    expect(tabs()).toHaveLength(0);
    expect(document.querySelector('section[aria-label="Kosten"]')).toBeNull();
  });
});
