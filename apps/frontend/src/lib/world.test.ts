import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto, RouteDto, TripDto } from '../api/client';
import { countryAt, countryTrips, portStops, regionTrips, routeStops, splitRegions, unwrapRing, suggest, visitedCountries, type Country } from './world';

const square = (lon: number, lat: number, s = 10): number[][] => [[lon, lat], [lon + s, lat], [lon + s, lat + s], [lon, lat + s], [lon, lat]];
const countries: Country[] = [
  { name: 'Portugal', polygons: [[square(-17, 32, 5)]] },
  { name: 'Spain', polygons: [[square(-10, 36, 8)]] },
];
const trip = (over: Partial<TripDto>): TripDto =>
  ({ id: 'x', title: 'x', status: 'BOOKED', startDate: '2026-01-01', latitude: 32.7, longitude: -16.9, currency: 'EUR', organizerId: 'u', ...over }) as TripDto;

describe('Welt-Tab', () => {
  it('findet das Land zu einem Punkt', () => {
    expect(countryAt(countries, 33, -15)).toBe('Portugal');
    expect(countryAt(countries, 0, 0)).toBeNull();
  });

  it('zählt nur begonnene Reisen mit Koordinaten', () => {
    const trips = [
      trip({ id: 'madeira' }),
      trip({ id: 'idee', status: 'IDEA' }),
      trip({ id: 'zukunft', startDate: '2027-02-01', latitude: 37, longitude: -5 }),
      trip({ id: 'ohne', latitude: null, longitude: null }),
    ];
    expect([...visitedCountries(trips, '2026-12-18', countries)]).toEqual(['Portugal']);
  });

  it('zählt eine laufende Reise als bereist, auch wenn sie noch nicht gebucht ist', () => {
    const trips = [
      trip({ id: 'unterwegs', status: 'RESERVED', startDate: '2026-12-15', endDate: '2026-12-22' }),
      trip({ id: 'laeuft-bald', status: 'PLANNED', startDate: '2026-12-20', endDate: '2026-12-25', latitude: 37, longitude: -5 }),
    ];
    expect([...visitedCountries(trips, '2026-12-18', countries)]).toEqual(['Portugal']);
    expect(countryTrips(trips, '2026-12-18', countries).get('Portugal')?.state).toBe('been');
  });

  it('trennt bereist und geplant je Land, bereist hat Vorrang', () => {
    const trips = [
      trip({ id: 'madeira' }),
      trip({ id: 'sevilla', startDate: '2027-02-01', latitude: 37, longitude: -5 }),
      trip({ id: 'lissabon', startDate: '2027-05-01', status: 'RESERVED', latitude: 33, longitude: -15 }),
      trip({ id: 'idee', startDate: '2027-03-01', status: 'IDEA', latitude: 37, longitude: -5 }),
    ];
    const map = countryTrips(trips, '2026-12-18', countries);
    expect(map.get('Portugal')?.state).toBe('been');
    expect(map.get('Portugal')?.planned.map((t) => t.id)).toEqual(['lissabon']);
    expect(map.get('Spain')?.state).toBe('planned');
    expect(map.get('Spain')?.planned.map((t) => t.id)).toEqual(['sevilla']);
  });

  it('schlägt nur Länder vor, die noch nicht besucht sind, mit Grund', () => {
    const s = suggest(new Set(['Portugal']));
    expect(s.find((x) => x.country === 'Portugal')).toBeUndefined();
    const teneriffa = s.find((x) => x.name === 'Teneriffa, Teide');
    expect(teneriffa?.because).toEqual(['Portugal']);
  });
});

describe('unwrapRing', () => {
  it('führt Längen über die Datumsgrenze stetig weiter', () => {
    expect(unwrapRing([[179, 60], [-179, 61], [-178, 62], [179, 60]])).toEqual([[179, 60], [181, 61], [182, 62], [179, 60]]);
  });
  it('lässt Ringe ohne Sprung unverändert', () => {
    const ring = [[10, 50], [12, 51], [11, 52], [10, 50]];
    expect(unwrapRing(ring)).toEqual(ring);
  });
});

