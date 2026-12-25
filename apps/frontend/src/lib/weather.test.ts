import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto, DailyForecastDto } from '../api/client';
import {
  ageLabel, assembleDays, dayTitle, describeCode, mainSegment, oldestFetchedAt, searchPlaces, standLabel,
  tripDayRange, weatherErrorMessage, weatherSegments, weatherSummary, type DayRange, type DayWeather, type FetchJson,
} from './weather';

const TODAY = '2026-11-29';

function plus(iso: string, n: number): string {
  const d = new Date(`${iso}T12:00:00`);
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Unterkunft mit Aufenthalt; nur die Felder, die die Wetter-Zuordnung braucht. */
function stay(id: string, status: AccommodationOptionDto['status'], lat: number, lon: number, checkIn: string, checkOut: string, name: string) {
  return { id, status, latitude: lat, longitude: lon, placeName: name, stay: { checkInDate: checkIn, checkOutDate: checkOut } } as unknown as AccommodationOptionDto;
}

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

  it('nennt ein Land als Ziel nur einmal', async () => {
    const r = await searchPlaces('Island', async () => ({ results: [{ name: 'Island', latitude: 65, longitude: -18, country: 'Island' }] }));
    expect(r[0].label).toBe('Island');
  });

  it('kommt mit leerer Trefferliste klar', async () => {
    expect(await searchPlaces('xyzxyz', async () => ({}))).toEqual([]);
  });
});

describe('tripDayRange', () => {
  it('beginnt bei Reisebeginn, wenn der in der Zukunft liegt', () => {
    expect(tripDayRange({ startDate: '2026-12-05', endDate: '2026-12-09' }, TODAY)).toEqual({ from: '2026-12-05', to: '2026-12-09' });
  });

  it('zeigt bei laufenden Reisen ab heute und bei Reisen ohne Datum die nächste Woche', () => {
    expect(tripDayRange({ startDate: '2026-11-20', endDate: '2026-12-02' }, TODAY)).toEqual({ from: TODAY, to: '2026-12-02' });
    expect(tripDayRange({}, TODAY)).toEqual({ from: TODAY, to: plus(TODAY, 6) });
  });

  it('liefert null für vergangene Reisen und kapselt lange Reisen auf 31 Tage', () => {
    expect(tripDayRange({ startDate: '2026-01-01', endDate: '2026-01-10' }, TODAY)).toBeNull();
    expect(tripDayRange({ startDate: '2026-12-01', endDate: '2027-03-01' }, TODAY)).toEqual({ from: '2026-12-01', to: '2026-12-31' });
  });
});

describe('weatherSegments', () => {
  const algarve = { latitude: 37.0194, longitude: -7.9304 };
  const casa = stay('a1', 'FAVORITE', 37.1187, -8.5186, plus(TODAY, 64), plus(TODAY, 78), 'Casa da Praia');

  it('legt die Tage am Reiseziel und die Tage der Unterkunft in getrennte Abschnitte', () => {
    const range: DayRange = { from: plus(TODAY, 62), to: plus(TODAY, 80) };
    const segments = weatherSegments(algarve, [casa], range);
    expect(segments).toEqual([
      { key: '37.0194,-7.9304', lat: 37.0194, lon: -7.9304, from: plus(TODAY, 62), to: plus(TODAY, 63), place: null },
      { key: '37.1187,-8.5186', lat: 37.1187, lon: -8.5186, from: plus(TODAY, 64), to: plus(TODAY, 77), place: 'Casa da Praia' },
      { key: '37.0194,-7.9304', lat: 37.0194, lon: -7.9304, from: plus(TODAY, 78), to: plus(TODAY, 80), place: null },
    ]);
  });

  it('ignoriert verworfene Optionen und solche ohne Aufenthalt, gebucht schlägt Favorit', () => {
    const range: DayRange = { from: plus(TODAY, 64), to: plus(TODAY, 66) };
    const discarded = stay('a3', 'DISCARDED', 37.2, -8.0, plus(TODAY, 64), plus(TODAY, 66), 'Quinta do Sol');
    const booked = stay('a2', 'BOOKED', 37.0989, -8.4701, plus(TODAY, 65), plus(TODAY, 70), 'Hotel Tivoria');
    const watching = { ...stay('a5', 'WATCHING', 37.3, -8.3, '', '', 'Ohne Datum'), stay: null } as unknown as AccommodationOptionDto;
    const segments = weatherSegments(algarve, [casa, discarded, booked, watching], range);
    expect(segments.map((s) => [s.place, s.from, s.to])).toEqual([
      ['Casa da Praia', plus(TODAY, 64), plus(TODAY, 64)],
      ['Hotel Tivoria', plus(TODAY, 65), plus(TODAY, 66)],
    ]);
  });

  it('nimmt für das typische Wetter den Ort mit den meisten Tagen am Stück', () => {
    const segments = weatherSegments(algarve, [casa], { from: plus(TODAY, 62), to: plus(TODAY, 80) });
    expect(mainSegment(segments)?.place).toBe('Casa da Praia');
    expect(mainSegment(weatherSegments(algarve, [], { from: plus(TODAY, 1), to: plus(TODAY, 3) }))).toMatchObject({ lat: 37.0194, place: null });
    expect(mainSegment([])).toBeNull();
  });
});

