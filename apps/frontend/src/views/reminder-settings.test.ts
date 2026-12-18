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
    await ui.click('Zeitpunkt');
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
});
