import { describe, expect, it } from 'vitest';
import type { TripDto } from '../api/client';
import {
  addDays, busyDayCount, freeWorkdayBlocks, initialMonth, isBusy, monthGrid, monthLabel, monthRange, nameSpots, spansOf,
  spansOnDay, spansInRange, toIso, yearMonths, type Span,
} from './calendar';

function trip(over: Partial<TripDto>): TripDto {
  return {
    id: 't1', title: 'Portugal', destination: 'Lissabon', latitude: null, longitude: null, startDate: undefined, endDate: undefined,
    status: 'IDEA', currency: 'EUR', organizerId: 'u1', periods: [], ...over,
  };
}

describe('monthGrid', () => {
  it('beginnt montags und füllt die Wochen mit Nachbarmonaten auf', () => {
    const grid = monthGrid(2027, 4); // Mai 2027: 1.5. ist Samstag
    expect(grid[0].map((d) => d.date)).toEqual(['2027-04-26', '2027-04-27', '2027-04-28', '2027-04-29', '2027-04-30', '2027-05-01', '2027-05-02']);
    expect(grid[0].slice(0, 5).every((d) => d.outside)).toBe(true);
    expect(grid[0].slice(5).every((d) => d.outside)).toBe(false);
    expect(grid.at(-1)!.at(-1)!.date).toBe('2027-06-06');
    const dates = grid.flat().filter((d) => !d.outside).map((d) => d.day);
    expect(dates).toEqual(Array.from({ length: 31 }, (_, i) => i + 1));
  });

  it('zeigt den Februar 2027 in genau vier Wochen', () => {
    const grid = monthGrid(2027, 1); // 1.2.2027 ist Montag, 28 Tage
    expect(grid).toHaveLength(4);
    expect(grid.flat().every((d) => !d.outside)).toBe(true);
  });

  it('benennt den Monat', () => {
    expect(monthLabel(2027, 4)).toBe('Mai 2027');
    expect(monthRange(2027, 1)).toEqual({ from: '2027-02-01', to: '2027-02-28' });
  });

  it('rechnet über Monats- und Jahresgrenzen', () => {
    expect(addDays('2027-02-28', 1)).toBe('2027-03-01');
    expect(addDays('2027-12-31', 1)).toBe('2028-01-01');
    expect(toIso(new Date(2027, 0, 5))).toBe('2027-01-05');
  });
});

describe('spansOf', () => {
  const today = '2027-01-01';
  const periods = [
    { id: 'a', startDate: '2027-05-20', endDate: '2027-05-28', preferred: false },
    { id: 'b', startDate: '2027-06-10', endDate: '2027-06-18', preferred: true },
  ];

  it('zeigt bei einer Idee jede Möglichkeit und hebt den bevorzugten hervor', () => {
    const spans = spansOf(trip({ periods, startDate: '2027-06-10', endDate: '2027-06-18' }), today);
    expect(spans.map((s) => [s.start, s.end, s.kind])).toEqual([
      ['2027-05-20', '2027-05-28', 'idea'],
      ['2027-06-10', '2027-06-18', 'idea-preferred'],
    ]);
  });

  it('zählt den Zeitraum einer Idee ohne passende Möglichkeit als bevorzugt (vor #17 angelegt)', () => {
    const spans = spansOf(trip({ startDate: '2027-07-01', endDate: '2027-07-05' }), today);
    expect(spans).toEqual([{ tripId: 't1', title: 'Portugal', status: 'IDEA', start: '2027-07-01', end: '2027-07-05', kind: 'idea-preferred' }]);
  });

  it('zeigt bei reservierten Reisen den reservierten Zeitraum hell und die Alternativen gestrichelt', () => {
    const spans = spansOf(trip({ status: 'RESERVED', periods, startDate: '2027-06-10', endDate: '2027-06-18' }), today);
    expect(spans.map((s) => s.kind)).toEqual(['reserved', 'idea']);
    expect(spans[0].start).toBe('2027-06-10');
  });

  it('zeigt festgelegte und gebuchte Reisen voll, ohne Alternativen', () => {
    for (const status of ['PLANNED', 'BOOKED'] as const) {
      const spans = spansOf(trip({ status, periods: [{ ...periods[0], preferred: true }], startDate: '2027-06-10', endDate: '2027-06-18' }), today);
      expect(spans.map((s) => s.kind)).toEqual([status === 'BOOKED' ? 'booked' : 'fixed', 'idea']);
    }
  });

  it('blendet archivierte und vergangene Zeiträume aus', () => {
    expect(spansOf(trip({ status: 'ARCHIVED', startDate: '2027-03-01', endDate: '2027-03-05' }), today)).toEqual([]);
    expect(spansOf(trip({ startDate: '2026-12-28', endDate: today }), today)).toHaveLength(1);
    expect(spansOf(trip({ startDate: '2026-12-20', endDate: '2026-12-31' }), today)).toEqual([]);
  });

  it('liefert die Zeiträume eines Tages mit festen Zeiträumen zuerst', () => {
    const spans = [
      ...spansOf(trip({ id: 'a', periods: [{ id: 'x', startDate: '2027-06-12', endDate: '2027-06-13', preferred: true }] }), today),
      ...spansOf(trip({ id: 'b', status: 'PLANNED', startDate: '2027-06-12', endDate: '2027-06-20' }), today),
    ];
    expect(spansOnDay(spans, '2027-06-12').map((s) => s.tripId)).toEqual(['b', 'a']);
    expect(spansOnDay(spans, '2027-06-13').map((s) => s.tripId)).toEqual(['b', 'a']);
    expect(spansOnDay(spans, '2027-06-14').map((s) => s.tripId)).toEqual(['b']);
    expect(spansOnDay(spans, '2027-06-21')).toEqual([]);
    expect(spansInRange(spans, '2027-06-01', '2027-06-30').map((s) => s.tripId)).toEqual(['a', 'b']);
    expect(spansInRange(spans, '2027-06-01', '2027-06-12').map((s) => s.tripId)).toEqual(['a', 'b']);
    expect(spansInRange(spans, '2027-07-01', '2027-07-31')).toEqual([]);
  });
});