describe('assembleDays', () => {
  it('ordnet die Vorhersagen zu und lässt Tage ohne Vorhersage als „noch keine“ stehen', () => {
    const range: DayRange = { from: TODAY, to: plus(TODAY, 3) };
    const segments = weatherSegments({ latitude: 37, longitude: -8 }, [], range);
    const response = {
      status: 'ready', stale: false, latitude: 37, longitude: -8, timezone: 'Europe/Lisbon', fetchedAt: '2026-11-29T10:00:00Z', horizonEnd: plus(TODAY, 1), hint: null,
      days: [
        { date: TODAY, code: 1, maxTempC: 18.2, minTempC: 11, precipitationMm: 0, rainChance: 5, windSpeedKmh: 12.5 },
        { date: plus(TODAY, 1), code: 61, maxTempC: 16, minTempC: 10, precipitationMm: 4.2, rainChance: 70, windSpeedKmh: 20 },
      ],
    } as DailyForecastDto;
    const rows = assembleDays(segments, new Map([[segments[0].key, response]]), range);
    expect(rows.map((r) => r.kind)).toEqual(['forecast', 'forecast', 'none', 'none']);
    expect(rows[0]).toMatchObject({ kind: 'forecast', date: TODAY, place: null, day: { code: 1 } });
    expect(rows[2]).toEqual({ kind: 'none', date: plus(TODAY, 2), place: null });
  });
});

describe('Stand und Alter', () => {
  it('nimmt den ältesten Abrufzeitpunkt als Stand', () => {
    const a = { fetchedAt: '2026-11-29T10:02:00Z' } as DailyForecastDto;
    const b = { fetchedAt: '2026-11-29T10:00:00Z' } as DailyForecastDto;
    expect(oldestFetchedAt([a, b])).toBe('2026-11-29T10:00:00Z');
    expect(oldestFetchedAt([])).toBeNull();
  });

  it('nennt heute, gestern oder das Datum mit Uhrzeit', () => {
    const now = new Date('2026-11-29T15:30:00');
    expect(standLabel('2026-11-29T14:05:00', now)).toBe('heute 14:05 Uhr');
    expect(standLabel('2026-11-28T23:10:00', now)).toBe('gestern 23:10 Uhr');
    expect(standLabel('2026-11-20T18:02:00', now)).toBe('20.11. 18:02 Uhr');
  });

  it('bildet das Alter in Minuten, Stunden und Tagen ab', () => {
    const now = new Date('2026-11-29T15:30:00');
    expect(ageLabel('2026-11-29T15:29:40', now)).toBe('gerade eben');
    expect(ageLabel('2026-11-29T15:25:00', now)).toBe('vor 5 Min.');
    expect(ageLabel('2026-11-29T13:30:00', now)).toBe('vor 2 Std.');
    expect(ageLabel('2026-11-26T15:30:00', now)).toBe('vor 3 Tagen');
    expect(ageLabel('2026-11-28T15:30:00', now)).toBe('vor 1 Tag');
  });

  it('fasst einen Tag für Tooltip und Screenreader zusammen', () => {
    expect(dayTitle({ kind: 'none', date: TODAY, place: 'Fjordhus Bergen' })).toBe('Noch keine Vorhersage für diesen Tag · Fjordhus Bergen');
    const row = {
      kind: 'forecast' as const, date: TODAY, place: null,
      day: { date: TODAY, code: 61, maxTempC: 18.2, minTempC: 11, precipitationMm: 4, rainChance: 70, windSpeedKmh: 12.5 },
    };
    expect(dayTitle(row)).toBe('Regen · 18° / 11° · 70 % Regen · 13 km/h Wind');
  });

  it('übersetzt Fehler herzlich', () => {
    expect(weatherErrorMessage(new Error('Wetterdienst nicht erreichbar.'))).toBe('Wetterdienst nicht erreichbar.');
    expect(weatherErrorMessage(new TypeError('Failed to fetch'))).toBe('Das Wetter ist gerade nicht erreichbar. Alles andere in der Reise funktioniert weiter.');
  });
});

