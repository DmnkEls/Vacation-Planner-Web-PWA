// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';
import { created } from '../test/maplibreStub';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Welt-Tab', () => {
  it('zeichnet den Globus offline und zeigt geplante Länder auf Deutsch', async () => {
    created.length = 0;
    ui = await openApp('/welt');
    await settle(600);
    const m = created.at(-1) as unknown as { options: { style: { projection: { type: string }; sources: Record<string, unknown> } } };
    expect(m.options.style.projection.type).toBe('globe');
    // keine Kacheln aus dem Netz: nur die eingebaute Länderquelle
    expect(Object.keys(m.options.style.sources)).toEqual(['countries']);
    expect(document.body.textContent).toMatch(/Portugal/);
    expect(document.body.textContent).toMatch(/geplant/);
  });

  it('öffnet beim Antippen eines Landes das Blatt mit der Reise', async () => {
    ui = await openApp('/welt');
    await settle(600);
    const tab = (id: string) => document.querySelector(`#world-tab-${id}`)!;
    expect(tab('list').textContent).toMatch(/^Länder \(\d+\)$/);
    tab('list').dispatchEvent(new Event('click'));
    await settle(50);
    const row = [...document.querySelectorAll<HTMLButtonElement>('ul button')].find((b) => b.textContent?.includes('Portugal'));
    row?.click();
    await settle(50);
    const sheet = document.querySelector('[role="dialog"]');
    expect(sheet?.getAttribute('aria-label')).toBe('Portugal');
    expect(sheet?.textContent).toMatch(/Portugal 2027/);
    expect(tab('globe').getAttribute('aria-selected')).toBe('true'); // dahinter dreht sich der Globus zum Land
  });

  it('zeigt im Filter Bucketlist die Vorschläge statt des Globus', async () => {
    ui = await openApp('/welt');
    await settle(600);
    [...document.querySelectorAll<HTMLButtonElement>('[aria-label="Länder filtern"] button')].find((b) => b.textContent === 'Bucketlist')?.click();
    await settle(50);
    expect(document.body.textContent).toMatch(/Vorschläge aus deinen bereisten Ländern/);
  });
});