describe('Punktsuche an der Küste', () => {
  it('ordnet einen Punkt knapp vor der Küste dem nächsten Land zu', () => {
    // Liegt 0,1 Grad östlich von Portugal, also außerhalb des Rings
    expect(countryAt(countries, 33, -11.9)).toBe('Portugal');
  });
  it('lässt Punkte weit auf dem Meer ohne Land', () => {
    expect(countryAt(countries, 0, 0)).toBeNull();
  });
});

describe('Inseln als eigene Regionen', () => {
  // Spanien: Festland, Lanzarote und Mallorca; Portugal: Festland und Madeira (je kleine Quadrate um die Mitte)
  const box = (lon: number, lat: number, h = 0.2): number[][] => square(lon - h, lat - h, 2 * h);
  const world: Country[] = [
    { name: 'Spain', polygons: [[square(-9, 36, 7)], [box(-13.64, 29.05)], [box(2.92, 39.63)]] },
    { name: 'Portugal', polygons: [[square(-9.5, 37, 3)], [box(-16.96, 32.76)]] },
  ];
  const regions = splitRegions(world);
  const route = (lat: number, lon: number, day: string): RouteDto =>
    ({ from: { latitude: null, longitude: null }, to: { latitude: lat, longitude: lon }, departureDay: day, arrivalDay: day }) as unknown as RouteDto;

  it('trennt bekannte Inseln vom Festland', () => {
    expect(regions.map((r) => r.key).sort()).toEqual(['Portugal', 'Portugal|Madeira', 'Spain', 'Spain|Lanzarote', 'Spain|Mallorca']);
  });

  it('färbt nur die besuchte Insel, nicht Festland oder andere Inseln', () => {
    const by = regionTrips([trip({ id: 'lz', latitude: 29.05, longitude: -13.64 })], '2026-12-20', regions);
    expect([...by.keys()]).toEqual(['Spain|Lanzarote']);
    expect(countryTrips([trip({ id: 'lz', latitude: 29.05, longitude: -13.64 })], '2026-12-20', world).get('Spain')?.state).toBe('been');
  });

  it('zählt Zwischenstopps aus Strecken als besuchte Orte', () => {
    const t = trip({ id: 'kreuzfahrt', latitude: 29.05, longitude: -13.64 });
    const routes = new Map([['kreuzfahrt', routeStops([route(32.65, -16.91, '2026-01-03')])]]);
    expect(regionTrips([t], '2026-12-20', regions, routes).get('Portugal|Madeira')?.state).toBe('been');
    expect(regionTrips([t], '2025-12-20', regions, routes).get('Portugal|Madeira')?.state).toBe('planned');
  });

  it('gibt einem Hafen ohne Koordinaten die Mitte seiner Insel', () => {
    const stay = { status: 'BOOKED', stay: { portCalls: [{ date: '2026-12-13', placeName: 'Santa Cruz de La Palma', latitude: null, longitude: null }] } } as unknown as AccommodationOptionDto;
    expect(portStops([stay])[0]).toMatchObject({ latitude: 28.67, longitude: -17.86, day: '2026-12-13' });
  });

  it('zählt Häfen aus dem Hafenplan als besuchte Orte, verworfene nicht', () => {
    const t = trip({ id: 'kreuzfahrt', latitude: 29.05, longitude: -13.64 });
    const port = (date: string, latitude: number, longitude: number) => ({ date, latitude, longitude, placeName: 'Hafen' });
    const stay = (status: string, portCalls: unknown[]) =>
      ({ status, stay: { portCalls } }) as unknown as AccommodationOptionDto;
    const ok = new Map([['kreuzfahrt', portStops([stay('BOOKED', [port('2026-01-03', 32.65, -16.91)])])]]);
    expect(regionTrips([t], '2026-12-20', regions, ok).get('Portugal|Madeira')?.state).toBe('been');
    const dropped = new Map([['kreuzfahrt', portStops([stay('DISCARDED', [port('2026-01-03', 32.65, -16.91)])])]]);
    expect(regionTrips([t], '2026-12-20', regions, dropped).get('Portugal|Madeira')).toBeUndefined();
  });
});

