// Wetter pro Reisetag (#25) und Ortssuche über Open-Meteo (kostenlos, ohne API-Key). Reine Logik, Netz wird injiziert (testbar).
//  - Ortssuche (Geocoding) fragt Open-Meteo direkt aus dem Browser
//  - Vorhersage und Klima kommen vom Backend: es fragt Open-Meteo, hält die Daten 15 Minuten vor und behält den letzten
//    Stand, wenn der Dienst ausfällt (ADR-0015: Aufrufe Dritter nur vom Backend)
// Hier passiert nur die Zuordnung (welcher Tag hat welchen Ort) und die Darstellung.

import type { AccommodationOptionDto, ClimateDto, DailyForecastDto, EstimateDayDto, EstimatesDto, ForecastDayDto, ForecastPartDto, TripDto } from '../api/client';
import { cruiseDay, portCoords, seaPosition } from './dayPlace';
import { cleanPlace } from './format';

export type FetchJson = (url: string) => Promise<unknown>;

export interface Place {
  /** Anzeigename, z. B. „Lissabon, Portugal". */
  label: string;
  latitude: number;
  longitude: number;
}

/** So viele Reisetage zeigt die Wetterkarte höchstens; längere Reisen zeigen den Anfang. */
export const MAX_SHOWN_DAYS = 31;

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
const diffDays = (a: string, b: string) => Math.round((parse(b).getTime() - parse(a).getTime()) / 86_400_000);

// ---------------------------------------------------------------- Ortssuche

interface GeoResult { name: string; latitude: number; longitude: number; country?: string; admin1?: string }

export async function searchPlaces(query: string, fetchJson: FetchJson = defaultFetchJson): Promise<Place[]> {
  const q = query.trim();
  if (q.length < 2) return [];
  const url = `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(q)}&count=5&language=de&format=json`;
  const data = (await fetchJson(url)) as { results?: GeoResult[] };
  return (data.results ?? []).map((r) => ({
    label: cleanPlace([r.name, r.admin1, r.country].filter(Boolean).join(', ')),
    latitude: round(r.latitude),
    longitude: round(r.longitude),
  }));
}
const round = (n: number) => Math.round(n * 10_000) / 10_000;

// ------------------------------------------------------- Wetter je Reisetag

export interface DayRange { from: string; to: string }

/**
 * Die Tage, die die Karte zeigt: Reisen mit festem Beginn ab Reisebeginn, sonst ab heute; ohne Ende die nächste Woche.
 * Liegt die Reise schon in der Vergangenheit, gibt es nichts zu zeigen (null).
 */
export function tripDayRange(trip: Pick<TripDto, 'startDate' | 'endDate'>, today: string): DayRange | null {
  if (trip.endDate && trip.endDate < today) return null;
  const from = trip.startDate && trip.startDate > today ? trip.startDate : today;
  const to = trip.endDate ?? addDays(from, 6);
  if (diffDays(from, to) >= MAX_SHOWN_DAYS) return { from, to: addDays(from, MAX_SHOWN_DAYS - 1) };
  return { from, to };
}

/** Zeitabschnitt am selben Ort: entweder an einer Unterkunft oder am Reiseziel. */
export interface WeatherSegment {
  /** Koordinaten als Karte-Schlüssel – gleicher Ort, gleiche Abfrage. */
  key: string;
  lat: number;
  lon: number;
  from: string;
  to: string;
  /** Ort der Unterkunft an diesen Tagen (bei Kreuzfahrt der Hafen oder „Auf See“); null am Reiseziel. */
  place: string | null;
}

const rank = (status: AccommodationOptionDto['status']) => (status === 'BOOKED' ? 0 : status === 'FAVORITE' ? 1 : 2);

