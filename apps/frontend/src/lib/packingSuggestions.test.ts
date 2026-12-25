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

  it('schickt ein doppelt gespeichertes Ziel nur einmal', () => {
    const r = packingRequest({ destination: 'Island, Island', startDate: '2027-03-01', endDate: '2027-03-08' }, null, [], []);
    expect(r?.destination).toBe('Island');
  });

  it('blendet aus, was schon auf der Liste steht', () => {
    const s = [{ item: 'Regenjacke', reason: '' }, { item: 'Adapter', reason: '' }];
    expect(openSuggestions(s, ['Reise-Adapter Typ G'])).toEqual([{ item: 'Regenjacke', reason: '' }]);
  });

  it('erkennt dasselbe unter anderem Namen', () => {
    const s = [{ item: 'Medizinische Notfallausrüstung', reason: '' }, { item: 'Sonnencreme', reason: '' }, { item: 'Powerbank', reason: '' }];
    expect(openSuggestions(s, ['Reiseapotheke', 'Sonnenmilch LSF 50']).map((x) => x.item)).toEqual(['Powerbank']);
  });

  it('zeigt gleiche Dinge nur einmal', () => {
    const s = [{ item: 'Reiseapotheke', reason: '' }, { item: 'Medizinische Notfallausrüstung', reason: '' }, { item: 'reiseapotheke', reason: '' }];
    expect(openSuggestions(s, []).map((x) => x.item)).toEqual(['Reiseapotheke']);
  });

  it('fasst nur wirklich gleiche Dinge zusammen', () => {
    const cases: Array<[string[], string[], string[]]> = [
      [['Reisepass'], ['Impfausweis', 'Führerschein'], ['Impfausweis', 'Führerschein']],
      [['Reiseapotheke'], ['Notfallkontakte ausgedruckt', 'Notfallnummern'], ['Notfallkontakte ausgedruckt', 'Notfallnummern']],
      [['Ladekabel'], ['Ladegerät Kamera', 'Netzteil Laptop'], ['Ladegerät Kamera', 'Netzteil Laptop']],
      [['Regenjacke'], ['Regenschirm', 'Poncho'], ['Regenschirm', 'Poncho']],
      [['Reiseapotheke'], ['Medizinische Notfallausrüstung'], []],
      [['Ladekabel'], ['Ladegerät'], []],
      [['Reisepass'], ['Personalausweis'], []],
    ];
    for (const [have, sug, expected] of cases) {
      expect(openSuggestions(sug.map((item) => ({ item, reason: '' })), have).map((x) => x.item)).toEqual(expected);
    }
  });
});
