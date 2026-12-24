// @vitest-environment happy-dom
// Fristen über alle Reisen und Fristen einer Reise im Zusammenspiel mit den Mock-Daten.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, type DeadlineDto } from '../api/client';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));
const PHONE = { width: 393 };
const WIDE = { width: 1280 };

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); localStorage.clear(); });

const text = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const lines = (within: ParentNode = document) => [...within.querySelectorAll('main li')].map(text);
const activeTab = () => text(document.querySelector('[role="tab"][aria-selected="true"]'));
const tab = async (name: string) => { [...document.querySelectorAll<HTMLElement>('[role="tab"]')].find((t) => text(t).startsWith(name))!.click(); await settle(); };
const day = (days: number) => { const x = new Date(); x.setDate(x.getDate() + days); return x.toLocaleDateString('sv-SE'); };
const deadline = (over: Partial<DeadlineDto>): DeadlineDto => ({
  tripId: 't1', kind: 'BUDGET_PAYMENT', referenceId: 'x1', title: 'Mietwagen', dueOn: day(5), amountInTripCurrency: 96.5,
  status: 'OPEN', doneOn: null, doneBySource: false, ...over,
});
const only = (...deadlines: DeadlineDto[]) => vi.spyOn(api, 'listAllDeadlines')
  .mockResolvedValue({ today: day(0), trips: deadlines.length ? [{ tripId: 't1', editable: true, deadlines }] : [] });
const flown = deadline({ kind: 'ROUTE_BOARDING', referenceId: 'r1', title: 'Flug HAM → LIS', dueOn: day(-3), status: 'MISSED', amountInTripCurrency: null });
const flight = deadline({ kind: 'ROUTE_BOARDING', referenceId: 'r2', title: 'Flug LIS → HAM', dueOn: day(9), amountInTripCurrency: null });

describe('Fristen aller Reisen', () => {
  it('trennt Zahlungen und Termine; der Reiter bleibt nach „Zurück“ stehen', async () => {
    ui = await openApp('/deadlines', PHONE);
    await ui.see('300,00');
    expect(activeTab()).toBe('Zahlungen 3');
    expect(lines()).toHaveLength(3);
    expect(lines()[0]).toMatch(/Veranstalter 300,00 € Portugal 2027, in 20 Tagen/);
    await tab('Termine');
    expect(lines().every((l) => !l.includes('€'))).toBe(true);
    expect(lines().some((l) => /Check-in Fjordhus Bergen Norwegen im Sommer/.test(l))).toBe(true);
    expect(document.getElementById('deadlines-panel')?.getAttribute('aria-labelledby')).toBe('deadlines-tab-termine');
    await ui.link(/Check-in Fjordhus Bergen/);
    expect(ui.router.currentRoute.value.path).toBe('/trips/t3/accommodation');
    ui.router.back();
    await until(() => ui.router.currentRoute.value.path === '/deadlines', 'zurück');
    await until(() => activeTab().startsWith('Termine'), 'Reiter');
  });

  it('trägt „Bezahlt“ bei den Kosten ein; „Rückgängig“ holt die Zahlung zurück', async () => {
    ui = await openApp('/deadlines', PHONE);
    await ui.see('300,00');
    await ui.click(/^Bezahlt: Veranstalter, 300,00/);
    await until(() => activeTab() === 'Zahlungen 2', 'Zahlung weg');
    expect(ui.text()).toContain('Veranstalter, Rate 1 als bezahlt markiert');
    const paid = async () => (await api.getBudget('t1')).items.flatMap((i) => i.payments).find((p) => p.id === 'z1')!.paidOn;
    expect(await paid()).toBe(day(0));
    await ui.click('Rückgängig');
    await until(() => activeTab() === 'Zahlungen 3', 'Zahlung wieder da');
    expect(await paid()).toBeNull();
  });

  it('öffnet ohne offene Zahlung gleich „Termine“, springt nach dem letzten „Bezahlt“ aber nicht um', async () => {
    const list = only(flight, flown);
    ui = await openApp('/deadlines', PHONE);
    await ui.see('Flug LIS → HAM');
    expect(activeTab()).toBe('Termine 1');
    expect(ui.text()).not.toContain('Flug HAM → LIS'); // schon geflogen
    await tab('Zahlungen');
    await ui.see('Zahlungen kommen aus den Kosten deiner Reisen.');
    expect(activeTab()).toBe('Zahlungen');
    ui.close();
    list.mockRestore();
    const later = only(deadline({ referenceId: 'z1', dueOn: day(-4), status: 'MISSED' }), flight);
    ui = await openApp('/deadlines', PHONE);
    await ui.see('Vor 4 Tagen fällig, Portugal 2027');
    later.mockResolvedValue({ today: day(0), trips: [{ tripId: 't1', editable: true, deadlines: [flight] }] });
    await ui.click(/^Bezahlt/);
    await ui.see('Nichts zu bezahlen');
    expect(activeTab()).toBe('Zahlungen');
    await ui.click('Rückgängig');
    await settle();
  });

  it('sagt, woher Fristen kommen, wenn es keine gibt oder alles vorbei ist', async () => {
    only();
    ui = await openApp('/deadlines', PHONE);
    await ui.see('Noch keine Fristen');
    expect(document.querySelector('[role="tablist"]')).toBeNull();
    ui.close();
    only(flown);
    ui = await openApp('/deadlines', PHONE);
    await ui.see('Keine offenen Fristen');
  });

  it('zeigt am Computer beide Listen nebeneinander, ohne Reiter', async () => {
    ui = await openApp('/deadlines', WIDE);
    await ui.see('300,00');
    expect([...document.querySelectorAll('main h2')].map(text)).toEqual(['Zahlungen', 'Termine']);
    expect(document.querySelector('[role="tablist"], [role="tabpanel"]')).toBeNull();
    expect(ui.text()).toContain('Check-in Fjordhus Bergen');
  });
});