describe('freeWorkdayBlocks', () => {
  // Mai 2027: 1.5. Sa (Tag der Arbeit), 6.5. Do (Christi Himmelfahrt), 17.5. Pfingstmontag
  const holidays = new Set(['2027-05-01', '2027-05-06', '2027-05-17']);
  const spans = spansOf(
    trip({ status: 'PLANNED', startDate: '2027-05-11', endDate: '2027-05-14' }),
    '2027-05-01',
  );

  it('findet zusammenhängende freie Zeit – Wochenenden und Feiertage dazwischen zählen mit, Reisen nicht', () => {
    const blocks = freeWorkdayBlocks('2027-05-01', '2027-05-31', spans, holidays);
    expect(blocks).toEqual([
      { start: '2027-05-15', end: '2027-05-31', days: 17, workdays: 10 },
      { start: '2027-05-01', end: '2027-05-10', days: 10, workdays: 5 },
    ]);
  });

  it('lässt Blöcke ohne Werktag weg (nur Wochenende)', () => {
    expect(freeWorkdayBlocks('2027-05-08', '2027-05-09', [], holidays)).toEqual([]);
    expect(freeWorkdayBlocks('2027-05-01', '2027-05-02', [], holidays)).toEqual([]);
  });

  it('zählt Möglichkeiten einer Idee nicht als belegt', () => {
    const idea = spansOf(trip({ startDate: '2027-05-20', endDate: '2027-05-21' }), '2027-05-01');
    expect(idea.some((s) => isBusy(s.kind))).toBe(false);
    expect(freeWorkdayBlocks('2027-05-18', '2027-05-31', idea, holidays)).toEqual([{ start: '2027-05-18', end: '2027-05-31', days: 14, workdays: 10 }]);
    expect(busyDayCount('2027-05-01', '2027-05-31', idea)).toBe(0);
  });

  it('trennt freie Zeit an belegten Tagen', () => {
    // gleiche Zahl an Werktagen → der längere Zeitraum zuerst
    expect(freeWorkdayBlocks('2027-05-10', '2027-05-18', spans, holidays)).toEqual([
      { start: '2027-05-15', end: '2027-05-18', days: 4, workdays: 1 },
      { start: '2027-05-10', end: '2027-05-10', days: 1, workdays: 1 },
    ]);
  });

  it('zählt belegte Tage nur innerhalb des Zeitraums', () => {
    expect(busyDayCount('2027-05-01', '2027-05-31', spans)).toBe(4);
    expect(busyDayCount('2027-05-13', '2027-05-31', spans)).toBe(2);
  });

  it('öffnet den Kalender im Monat des nächsten Zeitraums', () => {
    expect(initialMonth(spans, '2027-01-01', new Date(2026, 10, 1))).toEqual({ year: 2027, month: 4 });
    expect(initialMonth([], '2026-11-01', new Date(2026, 10, 1))).toEqual({ year: 2026, month: 10 });
    // laufende Reise: aktueller Monat
    expect(initialMonth(spans, '2027-05-12', new Date(2027, 0, 1))).toEqual({ year: 2027, month: 4 });
  });
});

