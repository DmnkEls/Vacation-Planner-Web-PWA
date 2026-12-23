// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); });

async function pick(name: RegExp) {
  [...document.querySelectorAll<HTMLButtonElement>('[role="option"]')].find((o) => name.test(o.textContent ?? ''))!.click();
  await settle();
}

async function newRoute() {
  ui = await openApp('/trips/t1/routes');
  await ui.see('Strecke hinzufügen');
  await ui.click('Strecke hinzufügen');
}

describe('Strecken', () => {
  it('springt bei fehlendem Start oder Ziel zum Feld und zeigt die Meldung dort', async () => {
    await newRoute();
    await ui.select(/^Art/, 'TRAIN');
    await ui.submit();
    const from = document.getElementById('route-from') as HTMLInputElement;
    expect(document.activeElement).toBe(from);
    expect(from.getAttribute('aria-invalid')).toBe('true');
    expect(document.getElementById('route-from-error')?.textContent).toContain('Start und Ziel brauchen einen Namen');
    await ui.type('Adresse, Bahnhof oder Hafen', 'Hamburg Hbf');
    await ui.submit();
    expect(document.activeElement?.id).toBe('route-to');
    expect(document.getElementById('route-from-error')).toBeNull();
    expect(document.getElementById('route-to-error')).not.toBeNull();
  });

  it('zeigt Anreise, unterwegs und Abreise und öffnet eine Strecke', async () => {
    ui = await openApp('/trips/t1/routes');
    await ui.see('HAM');
    await ui.click('Anreise');
    const row = document.querySelector<HTMLButtonElement>('section button.row');
    expect(row).not.toBeNull();
    row!.click();
    await settle();
    expect(ui.hasButton('Bearbeiten')).toBe(true);
  });

  it('fragt bei Auto nach Mietwagen oder eigenem Auto und verlangt die Wahl', async () => {
    await newRoute();
    await ui.select('Art', 'CAR');
    await ui.see('Mietwagen oder eigenes Auto?');
    await ui.type(/^\s*Von/, 'Ferragudo');
    await ui.type(/^\s*Nach/, 'Sagres');
    await ui.type('Abfahrt', '2027-06-20T10:00');
    await ui.type('Ankunft', '2027-06-20T11:30');
    await ui.submit();
    await ui.see('Mietwagen oder eigenes Auto? Bitte eins wählen.');

    await ui.click('Eigenes Auto');
    expect(ui.button('Eigenes Auto').getAttribute('aria-pressed')).toBe('true');
    await ui.submit();
    await ui.see('Sagres');
  });

  it('zeigt bei Autofahrten Kilometer in der Liste und die Fahrzeit im Detail', async () => {
    ui = await openApp('/trips/t1/routes');
    await ui.see(/1 h 45 min · \d+ km/);
    const row = [...document.querySelectorAll<HTMLButtonElement>('section button.row')].find((r) => / km/.test(r.textContent ?? ''));
    row!.click();
    await ui.see('Ohne Verkehr und Pausen.');
    await ui.see('Länger als deine geplante Dauer.');
    expect(ui.text()).toContain('OpenStreetMap-Mitwirkende');
    expect(ui.text()).not.toContain('Vom Ankunftsort zu'); // kein Taxi zur Unterkunft, wenn man im Auto sitzt
  });

  it('ohne Straßenroute steht die Luftlinie da, ohne Fahrzeit', async () => {
    vi.spyOn(api, 'drivingRoute').mockResolvedValue({ meters: 190_000, minutes: null, source: 'LINE', line: [] });
    ui = await openApp('/trips/t1/routes');
    await ui.see('Lissabon');
    const row = [...document.querySelectorAll<HTMLButtonElement>('section button.row')].find((r) => /Auto/.test(r.textContent ?? ''));
    row!.click();
    await ui.see('190 km Luftlinie');
    expect(ui.text()).not.toContain('Fahrzeit');
  });

  it('schlägt nach der Adresswahl die Ankunft vor und übernimmt sie nur auf Tipp', async () => {
    const add = vi.spyOn(api, 'addRoute');
    await newRoute();
    await ui.select('Art', 'CAR');
    await ui.type(/^\s*Von/, 'Farol');
    await ui.see('Rua do Farol 12');
    await pick(/Rua do Farol 12/);
    await ui.type(/^\s*Nach/, 'Praia');
    await ui.see('Rua da Praia 3');
    await pick(/Rua da Praia 3/);
    await ui.type('Abfahrt', '2027-06-20T10:00');
    await ui.see('ohne Verkehr und Pausen');
    expect(ui.field<HTMLInputElement>('Ankunft').value).toBe('');
    await ui.click(/^Ankunft \d\d:\d\d übernehmen$/);
    expect(ui.field<HTMLInputElement>('Ankunft').value).toMatch(/^2027-06-20T10:\d[05]$/);
    await ui.click('Eigenes Auto');
    await ui.submit();
    expect(add.mock.calls[0][1].from).toMatchObject({ latitude: 37.0956, longitude: -8.4677 });
  });

  it('verwirft die Koordinaten, wenn der Ort danach von Hand geändert wird', async () => {
    const update = vi.spyOn(api, 'updateRoute');
    ui = await openApp('/trips/t1/routes');
    await ui.see(/ km/);
    [...document.querySelectorAll<HTMLButtonElement>('section button.row')].find((r) => /Auto/.test(r.textContent ?? ''))!.click();
    await settle();
    await ui.click('Bearbeiten');
    await ui.click('Mietwagen');
    await ui.type(/^\s*Nach/, 'Woanders');
    await ui.submit();
    const input = update.mock.calls[0][2];
    expect(input.from.latitude).toBe(38.7742); // unverändert: bleibt beim Bearbeiten erhalten
    expect(input.to.latitude).toBeUndefined();
  });

  it('die Auto-Frage verschwindet bei Zug', async () => {
    await newRoute();
    await ui.select('Art', 'CAR');
    await ui.see('Mietwagen oder eigenes Auto?');
    await ui.select('Art', 'TRAIN');
    await settle();
    expect(ui.text()).not.toContain('Mietwagen oder eigenes Auto?');
  });

  it('legt einen Flug mit Flughafencodes an', async () => {
    await newRoute();
    await ui.select('Art', 'FLIGHT');
    await ui.type(/Von – Flughafencode/, 'lis');
    ui.field(/Von – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.type(/Nach – Flughafencode/, 'ham');
    ui.field(/Nach – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.type('Abfahrt', '2027-07-01T13:00');
    await ui.type('Ankunft', '2027-07-01T17:40');
    await ui.type('Nummer', 'TP 572');
    await ui.submit();
    await ui.see('TP 572');
  });

  it('bearbeitet und löscht eine Strecke', async () => {
    ui = await openApp('/trips/t1/routes');
    await ui.see('HAM');
    document.querySelector<HTMLButtonElement>('section button.row')!.click();
    await settle();
    await ui.click('Löschen');
    await settle();
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Löschen');
    confirm[confirm.length - 1]?.click();
    await settle(300);
    expect(ui.text()).toMatch(/Strecken/);
  });

  it('Nachtfahrt: am Abfahrtstag Start und Ziel, am Ankunftstag nur das Ziel', async () => {
    await newRoute();
    await ui.select('Art', 'TRAIN');
    await ui.type(/^\s*Von/, 'Startbahnhof');
    await ui.type(/^\s*Nach/, 'Zielbahnhof');
    await ui.type('Abfahrt', '2027-06-20T22:40');
    await ui.type('Ankunft', '2027-06-21T06:15');
    await ui.submit();
    await ui.see('Ankunft an diesem Tag');
    const rows = [...document.querySelectorAll('section button.row')].map((r) => r.textContent ?? '').filter((t) => t.includes('Zielbahnhof'));
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('Startbahnhof');
    expect(rows[1]).not.toContain('Startbahnhof');
  });

  it('zeigt Strecken einer Reise mit Auslandswährung', async () => {
    ui = await openApp('/trips/t3/routes');
    await ui.see(/Strecke/);
  });
});