/**
 * Je Tag der passende Ort: die Unterkunft des Tages (#20), sonst das Reiseziel. Aufeinanderfolgende Tage am selben Ort
 * werden zu einem Abschnitt zusammengefasst. Liegen mehrere Unterkünfte über einem Tag, gewinnt die gebuchte vor der
 * Favoritin vor sonstigen, bei Gleichheit die mit dem späteren Check-in. Verworfene Optionen zählen nicht.
 */
export function weatherSegments(
  trip: { latitude: number; longitude: number },
  options: AccommodationOptionDto[],
  range: DayRange,
): WeatherSegment[] {
  const stays = options
    .filter((o) => o.stay?.checkInDate && o.stay.checkOutDate && o.latitude != null && o.longitude != null && o.status !== 'DISCARDED')
    .map((o) => ({
      lat: o.latitude as number,
      lon: o.longitude as number,
      checkIn: o.stay?.checkInDate as string,
      checkOut: o.stay?.checkOutDate as string,
      placeName: o.placeName,
      rank: rank(o.status),
    }))
    .sort((a, b) => a.rank - b.rank || (a.checkIn < b.checkIn ? 1 : -1));
  const stayAt = (date: string) => stays.find((s) => s.checkIn <= date && date < s.checkOut);

  const segments: WeatherSegment[] = [];
  for (let date = range.from; date <= range.to; date = addDays(date, 1)) {
    const stay = stayAt(date);
    let lat = stay ? stay.lat : trip.latitude;
    let lon = stay ? stay.lon : trip.longitude;
    let place = stay ? stay.placeName : null;
    // Kreuzfahrt: im Hafen zählt der Hafen, auf See ungefähr die Mitte zwischen zwei Häfen
    const cruise = cruiseDay(options, date);
    const port = portCoords(cruise);
    if (port) {
      ({ lat, lon } = port);
      place = port.name;
    } else if (cruise?.kind === 'sea') {
      const ship = options.find((o) => o.id === cruise.optionId);
      const pos = ship ? seaPosition(ship, date) : null;
      if (pos) ({ lat, lon } = pos);
      place = 'Auf See';
    }
    const last = segments[segments.length - 1];
    if (last && last.lat === lat && last.lon === lon && last.place === place) {
      last.to = date;
    } else {
      segments.push({ key: `${lat},${lon}`, lat, lon, from: date, to: date, place });
    }
  }
  return segments;
}

const segmentDays = (s: WeatherSegment) => diffDays(s.from, s.to) + 1;

/** Der Ort mit den meisten Tagen am Stück: Sein typisches Wetter steht für die ganze Reise. */
export function mainSegment(segments: WeatherSegment[]): WeatherSegment | null {
  return segments.reduce<WeatherSegment | null>((best, s) => (!best || segmentDays(s) > segmentDays(best) ? s : best), null);
}

export type DayWeather =
  | { kind: 'forecast'; date: string; place: string | null; day: ForecastDayDto }
  /** Schätzung aus Vorjahren (#130) – ausdrücklich keine Vorhersage */
  | { kind: 'estimate'; date: string; place: string | null; day: EstimateDayDto }
  | { kind: 'none'; date: string; place: string | null };

/** Ordnet die Vorhersagen der Abschnitte den Tagen zu; Tage ohne Vorhersage bleiben als „noch keine“ stehen. */
export function assembleDays(
  segments: WeatherSegment[], responses: Map<string, DailyForecastDto>, range: DayRange,
  estimates: Map<string, EstimatesDto> = new Map(),
): DayWeather[] {
  const result: DayWeather[] = [];
  for (let date = range.from; date <= range.to; date = addDays(date, 1)) {
    const segment = segments.find((s) => s.from <= date && date <= s.to);
    const response = segment ? responses.get(segment.key) : undefined;
    const day = response?.days.find((d) => d.date === date);
    const place = segment?.place ?? null;
    const estimate = !day && segment ? estimates.get(segment.key)?.days.find((d) => d.date === date) : undefined;
    if (day) result.push({ kind: 'forecast', date, place, day });
    else if (estimate && (estimate.maxTempC != null || estimate.code != null)) result.push({ kind: 'estimate', date, place, day: estimate });
    else result.push({ kind: 'none', date, place });
  }
  return result;
}

