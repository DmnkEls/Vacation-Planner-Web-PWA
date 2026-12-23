// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Erinnerungen je Person', () => {
  it('zeigt den Standard: Vortag um 20:00', async () => {
    ui = await openApp('/erinnerungen');
    await ui.see('Ausflüge und Touren');
    expect(ui.text()).toContain('Am Vortag, 20:00');
  });

  it('klappt den Zeitpunkt auf und wählt einen anderen Vorlauf', async () => {
    ui = await openApp('/erinnerungen');
    await ui.see('Zeitpunkt');
    await ui.click(/^Zeitpunkt/);
    await ui.click('2 Tage vorher');
    await settle(200);
    expect(ui.text()).toContain('2 Tage vorher, 20:00');
  });

  it('schaltet die Erinnerung aus und blendet den Zeitpunkt aus', async () => {
    ui = await openApp('/erinnerungen');
    await ui.see('Ausflüge und Touren');
    const box = () => document.querySelector<HTMLInputElement>('input[type="checkbox"]');
    expect(box()?.checked).toBe(true);
    box()?.click();
    await settle(200);
    expect(box()?.checked).toBe(false);
    expect(ui.text()).not.toContain('Zeitpunkt');
  });

  it('bietet nur volle Stunden an', async () => {
    ui = await openApp('/erinnerungen');
    await ui.see('Ausflüge und Touren');
    // Der Mock behält den Zustand zwischen den Tests: erst wieder einschalten
    const box = document.querySelector<HTMLInputElement>('input[type="checkbox"]');
    if (!box?.checked) { box?.click(); await settle(200); }
    await ui.see('Zeitpunkt');
    await ui.click(/^Zeitpunkt/);
    const select = document.querySelector<HTMLSelectElement>('select[aria-label="Uhrzeit der Erinnerung"]');
    const values = [...(select?.options ?? [])].map((o) => o.value);
    expect(values).toHaveLength(24);
    expect(values.every((v) => v.endsWith(':00'))).toBe(true);
  });
});