describe('Fristen einer Reise', () => {
  it('klappt Erledigtes auf und nennt, wann bezahlt wurde', async () => {
    ui = await openApp('/trips/t1/deadlines', PHONE);
    await ui.see('Zahlung, in 20 Tagen');
    expect(ui.button(/^Erledigt/).getAttribute('aria-expanded')).toBe('false');
    await ui.click(/^Erledigt/);
    expect(lines().some((l) => /Flüge Porto 476,00 € Bezahlt am/.test(l))).toBe(true);
  });

  it('erledigt eine Stornofrist und nimmt es über „Rückgängig“ zurück', async () => {
    ui = await openApp('/trips/t3/deadlines', PHONE);
    await ui.see('Letzter Tag, kostenlos zu stornieren');
    expect(ui.hasButton(/^Erledigt \d/)).toBe(false);
    await ui.click('Erledigt: Fjordhus Bergen');
    await until(() => ui.hasButton(/^Erledigt\s*1$/), 'erledigt');
    await ui.click('Rückgängig');
    await ui.see('Letzter Tag, kostenlos zu stornieren');
  });

  it('nennt am Computer Überfälliges zuerst; ein vergangener Flug ist nicht „verpasst“', async () => {
    const list = vi.spyOn(api, 'listDeadlines').mockResolvedValue({ today: day(0), reminderDays: [7, 2], deadlines: [flown, deadline({ dueOn: day(-4), status: 'MISSED' }), flight] });
    ui = await openApp('/trips/t1/deadlines', WIDE);
    await ui.see('1 Zahlung ist überfällig');
    await ui.see('Mietwagen war vor 4 Tagen fällig.');
    list.mockResolvedValue({ today: day(0), reminderDays: [7, 2], deadlines: [flown] });
    ui.close();
    ui = await openApp('/trips/t1/deadlines', WIDE);
    await ui.see('Alle Termine dieser Reise sind vorbei.');
    expect(ui.text()).not.toMatch(/verpasst/i);
  });
});
