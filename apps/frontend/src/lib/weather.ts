// Wetter & Ortssuche über Open-Meteo (kostenlos, ohne API-Key). Reine Logik, Netz wird injiziert (testbar).
//  - Geocoding: Ortsname → Koordinaten
//  - Vorhersage: bis ~16 Tage im Voraus
//  - Klima: liegt die Reise weiter weg, mitteln wir dieselben Tage der letzten Jahre (Archiv)

export type FetchJson = (url: string) => Promise<unknown>;

export interface Place {
  /** Anzeigename, z. B. „Lissabon, Portugal". */
  label: string;
  latitude: number;
  longitude: number;
}

export interface WeatherDay {
  date: string; // YYYY-MM-DD
  code: number; // WMO-Wettercode
  max: number;
  min: number;
  rainChance: number | null; // % (nur Vorhersage)
}

export type Weather =
  | { kind: 'forecast'; days: WeatherDay[]; fetchedAt: number }
  | { kind: 'climate'; avgMax: number; avgMin: number; rainyDays: number; totalDays: number; years: number; fetchedAt: number };

/** Open-Meteo liefert Vorhersagen für höchstens 16 Tage (heute + 15). */
export const FORECAST_DAYS = 16;
const CLIMATE_YEARS = 3;

export const defaultFetchJson: FetchJson = async (url) => {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`Wetterdienst antwortet mit ${res.status}`);
  return res.json();
};

const iso = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
const parse = (s: string) => new Date(`${s}T12:00:00`);
function addDays(s: string, n: number): string {
  const d = parse(s);
  d.setDate(d.getDate() + n);
  return iso(d);
}
function shiftYears(s: string, n: number): string {
  const d = parse(s);
  d.setFullYear(d.getFullYear() + n);
  return iso(d);
}
const diffDays = (a: string, b: string) => Math.round((parse(b).getTime() - parse(a).getTime()) / 86_400_000);

// ---------------------------------------------------------------- Ortssuche

interface GeoResult { name: string; latitude: number; longitude: number; country?: string; admin1?: string }

export async function searchPlaces(query: string, fetchJson: FetchJson = defaultFetchJson): Promise<Place[]> {
  const q = query.trim();
  if (q.length < 2) return [];
  const url = `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(q)}&count=5&language=de&format=json`;
  const data = (await fetchJson(url)) as { results?: GeoResult[] };
  return (data.results ?? []).map((r) => ({
    label: [r.name, r.admin1 && r.admin1 !== r.name ? r.admin1 : null, r.country].filter(Boolean).join(', '),
    latitude: round(r.latitude),
    longitude: round(r.longitude),
  }));
}
const round = (n: number) => Math.round(n * 10_000) / 10_000;

// ------------------------------------------------------------------- Wetter

interface Daily {
  time: string[];
  weather_code?: number[];
  temperature_2m_max: number[];
  temperature_2m_min: number[];
  precipitation_probability_max?: number[];
  precipitation_sum?: number[];
}

/**
 * Wählt je nach Reisezeitraum Vorhersage oder Klima.
 * @returns null, wenn die Reise schon vorbei ist.
 */
export async function loadWeather(
  lat: number,
  lon: number,
  start: string | undefined,
  end: string | undefined,
  today: string,
  fetchJson: FetchJson = defaultFetchJson,
  now: () => number = Date.now,
): Promise<Weather | null> {
  if (end && end < today) return null;

  const lastForecastDay = addDays(today, FORECAST_DAYS - 1);
  const from = start && start > today ? start : today;
  if (!start || from <= lastForecastDay) {
    // Vorhersage: Reisezeitraum (bzw. nächste 7 Tage ohne Datum), begrenzt auf das Vorhersagefenster
    const wantedEnd = end ?? addDays(from, 6);
    const to = wantedEnd < lastForecastDay ? wantedEnd : lastForecastDay;
    const url =
      `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}` +
      `&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max` +
      `&timezone=auto&start_date=${from}&end_date=${to}`;
    const d = ((await fetchJson(url)) as { daily: Daily }).daily;
    const days: WeatherDay[] = d.time.map((date, i) => ({
      date,
      code: d.weather_code?.[i] ?? 0,
      max: d.temperature_2m_max[i],
      min: d.temperature_2m_min[i],
      rainChance: d.precipitation_probability_max?.[i] ?? null,
    }));
    return { kind: 'forecast', days, fetchedAt: now() };
  }

  // Klima: gleicher Zeitraum in den letzten Jahren
  const to = end ?? start;
  const lengthDays = Math.min(diffDays(start, to) + 1, 21);
  const rangeEnd = addDays(start, lengthDays - 1);
  const years = Array.from({ length: CLIMATE_YEARS }, (_, i) => -(i + 1));
  const parts = await Promise.all(
    years.map(async (y) => {
      const url =
        `https://archive-api.open-meteo.com/v1/archive?latitude=${lat}&longitude=${lon}` +
        `&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=auto` +
        `&start_date=${shiftYears(start, y)}&end_date=${shiftYears(rangeEnd, y)}`;
      return ((await fetchJson(url)) as { daily: Daily }).daily;
    }),
  );
  const maxes: number[] = [];
  const mins: number[] = [];
  let rainy = 0;
  let days = 0;
  for (const d of parts) {
    d.time.forEach((_, i) => {
      const hi = d.temperature_2m_max[i];
      const lo = d.temperature_2m_min[i];
      if (hi == null || lo == null) return; // Archiv hat teils Lücken
      maxes.push(hi);
      mins.push(lo);
      days++;
      if ((d.precipitation_sum?.[i] ?? 0) >= 1) rainy++;
    });
  }
  if (days === 0) return null;
  const avg = (a: number[]) => a.reduce((s, v) => s + v, 0) / a.length;
  return {
    kind: 'climate',
    avgMax: avg(maxes),
    avgMin: avg(mins),
    // Regentage pro Reisezeitraum (Durchschnitt über die Jahre)
    rainyDays: (rainy / days) * lengthDays,
    totalDays: lengthDays,
    years: parts.length,
    fetchedAt: now(),
  };
}

// ---------------------------------------------------------------- Darstellung

/** WMO-Wettercode → Symbol und Kurzbeschreibung. */
export function describeCode(code: number): { icon: string; label: string } {
  if (code === 0) return { icon: '☀️', label: 'Sonnig' };
  if (code <= 2) return { icon: '🌤️', label: 'Heiter' };
  if (code === 3) return { icon: '☁️', label: 'Bewölkt' };
  if (code === 45 || code === 48) return { icon: '🌫️', label: 'Nebel' };
  if (code >= 51 && code <= 57) return { icon: '🌦️', label: 'Nieselregen' };
  if (code >= 61 && code <= 67) return { icon: '🌧️', label: 'Regen' };
  if (code >= 71 && code <= 77) return { icon: '🌨️', label: 'Schnee' };
  if (code >= 80 && code <= 82) return { icon: '🌦️', label: 'Schauer' };
  if (code === 85 || code === 86) return { icon: '🌨️', label: 'Schneeschauer' };
  if (code >= 95) return { icon: '⛈️', label: 'Gewitter' };
  return { icon: '🌡️', label: 'Wechselhaft' };
}

export const formatTemp = (n: number) => `${Math.round(n)}°`;