describe('describeCode', () => {
  it('ordnet gängige Codes zu', () => {
    expect(describeCode(0).label).toBe('Sonnig');
    expect(describeCode(63).label).toBe('Regen');
    expect(describeCode(95).label).toBe('Gewitter');
  });
});

describe('Tagesabschnitte (#128)', () => {
  it('liest einen Abschnitt verständlich vor', async () => {
    const { partSummary } = await import('./weather');
    expect(partSummary({ part: 'MORNING', tempC: 12.4, code: 2, rainChance: 20 })).toBe('Morgens: 12°, Heiter, Regen 20 %');
    expect(partSummary({ part: 'EVENING', tempC: null, code: null, rainChance: null })).toBe('Abends: keine Angaben');
  });
});

describe('Schätzung aus Vorjahren (#130)', () => {
  it('füllt Tage ohne Vorhersage und kennzeichnet sie', async () => {
    const { assembleDays, dayTitle, missingRanges, partSummary } = await import('./weather');
    const seg = { key: '1,2', lat: 1, lon: 2, from: '2027-07-01', to: '2027-07-03', place: null };
    const forecast = { status: 'ready', stale: false, latitude: 1, longitude: 2, timezone: null, fetchedAt: '2027-06-20T00:00:00Z', horizonEnd: '2027-07-01', hint: null,
      days: [{ date: '2027-07-01', code: 0, maxTempC: 30, minTempC: 20, precipitationMm: 0, rainChance: 0, windSpeedKmh: 5 }] } as never;
    const range = { from: '2027-07-01', to: '2027-07-03' };
    const base = assembleDays([seg], new Map([['1,2', forecast]]), range);
    expect(base.map((r) => r.kind)).toEqual(['forecast', 'none', 'none']);
    expect(missingRanges([seg], base)).toEqual([{ segment: seg, from: '2027-07-02', to: '2027-07-03' }]);
    const estimates = new Map([['1,2', { latitude: 1, longitude: 2, years: 3, fetchedAt: '', days: [
      { date: '2027-07-02', code: 2, maxTempC: 29.4, minTempC: 19.6, rainShare: 14, samples: 21, parts: [] },
      { date: '2027-07-03', code: null, maxTempC: null, minTempC: null, rainShare: null, samples: 0, parts: [] },
    ] }]]);
    const rows = assembleDays([seg], new Map([['1,2', forecast]]), range, estimates);
    expect(rows.map((r) => r.kind)).toEqual(['forecast', 'estimate', 'none']);
    expect(dayTitle(rows[1])).toBe('Schätzung aus Vorjahren, keine Vorhersage · Heiter · ca. 29° / 20° · Regen an 14 % der Tage');
    expect(partSummary({ part: 'MIDDAY', tempC: 28, code: 0, rainChance: 10 }, true)).toBe('Mittags: ca. 28°, Sonnig, Regen an 10 % der Tage');
  });
});

describe('Wetter in einer Zeile', () => {
  const day = (kind: DayWeather['kind'], date: string, maxTempC: number | null) => ({ kind, date, day: { date, code: 0, maxTempC } }) as unknown as DayWeather;

  it('nennt heute, sonst die Spanne der Reisetage, und kennzeichnet eine Schätzung', () => {
    expect(weatherSummary([day('forecast', TODAY, 17.4), day('forecast', plus(TODAY, 1), 12)], null, TODAY)).toBe('Heute 17°, Sonnig');
    const later = [day('forecast', plus(TODAY, 3), 15.6), day('estimate', plus(TODAY, 4), 21.2), day('none', plus(TODAY, 5), null)];
    expect(weatherSummary(later, null, TODAY)).toBe('Tagsüber 16 bis 21°');
    expect(weatherSummary(later.slice(1), null, TODAY)).toBe('Meist 21°');
  });

  it('greift ohne Tageswerte auf das Klima zurück und sagt sonst nichts', () => {
    const climate = { avgMaxC: 17.6, avgMinC: 9.1 } as Parameters<typeof weatherSummary>[1];
    expect(weatherSummary([day('none', TODAY, null)], climate, TODAY)).toBe('Meist 18°, nachts 9°');
    expect(weatherSummary([day('none', TODAY, null)], null, TODAY)).toBeNull();
  });
});