// ---------------------------------------------------------------- Darstellung

export const PART_LABELS: Record<ForecastPartDto['part'], string> = { MORNING: 'Morgens', MIDDAY: 'Mittags', EVENING: 'Abends' };

/** Vorlesetext eines Tagesabschnitts: „Morgens: 12 °C, Heiter, Regen 20 %“; als Schätzung mit „ca.“ und Regen-Anteil. */
export function partSummary(part: ForecastPartDto, estimate = false): string {
  const bits = [
    part.tempC == null ? null : `${estimate ? 'ca. ' : ''}${formatTemp(part.tempC)}`,
    part.code == null ? null : describeCode(part.code).label,
    part.rainChance == null ? null : estimate ? `Regen an ${part.rainChance} % der Tage` : `Regen ${part.rainChance} %`,
  ].filter(Boolean);
  return `${PART_LABELS[part.part]}: ${bits.join(', ') || 'keine Angaben'}`;
}

/** WMO-Wettercode → Symbol (`WeatherIcon.vue`) und Kurzbeschreibung. */
export type WeatherIconKind = 'sun' | 'partly' | 'cloud' | 'fog' | 'drizzle' | 'rain' | 'snow' | 'showers' | 'storm' | 'variable';

export function describeCode(code: number): { icon: WeatherIconKind; label: string } {
  if (code === 0) return { icon: 'sun', label: 'Sonnig' };
  if (code <= 2) return { icon: 'partly', label: 'Heiter' };
  if (code === 3) return { icon: 'cloud', label: 'Bewölkt' };
  if (code === 45 || code === 48) return { icon: 'fog', label: 'Nebel' };
  if (code >= 51 && code <= 57) return { icon: 'drizzle', label: 'Nieselregen' };
  if (code >= 61 && code <= 67) return { icon: 'rain', label: 'Regen' };
  if (code >= 71 && code <= 77) return { icon: 'snow', label: 'Schnee' };
  if (code >= 80 && code <= 82) return { icon: 'showers', label: 'Schauer' };
  if (code === 85 || code === 86) return { icon: 'snow', label: 'Schneeschauer' };
  if (code >= 95) return { icon: 'storm', label: 'Gewitter' };
  return { icon: 'variable', label: 'Wechselhaft' };
}

export const formatTemp = (n: number) => `${Math.round(n)}°`;

/** Der Älteste der Abrufzeitpunkte – der Stand, den die Karte nennt (die Orte werden gemeinsam geladen). */
export function oldestFetchedAt(responses: DailyForecastDto[]): string | null {
  const stamps = responses.map((r) => r.fetchedAt).filter(Boolean).sort();
  return stamps[0] ?? null;
}

const pad = (n: number) => String(n).padStart(2, '0');

/** Abrufzeitpunkt in der Zeitzone des Browsers: „heute 11:45 Uhr“, „gestern 23:10 Uhr“ oder „27.11. 18:02 Uhr“. */
export function standLabel(fetchedAt: string, now = new Date()): string {
  const at = new Date(fetchedAt);
  const clock = `${pad(at.getHours())}:${pad(at.getMinutes())}`;
  const today = iso(now);
  if (iso(at) === today) return `heute ${clock} Uhr`;
  if (iso(at) === addDays(today, -1)) return `gestern ${clock} Uhr`;
  return `${pad(at.getDate())}.${pad(at.getMonth() + 1)}. ${clock} Uhr`;
}

/** Alter der Daten in einem Satz: „gerade eben“, „vor 5 Min.“, „vor 2 Std.“, „vor 3 Tagen“. */
export function ageLabel(fetchedAt: string, now = new Date()): string {
  const minutes = Math.max(0, Math.floor((now.getTime() - new Date(fetchedAt).getTime()) / 60_000));
  if (minutes < 1) return 'gerade eben';
  if (minutes < 60) return `vor ${minutes} Min.`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `vor ${hours} Std.`;
  return `vor ${Math.floor(hours / 24)} ${Math.floor(hours / 24) === 1 ? 'Tag' : 'Tagen'}`;
}

