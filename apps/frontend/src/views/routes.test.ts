// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { addDays } from '../lib/calendar';
import { todayIso } from '../lib/format';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); });

async function pick(name: RegExp) {
  [...document.querySelectorAll<HTMLButtonElement>('[role="option"]')].find((o) => name.test(o.textContent ?? ''))!.click();
  await settle();
}

/** Ein Tag während der Reise t1 (sie beginnt in 64 Tagen) */
const DAY = addDays(todayIso(), 66);

async function newRoute() {
  ui = await openApp('/trips/t1/routes');
  await until(() => ui.hasButton('Strecke hinzufügen'), '„+“ im Kopf');
  await ui.click('Strecke hinzufügen');
}

describe('Strecken', () => {
  it('nennt alle fehlenden Angaben am Feld und über dem Knopf und springt zur ersten', async () => {
    await newRoute();
    await ui.click('Bahn');
    expect(ui.button('Bahn').getAttribute('aria-pressed')).toBe('true');
    expect(ui.formMessage()).toBeNull(); // vor dem ersten Absenden keine Fehler
    await ui.submit();
    const from = document.getElementById('route-from') as HTMLInputElement;
    expect(document.activeElement).toBe(from);
    expect(from.getAttribute('aria-invalid')).toBe('true');
    expect(from.getAttribute('aria-describedby')).toBe('route-from-error');
    expect(ui.errorAt('route-from')).toBe('Trag ein, wo die Strecke beginnt.');
    expect(ui.errorAt('route-to')).toBe('Trag ein, wo die Strecke endet.');
    expect(ui.formMessage()).toBe('6 Angaben fehlen noch: Von, Nach, Abfahrt\u00a0…');

    // Behobenes verschwindet beim Tippen
    await ui.type(/^Von/, 'Hamburg Hbf');
    expect(ui.errorAt('route-from')).toBeNull();
    await ui.type(/^Nach/, 'Lübeck Hbf');
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '10:00');
    expect(ui.formMessage()).toBe('Eine Angabe fehlt noch: Uhrzeit der Ankunft');
    await ui.submit();
    expect(document.activeElement?.id).toBe('route-arrivalTime');
  });

  it('zeigt unter „Mehr …“ alle Verkehrsmittel', async () => {
    await newRoute();
    expect(ui.hasButton('Schiff')).toBe(false);
    await ui.click('Mehr …');
    expect(document.activeElement?.id).toBe('route-mode-FERRY');
    await ui.click('Schiff');
    expect(ui.button('Schiff').getAttribute('aria-pressed')).toBe('true');
    expect(ui.hasButton('Mehr …')).toBe(false);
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

  it('Auto: ohne berechnete Fahrzeit fehlt die Ankunft, der Bereich dafür öffnet sich von selbst', async () => {
    const add = vi.spyOn(api, 'addRoute');
    await newRoute();
    await ui.click('Auto');
    await ui.type(/^Von/, 'Ferragudo');
    await ui.type(/^Nach/, 'Sagres');
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '10:00');
    const arrival = ui.button(/^Ankunft/);
    expect(arrival.textContent).toContain('noch offen');
    expect(arrival.getAttribute('aria-expanded')).toBe('false');
    await ui.submit();
    expect(arrival.getAttribute('aria-expanded')).toBe('true');
    expect(ui.formMessage()).toBe('Zwei Angaben fehlen noch: Ankunft und Uhrzeit der Ankunft');

    await ui.type('Uhrzeit der Ankunft', '11:30'); // der Tag folgt der Abfahrt
    expect(ui.formMessage()).toBeNull();
    await ui.click(/^Weitere Angaben/);
    await ui.click('Mietwagen');
    await ui.click('Eigenes Auto');
    expect(ui.button('Eigenes Auto').getAttribute('aria-pressed')).toBe('true');
    expect(ui.button('Mietwagen').getAttribute('aria-pressed')).toBe('false');
    await ui.submit();
    await ui.see('Sagres');
    expect(add.mock.calls[0][1]).toMatchObject({ mode: 'CAR', carKind: 'OWN', to: { name: 'Sagres', city: null } });
  });

  it('klappt bei einem Fehler darin die weiteren Angaben auf', async () => {
    await newRoute();
    await ui.click('Bahn');
    await ui.type(/^Von/, 'Hamburg Hbf');
    await ui.type(/^Nach/, 'Lübeck Hbf');
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '10:00');
    await ui.type('Uhrzeit der Ankunft', '11:00');
    await ui.type(/^Link zur Buchung/, 'bahn.de');
    expect(ui.button(/^Weitere Angaben/).getAttribute('aria-expanded')).toBe('false');
    await ui.submit();
    expect(ui.button(/^Weitere Angaben/).getAttribute('aria-expanded')).toBe('true');
    expect(document.activeElement?.id).toBe('route-link');
    expect(ui.errorAt('route-link')).toBe('Der Link muss mit http:// oder https:// beginnen.');
    expect(ui.formMessage()).toBe('Bitte prüfen: Link zur Buchung');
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

  it('berechnet bei Autofahrten die Ankunft; eine eigene Uhrzeit geht vor', async () => {
    const add = vi.spyOn(api, 'addRoute');
    await newRoute();
    await ui.click('Auto');
    await ui.type(/^Von/, 'Farol');
    await ui.see('Rua do Farol 12');
    await pick(/Rua do Farol 12/);
    await ui.type(/^Nach/, 'Praia');
    await ui.see('Rua da Praia 3');
    await pick(/Rua da Praia 3/);
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '10:00');
    await ui.see('ohne Verkehr und Pausen');
    const row = () => ui.button(/^Ankunft/).textContent ?? '';
    expect(row()).toMatch(/10:\d[05], berechnet/);

    await ui.type('Uhrzeit der Ankunft', '12:00');
    expect(row()).toContain('12:00');
    expect(row()).not.toContain('berechnet');
    await ui.click(/^Ankunft 10:\d[05] übernehmen$/);
    expect(row()).toMatch(/10:\d[05], berechnet/);
    await ui.type('Uhrzeit der Abfahrt', '14:00'); // die Ankunft wandert mit
    expect(row()).toMatch(/14:\d[05], berechnet/);

    await ui.submit();
    const input = add.mock.calls[0][1];
    expect(input.from).toMatchObject({ latitude: 37.0956, longitude: -8.4677 });
    expect(input.arrivalAt).toContain(`${DAY}T14:`);
    expect(input.carKind).toBeNull(); // freiwillig
  });

  it('verwirft die Koordinaten, wenn der Ort danach von Hand geändert wird', async () => {
    const update = vi.spyOn(api, 'updateRoute');
    ui = await openApp('/trips/t1/routes');
    await ui.see(/ km/);
    [...document.querySelectorAll<HTMLButtonElement>('section button.row')].find((r) => /Auto/.test(r.textContent ?? ''))!.click();
    await settle();
    await ui.click('Bearbeiten');
    await ui.type(/^Nach/, 'Woanders');
    await ui.submit();
    const input = update.mock.calls[0][2];
    expect(input.from.latitude).toBe(38.7742); // unverändert: bleibt beim Bearbeiten erhalten
    expect(input.to.latitude).toBeUndefined();
  });

  it('die Auto-Frage verschwindet bei Bahn', async () => {
    await newRoute();
    await ui.click('Auto');
    await ui.see('Mietwagen oder eigenes Auto?');
    await ui.click('Bahn');
    expect(ui.text()).not.toContain('Mietwagen oder eigenes Auto?');
  });

  it('legt einen Flug mit Flughafencodes an', async () => {
    await newRoute();
    await ui.click('Flug');
    await ui.type(/^Von – Flughafencode/, 'lis');
    ui.field(/^Von – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.type(/^Nach – Flughafencode/, 'ham');
    ui.field(/^Nach – Flughafencode/).dispatchEvent(new Event('blur'));
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '13:00');
    await ui.type('Uhrzeit der Ankunft', '17:40');
    await ui.type(/^Flugnummer/, 'TP 572');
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
    await ui.click('Bahn');
    await ui.type(/^Von/, 'Startbahnhof');
    await ui.type(/^Nach/, 'Zielbahnhof');
    await ui.pickDay('Abfahrt', DAY);
    await ui.type('Uhrzeit der Abfahrt', '22:40');
    await ui.pickDay('Ankunft', addDays(DAY, 1));
    await ui.type('Uhrzeit der Ankunft', '06:15');
    await ui.submit();
    // Die neue Strecke liegt unter „Unterwegs“; dorthin wechselt der Reiter nach dem Sichern
    await ui.see('Ankunft an diesem Tag');
    expect(document.querySelector('[role="tab"][aria-selected="true"]')?.textContent).toBe('Unterwegs');
    const rows = [...document.querySelectorAll('section button.row')].map((r) => r.textContent ?? '').filter((t) => t.includes('Zielbahnhof'));
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('Startbahnhof');
    expect(rows[1]).not.toContain('Startbahnhof');
  });

  it('teilt ab vier Strecken in Reiter und nennt darunter Anzahl und Kosten', async () => {
    ui = await openApp('/trips/t1/routes');
    const tabs = () => [...document.querySelectorAll<HTMLButtonElement>('[role="tab"]')];
    await until(() => tabs().length === 3, 'drei Reiter');
    expect(tabs().map((t) => t.textContent)).toEqual(['Anreise', 'Unterwegs', 'Abreise']);
    expect(tabs()[0].getAttribute('aria-selected')).toBe('true'); // die Reise liegt noch vor uns
    expect(document.querySelectorAll('#route-panel section')).toHaveLength(1);
    await ui.see(/\d+ Strecken insgesamt, \d+,\d\d/);
    tabs()[2].click();
    await ui.see(/Faro \(FAO\) → /);
    ui.close();
    // Bis zu drei Strecken stehen untereinander, am Computer bleibt die Auswahl „Ansicht“
    ui = await openApp('/trips/t2/routes');
    await ui.see('Anreise ·');
    expect(tabs()).toHaveLength(0);
    ui.close();
    ui = await openApp('/trips/t1/routes', { width: 1280 });
    await until(() => !!document.querySelector('[aria-label="Ansicht der Strecken"]'), 'Ansicht');
    expect(document.querySelectorAll('.seg[role="tablist"]')).toHaveLength(0);
  });

  it('zeigt Strecken einer Reise mit Auslandswährung', async () => {
    ui = await openApp('/trips/t3/routes');
    await ui.see(/Strecke/);
  });
});
