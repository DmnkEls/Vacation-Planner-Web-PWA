// @vitest-environment happy-dom
// Jede Ansicht startet mit Beispieldaten und zeigt ihren Kerninhalt – fängt Abstürze beim Laden ab.
import { afterEach, describe, it, vi } from 'vitest';
import { openApp, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp | null = null;
afterEach(() => { ui?.close(); ui = null; localStorage.clear(); });

const screens: [string, string, string | RegExp][] = [
  ['Reiseliste', '/', 'Portugal 2027'],
  ['Kalender', '/calendar', /Kalender/],
  ['Mehr', '/more', /Urlaubstage/],
  ['Fristen aller Reisen', '/deadlines', /Fristen/],
  ['Urlaubstage', '/leave', /Urlaubstage/],
  ['Packlisten-Vorlagen', '/packing-templates', /Vorlagen/],
  ['Buchung importieren', '/import', /Buchung/],
  ['Buchung prüfen', '/import/imp-3', /Flug 1 von 2/],
  ['Reise-Übersicht', '/trips/t1', 'Portugal 2027'],
  ['Idee mit Zeiträumen', '/trips/t3', 'Zeitraum reservieren'],
  ['Kosten', '/trips/t1/costs', 'Reise insgesamt'],
  ['Unterkünfte', '/trips/t1/accommodation', 'Casa da Praia'],
  ['Strecken', '/trips/t1/routes', /Anreise/],
  ['Fristen der Reise', '/trips/t1/deadlines', /Erinnerung/],
  ['Packliste', '/trips/t1/packing', /Packliste/],
  ['Personen', '/trips/t1/people', /Einladungslink/],
  ['Karte', '/trips/t1/map', /Alle Tage/],
  ['Aktivitäten', '/trips/t1/activities', /Aktivität/],
  ['Heute', '/trips/t1/heute', /Heute|heute/],
  ['Betrachter', '/trips/t2', 'Wochenende in Wien'],
];

describe('Ansichten mit Beispieldaten', () => {
  it.each(screens)('%s (%s)', async (_name, path, expected) => {
    ui = await openApp(path);
    await ui.see(expected, 3000);
  });
});
