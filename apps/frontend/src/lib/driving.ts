import type { DrivingRouteDto, RouteDto } from '../api/client';
import { durationLabel, instant } from './routes';

// Straßenroute für Autofahrten (#78): Kilometer und Fahrzeit kommen vom Backend (OSRM, ausweichend Valhalla).
// `source: 'LINE'` heißt: gerade keine Straßenroute, nur die Luftlinie – dann gibt es auch keine Fahrzeit.

export interface Point { lat: number; lon: number }

export function kmText(meters: number): string {
  const km = meters / 1000;
  return `${km.toLocaleString('de-DE', { maximumFractionDigits: km < 10 ? 1 : 0 })} km`;
}

export function minutesText(minutes: number): string {
  const start = new Date(0).toISOString();
  return durationLabel({ departureAt: start, arrivalAt: new Date(minutes * 60_000).toISOString() });
}

const valid = (lat: number | null, lon: number | null) => lat != null && lon != null && Number.isFinite(lat) && Number.isFinite(lon);

/** Start und Ziel einer Autofahrt; `null`, wenn es keine ist oder einem Ort die Koordinaten fehlen. */
export function carEnds(r: RouteDto): { from: Point; to: Point } | null {
  if (r.mode !== 'CAR' || !valid(r.from.latitude, r.from.longitude) || !valid(r.to.latitude, r.to.longitude)) return null;
  return { from: { lat: r.from.latitude!, lon: r.from.longitude! }, to: { lat: r.to.latitude!, lon: r.to.longitude! } };
}

/** Wahr, wenn die reine Fahrzeit länger ist als die eingetragene Dauer. */
export function longerThanPlanned(r: Pick<RouteDto, 'departureAt' | 'arrivalAt'>, d: DrivingRouteDto): boolean {
  return d.minutes != null && d.minutes > (instant(r.arrivalAt) - instant(r.departureAt)) / 60_000;
}

/** Ankunft als Ortszeit am Ziel („2027-06-14T13:20“), auf 5 Minuten aufgerundet; `null` ohne gültige Abfahrt. */
export function suggestedArrival(departure: string, minutes: number, shiftHours: number): string | null {
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(departure)) return null;
  const start = Date.parse(`${departure}:00Z`); // nur Rechnen mit der Wanduhr, keine echte UTC-Zeit
  if (!Number.isFinite(start)) return null;
  const step = 5 * 60_000;
  const end = Math.ceil((start + (minutes + (Number.isFinite(shiftHours) ? shiftHours : 0) * 60) * 60_000) / step) * step;
  return new Date(end).toISOString().slice(0, 16);
}
