// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import type { DeadlineDto, DeadlineOverviewDto } from '../api/client';
import { budget, costItem, deadline, flight, trip } from '../test/fixtures';
import { agenda, belongs } from './agenda';

const today = '2026-12-23';
const overview = (deadlines: DeadlineDto[], over: Partial<DeadlineOverviewDto['trips'][number]> = {}): DeadlineOverviewDto => ({
  today, trips: [{ tripId: 't1', editable: true, deadlines, ...over } as DeadlineOverviewDto['trips'][number]],
});
const rates = budget(costItem({ payments: [
  { id: 'p0', date: '2026-12-01', amount: 100, paidOn: '2026-12-01', paidBy: 'u-anna' },
  { id: 'p1', date: '2027-01-12', amount: 200, paidOn: null, paidBy: null },
] }));
const plain = (s: string) => s.replace(/\s/g, ' ');

describe('Jetzt: was ansteht, nach Monat', () => {
  it('gruppiert nach Monat, Überfälliges zuerst, und nennt das Jahr erst nach einem Jahr', () => {
    const groups = agenda(overview([
      deadline({ referenceId: 'c', dueOn: '2027-12-02' }), deadline({ referenceId: 'b', dueOn: '2027-02-11' }),
      deadline({ referenceId: 'a', dueOn: '2027-01-12' }), deadline({ referenceId: 'x', dueOn: '2026-12-20', status: 'MISSED' }),
    ]), [trip()]);
    expect(groups.map((g) => g.label)).toEqual(['Überfällig', 'Januar', 'Februar', 'Dezember 2027']);
    expect(groups[0].items[0]).toMatchObject({ late: true, section: 'trip-costs' });
  });

  it('sagt, was zu tun ist: Zahlung mit Rate, Flug mit Abflug, Check-in und Stornofrist', () => {
    const items = agenda(overview([
      deadline(),
      deadline({ kind: 'ACCOMMODATION_CANCELLATION', referenceId: 's1', title: 'Casa da Praia', dueOn: '2027-01-20', amountInTripCurrency: null }),
      deadline({ kind: 'ROUTE_BOARDING', referenceId: 'r1', title: 'Flug HAM → LIS (TP 573)', dueOn: '2027-01-25', amountInTripCurrency: null }),
      deadline({ kind: 'ACCOMMODATION_CHECKIN', referenceId: 's1', title: 'Casa da Praia', dueOn: '2027-01-26', amountInTripCurrency: null }),
    ]), [trip()], new Map([['t1', rates]]), new Map([['t1', [flight()]]])).flatMap((g) => g.items);
    expect(items.map((i) => [plain(i.title), plain(i.sub)])).toEqual([
      ['300,00 € für Surfkurs', 'Portugal 2027 · Rate 2 von 2'],
      ['Stornofrist: Casa da Praia', 'Portugal 2027 · letzter Tag ohne Kosten'],
      ['Flug Hamburg → Lissabon', 'Portugal 2027 · TP 573, Abflug 09:30'],
      ['Check-in: Casa da Praia', 'Portugal 2027'],
    ]);
    expect(items.map((i) => i.paymentId)).toEqual(['p1', null, null, null]);
    expect(items.map((i) => i.section)).toEqual(['trip-costs', 'trip-accommodation', 'trip-routes', 'trip-accommodation']);
  });

  it('bietet „Bezahlt“ nur, wer ändern darf und wenn die Kosten geladen sind; ohne Strecken bleibt der Titel vom Server', () => {
    const list = [deadline(), deadline({ kind: 'ROUTE_BOARDING', referenceId: 'r1', title: 'Flug HAM → LIS (TP 573)', dueOn: '2027-01-25' })];
    const viewer = agenda(overview(list, { editable: false }), [trip()], new Map([['t1', rates]])).flatMap((g) => g.items);
    expect(viewer[0].paymentId).toBeNull();
    expect(viewer[1]).toMatchObject({ title: 'Flug HAM → LIS (TP 573)', sub: 'Portugal 2027' });
    expect(agenda(overview(list), [trip()])[0].items[0].paymentId).toBeNull();
  });

  it('lässt Erledigtes, vergangene Termine, Archiviertes und Reisetage von Ideen weg', () => {
    const boarding = deadline({ kind: 'ROUTE_BOARDING' });
    expect(belongs(deadline({ status: 'DONE' }), trip())).toBe(false);
    expect(belongs(deadline({ status: 'MISSED' }), trip())).toBe(true);
    expect(belongs({ ...boarding, status: 'MISSED' }, trip())).toBe(false);
    expect(belongs(deadline(), trip({ status: 'ARCHIVED' }))).toBe(false);
    expect(belongs(deadline(), undefined)).toBe(false);
    expect(belongs(boarding, trip({ status: 'IDEA' }))).toBe(false);
    expect(belongs(deadline(), trip({ status: 'IDEA' }))).toBe(true);
    expect(belongs(deadline({ kind: 'ACCOMMODATION_CANCELLATION' }), trip({ status: 'IDEA' }))).toBe(true);
  });
});