describe('yearMonths', () => {
  const span = (title: string, start: string, end: string, kind: Span['kind'] = 'fixed'): Span => ({ tripId: title, title, status: 'PLANNED', start, end, kind });

  it('teilt eine Reise über den Monatswechsel und gibt den Namen dem längeren Teil', () => {
    const months = yearMonths(2027, [span('Portugal', '2027-02-26', '2027-03-12')]);
    expect(months).toHaveLength(12);
    expect(months.map((m) => m.days.length)).toEqual([31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]);
    expect(months[1].segments).toMatchObject([{ from: 26, to: 28, named: false }]);
    expect(months[2].segments).toMatchObject([{ from: 1, to: 12, named: true }]);
    expect(months.filter((m) => m.segments.length)).toHaveLength(2);
  });

  it('schneidet eine Reise über Silvester am Jahr ab und benennt sie in beiden Jahren', () => {
    const trip = [span('Silvester', '2026-12-28', '2027-01-03')];
    expect(yearMonths(2026, trip)[11].segments).toMatchObject([{ from: 28, to: 31, named: true }]);
    expect(yearMonths(2027, trip)[0].segments).toMatchObject([{ from: 1, to: 3, named: true }]);
  });

  it('legt Überschneidungen untereinander, feste Reisen zuerst', () => {
    const [jan] = yearMonths(2027, [
      span('Idee', '2027-01-02', '2027-01-08', 'idea'), span('Fest', '2027-01-05', '2027-01-10'), span('Später', '2027-01-12', '2027-01-14', 'idea'),
    ]);
    expect(jan.lanes).toBe(2);
    expect(jan.segments.map((s) => [s.span.title, s.lane])).toEqual([['Fest', 0], ['Idee', 1], ['Später', 0]]);
  });

  it('setzt den Namen in den Balken, daneben oder gekürzt an die breiteste Stelle', () => {
    const place = (from: string, to: string, days: number, rest: Span[] = []) => {
      const [jan] = yearMonths(2027, [span('Wien', from, to), ...rest]);
      return nameSpots(jan, (title) => (title === 'Wien' ? days : 1)).get(jan.segments.find((s) => s.span.title === 'Wien')!);
    };
    const rom = span('Rom', '2027-01-20', '2027-01-24');
    expect(place('2027-01-05', '2027-01-14', 8)).toEqual({ at: 'in', from: 5, to: 14 });
    expect(place('2027-01-05', '2027-01-07', 8)).toEqual({ at: 'after', from: 8, to: 15 });
    expect(place('2027-01-26', '2027-01-28', 8)).toEqual({ at: 'before', from: 18, to: 25 });
    expect(place('2027-01-15', '2027-01-17', 8, [rom])).toEqual({ at: 'before', from: 7, to: 14 }); // rechts beginnt bald Rom
    expect(place('2027-01-02', '2027-01-04', 20, [rom])).toEqual({ at: 'after', from: 5, to: 19 }); // gekürzt
  });

  it('legt zwei Namen nie in dieselbe Lücke', () => {
    // Fall aus der Ansicht: „Norwegen“ rechts vom ersten Balken, „Island“ links vom zweiten
    const may = yearMonths(2027, [span('Island', '2027-05-23', '2027-05-31'), span('Norwegen', '2027-05-01', '2027-05-06', 'idea')])[4];
    const spots = [...nameSpots(may, (title) => (title === 'Island' ? 10 : 14)).values()].sort((a, b) => a.from - b.from);
    expect(spots).toHaveLength(2);
    expect(spots[0].to).toBeLessThan(spots[1].from);
  });
});
