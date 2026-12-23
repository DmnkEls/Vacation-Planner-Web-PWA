// Heute-Modus (#222): was man heute als Nächstes tut. Reine Logik, die Ansicht liegt in TripToday.vue.

import type { ActivityDto } from '../api/client';
import { activitiesOn } from './activities';
import { distanceM, googleMapsUrl, walkMinutes } from './tripMap';

/** Ein Stopp einer Tour im Heute-Modus; sein Erledigt-Stand liegt nur auf dem Gerät. */
export interface TourStopState {
  key: string;
  name: string;
  lat: number | null;
  lon: number | null;
  time: string | null;
  done: boolean;
}

export interface TodayStop {
  activity: ActivityDto;
  done: boolean;
  tourStops: TourStopState[];
}

/** Heutige Stopps mit Ort, in Planfolge. Erledigte stehen erst danach dazu, durchgestrichen. */
export function todayStops(activities: readonly ActivityDto[], day: string, doneIds: ReadonlySet<string>): TodayStop[] {
  return activitiesOn(activities, day)
    .filter((a) => a.latitude != null && a.longitude != null)
    .map((a) => ({
      activity: a,
      done: doneIds.has(a.id),
      tourStops: (a.tour?.stops ?? []).map((t, i) => ({
        key: `${a.id}:${i}`, name: t.name, lat: t.latitude, lon: t.longitude,
        time: t.time ? t.time.slice(0, 5) : null, done: doneIds.has(`${a.id}:${i}`),
      })),
    }));
}

/** Der nächste offene Stopp, sonst null (alles erledigt oder nichts geplant). */
export function nextStop(stops: readonly TodayStop[]): TodayStop | null {
  return stops.find((s) => !s.done) ?? null;
}

/** Das Ziel für „Navigation“ und „Erledigt“: der erste offene Stopp der Tour, sonst die Aktivität selbst. */
export function nextTarget(stop: TodayStop): { key: string; name: string; lat: number; lon: number; isStop: boolean } | null {
  const open = stop.tourStops.find((t) => !t.done && t.lat != null && t.lon != null);
  if (open) return { key: open.key, name: open.name, lat: open.lat as number, lon: open.lon as number, isStop: true };
  if (stop.done || stop.activity.latitude == null || stop.activity.longitude == null) return null;
  return { key: stop.activity.id, name: stop.activity.title, lat: stop.activity.latitude, lon: stop.activity.longitude, isStop: false };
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

/** Ein Punkt auf der Heute-Karte: Zustand bestimmt Farbe und Größe. */
export interface MapPin {
  id: string;
  lat: number;
  lon: number;
  label: string;
  state: 'next' | 'open' | 'done';
}

/** Alle heutigen Stopps mit Koordinaten als Kartenpunkte; der nächste Stopp wird hervorgehoben. */
export function mapPins(stops: readonly TodayStop[], next: TodayStop | null): MapPin[] {
  const activityPins: MapPin[] = stops.map((s) => ({
    id: s.activity.id,
    lat: s.activity.latitude as number,
    lon: s.activity.longitude as number,
    label: s.activity.title,
    state: s.done ? 'done' : s === next || s.activity.id === next?.activity.id ? 'next' : 'open',
  }));
  // Stopps einer Tour, mit eigenem Erledigt-Stand
  const stopPins: MapPin[] = stops.flatMap((s) => s.tourStops
    .filter((t) => t.lat != null && t.lon != null)
    .map((t) => ({ id: t.key, lat: t.lat as number, lon: t.lon as number, label: t.name, state: t.done ? 'done' as const : 'open' as const })));
  return [...activityPins, ...stopPins];
}

/** Linie vom eigenen Standort zum nächsten Stopp als GeoJSON, sonst null (kein Standort oder kein Ziel). */
export interface RouteLine {
  type: 'Feature';
  properties: Record<string, never>;
  geometry: { type: 'LineString'; coordinates: [number, number][] };
}

export function routeToNext(me: { lat: number; lon: number } | null, next: TodayStop | null): RouteLine | null {
  if (!me || !next || next.activity.latitude == null || next.activity.longitude == null) return null;
  return {
    type: 'Feature',
    properties: {},
    geometry: {
      type: 'LineString',
      coordinates: [
        [me.lon, me.lat],
        [next.activity.longitude, next.activity.latitude],
      ],
    },
  };
}
