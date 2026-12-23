import { describe, expect, it } from 'vitest';
import { budget, costItem, deadline, stay } from '../test/fixtures';
import { TRIP_GROUPS, TRIP_SECTIONS, sectionStatus, sectionTitle, type TripFacts } from './tripSections';

describe('tripSections', () => {
  it('liefert den Titel einer Unterseite und null für die Übersicht', () => {
    expect(sectionTitle('trip-costs')).toBe('Kosten');
    expect(sectionTitle('trip-people')).toBe('Personen');
    expect(sectionTitle('trip')).toBeNull();
    expect(sectionTitle(undefined)).toBeNull();
  });

  it('führt alle acht Bereiche genau einmal', () => {
    expect(new Set(TRIP_SECTIONS.map((s) => s.name)).size).toBe(8);
    expect(TRIP_GROUPS.flatMap((g) => g.names).sort()).toEqual(TRIP_SECTIONS.map((s) => s.name).sort());
  });

  it('sagt je Bereich, wie es steht, und schweigt, wenn es nichts zu sagen gibt', () => {
    const empty: TripFacts = { today: '2026-12-23', currency: 'EUR', budget: null, stays: [], routes: 0, activities: 0, deadlines: [], packing: [], people: 0 };
    for (const s of TRIP_SECTIONS) expect(sectionStatus(s.name, empty), s.name).toBeNull();
    const text = (name: (typeof TRIP_SECTIONS)[number]['name'], over: Partial<TripFacts>) => sectionStatus(name, { ...empty, ...over })?.text.replace(/\s/g, ' ');
    expect(text('trip-activities', { activities: 4 })).toBe('4 geplant');
    expect(text('trip-routes', { routes: 1 })).toBe('1 Strecke');
    expect(text('trip-routes', { routes: 5 })).toBe('5 Strecken');
    expect(text('trip-accommodation', { stays: [stay(), stay({ id: 's2', status: 'FAVORITE' }), stay({ id: 's3', status: 'REJECTED' })] })).toBe('2 Optionen');
    expect(text('trip-accommodation', { stays: [stay(), stay({ id: 's2', status: 'BOOKED' })] })).toBe('1 gebucht');
    expect(text('trip-costs', { budget: budget(costItem({ actual: 1638.4 })) })).toBe('1.638 € offen');
    expect(text('trip-costs', { budget: budget(costItem({ payments: [{ id: 'p1', date: '2027-01-12', amount: 300, paidOn: '2027-01-02', paidBy: 'u-anna' }] })) })).toBe('bezahlt');
    expect(text('trip-packing', { packing: [{ checked: true }, { checked: false }] as TripFacts['packing'] })).toBe('1 von 2');
    expect(text('trip-people', { people: 3 })).toBe('3');
    expect(text('trip-map', { routes: 5 })).toBeUndefined();
  });

  it('nennt bei Fristen die nächste und warnt nur bei überfälligen Zahlungen', () => {
    const status = (...deadlines: TripFacts['deadlines'][number][]) =>
      sectionStatus('trip-deadlines', { today: '2026-12-23', currency: 'EUR', budget: null, stays: [], routes: 0, activities: 0, deadlines, packing: [], people: 0 });
    expect(status(deadline({ dueOn: '2027-02-11' }), deadline())).toEqual({ text: 'nächste am 12. Jan.' });
    expect(status(deadline({ dueOn: '2026-12-23' }))).toEqual({ text: 'nächste heute' });
    expect(status(deadline({ status: 'MISSED' }), deadline())).toEqual({ text: '1 überfällig', warn: true });
    expect(status(deadline({ status: 'MISSED', kind: 'ROUTE_BOARDING' }))).toBeNull();
  });
});
