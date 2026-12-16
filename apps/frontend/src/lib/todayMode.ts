// Heute-Modus (#222): was man heute als Nächstes tut. Reine Logik, die Ansicht liegt in TripToday.vue.

import type { ActivityDto } from '../api/client';
import { activitiesOn } from './activities';
import { distanceM, googleMapsUrl, walkMinutes } from './tripMap';

export interface TodayStop {
  activity: ActivityDto;
  done: boolean;
}

/** Heutige Stopps mit Ort, in Planfolge. Erledigte stehen erst danach dazu, durchgestrichen. */
export function todayStops(activities: readonly ActivityDto[], day: string, doneIds: ReadonlySet<string>): TodayStop[] {
  return activitiesOn(activities, day)
    .filter((a) => a.latitude != null && a.longitude != null)
    .map((a) => ({ activity: a, done: doneIds.has(a.id) }));
}

/** Der nächste offene Stopp, sonst null (alles erledigt oder nichts geplant). */
export function nextStop(stops: readonly TodayStop[]): TodayStop | null {
  return stops.find((s) => !s.done) ?? null;
}

/** Gehweg in Minuten vom Standort (oder vom vorherigen Stopp) zum Ziel. */
export function walkTo(from: { lat: number; lon: number }, to: { lat: number; lon: number }): number {
  return walkMinutes(distanceM(from, to));
}

/** „Jetzt losgehen“, „in 25 Min. losgehen“ oder „schon zu spät“, abhängig von Uhrzeit des Stopps und Gehzeit. */
export function leaveLabel(startTime: string | null, walkMin: number, nowHm: string): string | null {
  if (!startTime) return null;
  const toMin = (hm: string) => Number(hm.slice(0, 2)) * 60 + Number(hm.slice(3, 5));
  const left = toMin(startTime.slice(0, 5)) - walkMin - toMin(nowHm);
  if (left > 0) return `in ${left} Min. losgehen`;
  if (left > -15) return 'jetzt losgehen';
  return 'schon knapp';
}

/** Google-Maps-Link zu Fuß zum Ziel (genau ein Ziel). */
export function navigateUrl(stop: { lat: number; lon: number }): string {
  return `https://www.google.com/maps/dir/?api=1&destination=${stop.lat},${stop.lon}&travelmode=walking`;
}

/** Erledigt-Stand je Reise und Tag: heute lokal, später geteilt. */
export const doneKey = (tripId: string, day: string) => `vp:heute:${tripId}:${day}`;

export function readDone(storage: Pick<Storage, 'getItem'>, tripId: string, day: string): Set<string> {
  try {
    const raw = storage.getItem(doneKey(tripId, day));
    return new Set(raw ? (JSON.parse(raw) as string[]) : []);
  } catch {
    return new Set();
  }
}

export function writeDone(storage: Pick<Storage, 'setItem'>, tripId: string, day: string, ids: ReadonlySet<string>): void {
  try {
    storage.setItem(doneKey(tripId, day), JSON.stringify([...ids]));
  } catch {
    // Speicher voll oder gesperrt: der Stand gilt dann nur für diese Sitzung
  }
}

export { googleMapsUrl };
