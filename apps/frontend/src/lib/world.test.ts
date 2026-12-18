import { describe, expect, it } from 'vitest';
import type { TripDto } from '../api/client';
import { countryAt, suggest, visitedCountries, type Country } from './world';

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

  it('schlägt nur Länder vor, die noch nicht besucht sind, mit Grund', () => {
    const s = suggest(new Set(['Portugal']));
    expect(s.find((x) => x.country === 'Portugal')).toBeUndefined();
    const teneriffa = s.find((x) => x.name === 'Teneriffa, Teide');
    expect(teneriffa?.because).toEqual(['Portugal']);
  });
});
