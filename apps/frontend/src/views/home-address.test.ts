// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { HOME_ADDRESS_KEY, loadHomeAddress } from '../lib/homeAddress';
import * as addressSearch from '../lib/addressSearch';
import { openApp, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); localStorage.clear(); vi.restoreAllMocks(); });

const hits = () => [...document.querySelectorAll('ul[aria-label="Vorschläge"] button')].map((b) => b.textContent!.replace(/\s+/g, ' ').trim());

describe('Meine Adresse', () => {
  it('schlägt beim Tippen genaue Adressen vor und speichert mit einem Tipp', async () => {
    ui = await openApp('/zuhause');
    expect(ui.hasButton('Suchen')).toBe(false);
    await ui.type('Adresse suchen', 'Burgplatz 19');
    await until(() => hits().length > 0, 'Vorschläge');
    expect(hits()).toEqual(['Burgplatz 1947051 Duisburg', 'Burgplatz 1940213 Düsseldorf']);
    await ui.click(/^Burgplatz 19\s*47051/);
    expect(loadHomeAddress()).toEqual({ label: 'Burgplatz 19, 47051 Duisburg', latitude: 51.4352, longitude: 6.7623, exact: true });
    expect(ui.text()).toContain('Gespeichert nur auf diesem Gerät.');
    expect(ui.text()).not.toContain('nur Ort');
    expect(document.querySelector('input')).toBeNull();
  });

  it('sagt bei früher gespeicherten Orten, dass die Straße fehlt, und lässt sie ändern', async () => {
    localStorage.setItem(HOME_ADDRESS_KEY, JSON.stringify({ label: 'Bochum, Nordrhein-Westfalen, Deutschland', latitude: 51.48, longitude: 7.22 }));
    ui = await openApp('/zuhause');
    await ui.see('Mit Straße und Hausnummer werden die Wege genauer.');
    expect(ui.text()).toContain('nur Ort');
    await ui.click('Ändern');
    expect(document.activeElement).toBe(ui.field('Adresse suchen'));
    await ui.click('Abbrechen');
    expect(loadHomeAddress()?.label).toBe('Bochum, Nordrhein-Westfalen, Deutschland');
    await ui.click('Ändern');
    await ui.type('Adresse suchen', 'Duisburg');
    await until(() => hits().some((h) => h.endsWith('nur Ort')), 'Ort');
    await ui.click(/^Duisburg\s*Nordrhein-Westfalen/);
    expect(loadHomeAddress()).toMatchObject({ label: 'Duisburg, Nordrhein-Westfalen, Deutschland' });
    expect(loadHomeAddress()?.exact).toBeUndefined();
  });

  it('entfernt die Adresse und bietet „Rückgängig“ an', async () => {
    localStorage.setItem(HOME_ADDRESS_KEY, JSON.stringify({ label: 'Burgplatz 19, 47051 Duisburg', latitude: 51.4352, longitude: 6.7623, exact: true }));
    ui = await openApp('/zuhause');
    await ui.click('Adresse entfernen');
    expect(loadHomeAddress()).toBeNull();
    await ui.click('Rückgängig');
    await ui.see('47051 Duisburg');
    expect(loadHomeAddress()?.exact).toBe(true);
  });

  it('meldet, wenn nichts passt oder der Dienst nach einem zweiten Versuch nicht antwortet', async () => {
    ui = await openApp('/zuhause');
    await ui.type('Adresse suchen', 'Gibtesnicht 1');
    await ui.see('Keine Adresse gefunden. Prüfe Straße und Ort.');
    await ui.click('Eingabe löschen');
    expect(ui.text()).not.toContain('Keine Adresse gefunden');
    const search = vi.spyOn(addressSearch, 'searchAddresses').mockRejectedValue(new Error('503'));
    await ui.type('Adresse suchen', 'Burgplatz');
    await ui.see('Adresssuche gerade nicht erreichbar.', 4000);
    expect(search).toHaveBeenCalledTimes(2);
  });
});
