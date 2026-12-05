import { describe, expect, it } from 'vitest';
import { climateText, openSuggestions, packingRequest } from './packingSuggestions';

describe('Packvorschläge (#115)', () => {
  const climate = { latitude: 0, longitude: 0, start: '', end: '', years: 10, totalDays: 7, avgMaxC: 17.6, avgMinC: 9.2, rainyDays: 3, fetchedAt: '' };

  it('beschreibt das Klima in einem Satz', () => {
    expect(climateText(climate)).toBe('tagsüber 18 °C, nachts 9 °C, Regen an 3 von 7 Tagen');
    expect(climateText(null)).toBe('');
  });

  it('braucht Ziel und Zeitraum', () => {
    expect(packingRequest({ destination: 'Lissabon' }, null, [], [])).toBeNull();
    const r = packingRequest({ destination: 'Lissabon', startDate: '2026-12-20', endDate: '2026-12-27' }, climate, ['Wandern', 'Wandern', ' '], ['Pass']);
    expect(r).toMatchObject({ month: 'Dezember', nights: 7, activities: ['Wandern'], existing: ['Pass'] });
  });

  it('blendet aus, was schon auf der Liste steht', () => {
    const s = [{ item: 'Regenjacke', reason: '' }, { item: 'Adapter', reason: '' }];
    expect(openSuggestions(s, ['Reise-Adapter Typ G'])).toEqual([{ item: 'Regenjacke', reason: '' }]);
  });
});
