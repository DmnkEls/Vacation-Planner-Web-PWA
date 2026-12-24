import { describe, expect, it } from 'vitest';
import type { ActivityDto, RouteDto } from '../api/client';
import { budget, costItem, deadline, flight, stay } from '../test/fixtures';
import { TRIP_SECTIONS, savingsStatus, sectionStatus, sectionTitle, type TripFacts } from './tripSections';

describe('tripSections', () => {
  it('liefert den Titel einer Unterseite und null für die Übersicht', () => {
    expect(sectionTitle('trip-costs')).toBe('Kosten');
    expect(sectionTitle('trip-people')).toBe('Personen');
    expect(sectionTitle('trip')).toBeNull();
    expect(sectionTitle(undefined)).toBeNull();
  });

  it('führt alle acht Bereiche genau einmal', () => {
    expect(new Set(TRIP_SECTIONS.map((s) => s.name)).size).toBe(8);
  });

  it('sagt je Bereich, wie es steht, auch wenn noch nichts da ist', () => {
    const empty: TripFacts = { today: '2026-12-23', currency: 'EUR', budget: null, stays: [], routes: [], activities: [], deadlines: [], packing: [], people: 1 };
    const text = (name: (typeof TRIP_SECTIONS)[number]['name'], over: Partial<TripFacts>) => sectionStatus(name, { ...empty, ...over }).text.replace(/\s/g, ' ');
    expect(TRIP_SECTIONS.map((s) => text(s.name, {}))).toEqual(TRIP_SECTIONS.map((s) => ({ 'trip-deadlines': 'nichts offen', 'trip-people': 'nur du' } as Record<string, string>)[s.name] ?? 'noch nichts'));
    const place = { latitude: 37.1, longitude: -8.5 };
    expect(text('trip-activities', { activities: [place, place] as ActivityDto[] })).toBe('2 geplant');
    const bus = { mode: 'BUS' } as RouteDto;
    expect(text('trip-routes', { routes: [bus] })).toBe('1 Strecke');
    expect(text('trip-routes', { routes: [bus, bus] })).toBe('2 Strecken');
    expect(text('trip-accommodation', { stays: [stay(), stay({ id: 's2', status: 'FAVORITE' }), stay({ id: 's3', status: 'REJECTED' })] })).toBe('2 Optionen');
    expect(text('trip-accommodation', { stays: [stay(), stay({ id: 's2', status: 'BOOKED' })] })).toBe('1 gebucht');
    expect(text('trip-costs', { budget: budget(costItem({ actual: 1638.4 })) })).toBe('1.638 € offen');
    expect(text('trip-costs', { budget: budget(costItem({ payments: [{ id: 'p1', date: '2027-01-12', amount: 300, paidOn: '2027-01-02', paidBy: 'u-anna' }] })) })).toBe('bezahlt');
    expect(text('trip-packing', { packing: [{ checked: true }, { checked: false }] as TripFacts['packing'] })).toBe('1 von 2');
    expect(text('trip-people', { people: 3 })).toBe('3 dabei');
    expect(text('trip-map', { activities: [place, { latitude: null }] as ActivityDto[] })).toBe('1 Ort');
    expect(text('trip-map', { activities: [place] as ActivityDto[], stays: [stay(place), stay({ ...place, status: 'DISCARDED' })] })).toBe('2 Orte');
  });

  it('nennt bei Strecken den nächsten Flug, danach nur noch die Anzahl', () => {
    const [out, stop, back] = [
      flight({ departureDay: '2027-02-26', departureAt: '2027-02-26T09:30:00+01:00' }),
      flight({ departureDay: '2027-03-02', departureAt: '2027-03-02T07:05:00Z' }),
      flight({ departureDay: '2027-03-12', departureAt: '2027-03-12T18:20:00Z' }),
    ];
    const status = (today: string, ...routes: RouteDto[]) =>
      sectionStatus('trip-routes', { today, currency: 'EUR', budget: null, stays: [], routes, activities: [], deadlines: [], packing: [], people: 1 }).text;
    expect(status('2026-12-23', back, out, stop)).toBe('Hinflug 26. Feb.');
    expect(status('2027-02-27', back, out, stop)).toBe('Flug 2. März');
    expect(status('2027-03-03', back, out, stop)).toBe('Rückflug 12. März');
    expect(status('2027-03-12', back, out, stop)).toBe('Flug heute 18:20');
    expect(status('2027-03-13', back, out, stop)).toBe('3 Strecken');
  });

  it('nennt beim Sparplan die Währung nur einmal, damit es neben das Symbol passt', () => {
    expect(savingsStatus({ savedAmount: 600.4, targetAmount: 1500 }, 'EUR').replace(/\s/g, ' ')).toBe('600 von 1.500 €');
  });

  it('nennt bei Fristen die nächste und warnt nur bei überfälligen Zahlungen', () => {
    const status = (...deadlines: TripFacts['deadlines'][number][]) =>
      sectionStatus('trip-deadlines', { today: '2026-12-23', currency: 'EUR', budget: null, stays: [], routes: [], activities: [], deadlines, packing: [], people: 1 });
    expect(status(deadline({ dueOn: '2027-02-11' }), deadline())).toEqual({ text: 'nächste 12. Jan.' });
    expect(status(deadline({ dueOn: '2026-12-23' }))).toEqual({ text: 'nächste heute' });
    expect(status(deadline({ status: 'MISSED' }), deadline())).toEqual({ text: '1 überfällig', warn: true });
    expect(status(deadline({ status: 'MISSED', kind: 'ROUTE_BOARDING' }))).toEqual({ text: 'nichts offen' });
  });
});