/** Eine Zeile für Tooltip und Screenreader: alles, was der Tag an Wetter mitbringt. */
/** Tage ohne Vorhersage je Abschnitt – für die Schätzung aus Vorjahren (#130). */
export function missingRanges(segments: WeatherSegment[], rows: DayWeather[]): { segment: WeatherSegment; from: string; to: string }[] {
  const result: { segment: WeatherSegment; from: string; to: string }[] = [];
  for (const segment of segments) {
    const dates = rows.filter((r) => r.kind === 'none' && segment.from <= r.date && r.date <= segment.to).map((r) => r.date);
    if (dates.length) result.push({ segment, from: dates[0], to: dates[dates.length - 1] });
  }
  return result;
}

/** Das Wetter der Reise für die Kachel, z. B. „Tagsüber 16 bis 21°“, bei Schätzungen „Meist …“; null, solange nichts vorliegt. */
export function weatherSummary(rows: readonly DayWeather[], climate: ClimateDto | null, today: string): string | null {
  const first = rows[0];
  if (first?.kind === 'forecast' && first.date === today && first.day.maxTempC != null) {
    return `Heute ${formatTemp(first.day.maxTempC)}, ${describeCode(first.day.code).label}`;
  }
  const known = rows.filter((r) => r.kind !== 'none');
  const temps = known.map((r) => r.day.maxTempC).filter((n): n is number => n != null).map(Math.round);
  if (temps.length) {
    const [lo, hi] = [Math.min(...temps), Math.max(...temps)];
    const range = lo === hi ? `${lo}°` : `${lo} bis ${hi}°`;
    return known.some((r) => r.kind === 'forecast') ? `Tagsüber ${range}` : `Meist ${range}`;
  }
  return climate?.avgMaxC != null ? `Meist ${formatTemp(climate.avgMaxC)}${climate.avgMinC != null ? `, nachts ${formatTemp(climate.avgMinC)}` : ''}` : null;
}

export function dayTitle(row: DayWeather): string {
  const place = row.place ? ` · ${row.place}` : '';
  if (row.kind === 'none') return `Noch keine Vorhersage für diesen Tag${place}`;
  if (row.kind === 'estimate') {
    const bits = ['Schätzung aus Vorjahren, keine Vorhersage'];
    if (row.day.code != null) bits.push(describeCode(row.day.code).label);
    if (row.day.maxTempC != null && row.day.minTempC != null) bits.push(`ca. ${formatTemp(row.day.maxTempC)} / ${formatTemp(row.day.minTempC)}`);
    if (row.day.rainShare != null) bits.push(`Regen an ${row.day.rainShare} % der Tage`);
    return bits.join(' · ') + place;
  }
  const parts = [describeCode(row.day.code).label];
  if (row.day.maxTempC != null && row.day.minTempC != null) parts.push(`${formatTemp(row.day.maxTempC)} / ${formatTemp(row.day.minTempC)}`);
  if (row.day.rainChance != null) parts.push(`${row.day.rainChance} % Regen`);
  if (row.day.windSpeedKmh != null) parts.push(`${Math.round(row.day.windSpeedKmh)} km/h Wind`);
  return parts.join(' · ') + place;
}

/** Herzlich, nicht technisch: den Hinweis des Backends durchreichen, Netzfehler in einen Satz übersetzen. */
export function weatherErrorMessage(e: unknown): string {
  const detail = (e as { detail?: string })?.detail ?? (e instanceof Error && !(e instanceof TypeError) ? e.message : undefined);
  if (typeof detail === 'string' && detail.trim()) return detail;
  return 'Das Wetter ist gerade nicht erreichbar. Alles andere in der Reise funktioniert weiter.';
}
