import { describe, expect, it } from 'vitest';
import { describeCode, loadWeather, searchPlaces, type FetchJson } from './weather';

const TODAY = '2026-11-26';

describe('searchPlaces', () => {
  it('liefert Treffer mit Anzeigenamen und lässt zu kurze Eingaben aus', async () => {
    const calls: string[] = [];
    const f: FetchJson = async (url) => {
      calls.push(url);
      return { results: [{ name: 'Lissabon', latitude: 38.71667, longitude: -9.13333, country: 'Portugal', admin1: 'Lissabon' }] };
    };
    expect(await searchPlaces('L', f)).toEqual([]);
    expect(calls).toHaveLength(0);
    const r = await searchPlaces('Lissabon', f);
    expect(r).toEqual([{ label: 'Lissabon, Portugal', latitude: 38.7167, longitude: -9.1333 }]);
    expect(calls[0]).toContain('name=Lissabon');
  });

  it('kommt mit leerer Trefferliste klar', async () => {
    expect(await searchPlaces('xyzxyz', async () => ({}))).toEqual([]);
  });
});

describe('loadWeather', () => {
  const forecast = (from: string, n: number) => ({
    daily: {
      time: Array.from({ length: n }, (_, i) => `d${i}`),
      weather_code: Array(n).fill(3),
      temperature_2m_max: Array(n).fill(20),
      temperature_2m_min: Array(n).fill(10),
      precipitation_probability_max: Array(n).fill(30),
    },
    from,
  });

  it('nutzt die Vorhersage, wenn die Reise im 16-Tage-Fenster beginnt, und begrenzt das Ende', async () => {
    const urls: string[] = [];
    const w = await loadWeather(38.7, -9.1, '2026-12-05', '2026-12-30', TODAY, async (u) => { urls.push(u); return forecast('x', 3); }, () => 1);
    expect(w?.kind).toBe('forecast');
    expect(urls[0]).toContain('start_date=2026-12-05');
    expect(urls[0]).toContain('end_date=2026-12-11'); // heute + 15
  });

  it('zeigt ohne Datum die nächsten 7 Tage', async () => {
    const urls: string[] = [];
    await loadWeather(1, 2, undefined, undefined, TODAY, async (u) => { urls.push(u); return forecast('x', 7); });
    expect(urls[0]).toContain('start_date=2026-11-26');
    expect(urls[0]).toContain('end_date=2026-12-02');
  });

  it('mittelt für weit entfernte Reisen die letzten drei Jahre', async () => {
    const urls: string[] = [];
    const w = await loadWeather(37, -8, '2027-02-01', '2027-02-04', TODAY, async (u) => {
      urls.push(u);
      return { daily: { time: ['a', 'b', 'c', 'd'], temperature_2m_max: [18, 20, 22, 20], temperature_2m_min: [8, 10, 12, 10], precipitation_sum: [0, 2, 0, 5] } };
    });
    expect(urls).toHaveLength(3);
    expect(urls[0]).toContain('start_date=2026-02-01');
    expect(urls[2]).toContain('start_date=2024-02-01');
    expect(w).toMatchObject({ kind: 'climate', avgMax: 20, avgMin: 10, totalDays: 4, years: 3, rainyDays: 2 });
  });

  it('ignoriert Lücken im Archiv und liefert null, wenn nichts übrig bleibt', async () => {
    const w = await loadWeather(0, 0, '2027-02-01', '2027-02-02', TODAY, async () => ({
      daily: { time: ['a', 'b'], temperature_2m_max: [null, null], temperature_2m_min: [null, null], precipitation_sum: [null, null] },
    }));
    expect(w).toBeNull();
  });

  it('liefert null für vergangene Reisen, ohne das Netz zu fragen', async () => {
    let called = false;
    const w = await loadWeather(1, 2, '2026-01-01', '2026-01-10', TODAY, async () => { called = true; return {}; });
    expect(w).toBeNull();
    expect(called).toBe(false);
  });
});

describe('describeCode', () => {
  it('ordnet gängige Codes zu', () => {
    expect(describeCode(0).label).toBe('Sonnig');
    expect(describeCode(63).label).toBe('Regen');
    expect(describeCode(95).label).toBe('Gewitter');
  });
});
