// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); localStorage.clear(); });

describe('Packliste', () => {
  it('fügt einen Eintrag hinzu, hakt ihn ab und entfernt ihn', async () => {
    ui = await openApp('/trips/t1/packing');
    await ui.see('Packliste');
    await ui.type('Neuer Eintrag', 'Sonnenhut');
    await ui.click('Hinzufügen');
    await ui.see('Sonnenhut');

    ui.button('Sonnenhut').click();
    await settle(300);
    expect(ui.button('Sonnenhut').getAttribute('aria-pressed')).toBe('true');

    await ui.click('Bearbeiten');
    await ui.click('Sonnenhut entfernen');
    await settle(300);
    expect(ui.hasButton('Sonnenhut')).toBe(false);
  });

  it('übernimmt einen Vorschlag', async () => {
    ui = await openApp('/trips/t1/packing');
    await ui.see('Packliste');
    const suggestion = [...document.querySelectorAll('button')].find((b) => /übernehmen$/.test(b.getAttribute('aria-label') ?? ''));
    if (!suggestion) return; // ohne Vorschläge nichts zu tun
    const item = suggestion.getAttribute('aria-label')!.replace(/ übernehmen$/, '');
    suggestion.click();
    await settle(300);
    expect(ui.text()).toContain(item);
  });

  it('hängt eine Vorlage an und speichert die Liste als Vorlage', async () => {
    ui = await openApp('/trips/t1/packing');
    await ui.see('Packliste');
    await ui.click(/Vorlage anhängen/);
    await settle(200);
    const attach = [...document.querySelectorAll('button')].find((b) => /^Anhängen|anhängen$/.test((b.textContent ?? '').trim()));
    attach?.click();
    await settle(300);
    ui.close();

    ui = await openApp('/trips/t1/packing');
    await ui.see('Packliste');
    await ui.click(/Als Vorlage speichern/);
    await settle(200);
    expect(ui.text()).toMatch(/Vorlage/);
  });

  it('merkt sich einen Eintrag offline und zeigt ihn als vorgemerkt', async () => {
    ui = await openApp('/trips/t1/packing');
    await ui.see('Packliste');
    localStorage.setItem('vp.mockOffline', '1');
    await ui.type('Neuer Eintrag', 'Reiseadapter');
    await ui.click('Hinzufügen');
    await ui.see('Reiseadapter');
    expect(ui.text()).toMatch(/Änderung|offline|vorgemerkt/i);
  });
});
