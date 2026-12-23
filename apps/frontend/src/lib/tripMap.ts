import type {
  AccommodationOptionDto, ActivityDto, ActivityInput, DrivingRouteDto, RestaurantItemDto, RouteDto, RoutePlaceDto, SightItemDto,
} from '../api/client';
import { stayCoversDay } from './accommodation';
import { portPoint } from './world';

// Reisekarte (#137): alles mit Koordinaten auf eine Karte – eingeplante Aktivitäten (Farbe = Tag, Zahl = Reihenfolge),
// Unterkünfte, Ankunft/Abflug aus den Strecken und Ideen aus „Ideen rund um …“. Wege zwischen den Stopps als Luftlinie
// mit grober Gehzeit; die echte Navigation übernimmt Google Maps.

export type PointKind = 'activity' | 'stay' | 'route' | 'idea' | 'port' | 'stop';
export type IdeaSource = 'sight' | 'restaurant';

export interface MapPoint {
  key: string;
  kind: PointKind;
  lat: number;
  lon: number;
  title: string;
  subtitle: string;
  /** Tag (ISO) bei Aktivitäten, sonst leer. */
  day: string | null;
  /** Reihenfolge am Tag, ab 1. */
  order: number | null;
  /** Essen oder Erleben – für die Filter. */
  group: 'food' | 'see' | 'other';
  /** Ort einer Autofahrt – bekommt auf der Karte ein Auto statt des Flugzeugs. */
  car?: boolean;
  activity?: ActivityDto;
  idea?: { source: IdeaSource; sight?: SightItemDto; restaurant?: RestaurantItemDto };
}

/** Gut unterscheidbare Farben für Tage (auch in Helligkeit), wiederholt ab Tag 8. */
export const DAY_COLORS = ['#4da3ff', '#ff9f0a', '#bf5af2', '#30d158', '#ff6482', '#64d2ff', '#ffd60a'];
export const dayColor = (days: readonly string[], day: string | null) =>
  day == null ? '#8e8e93' : DAY_COLORS[Math.max(0, days.indexOf(day)) % DAY_COLORS.length];

const valid = (lat: number | null | undefined, lon: number | null | undefined): lat is number =>
  lat != null && lon != null && Math.abs(lat) <= 90 && Math.abs(lon) <= 180;

/** Schlüssel eines Ortes aus einer Strecke; Abflug und Ankunft mit gleichem Ort sind ein Punkt. */
export const routePlaceKey = (place: RoutePlaceDto) => `r:${place.code ?? place.name}:${place.latitude},${place.longitude}`;

const FOOD = new Set(['FOOD']);
const SEE = new Set(['SIGHTSEEING', 'CULTURE', 'NATURE', 'EXCURSION']);

/** Punkte der Reise; Aktivitäten in der Reihenfolge des Tagesplans (so liefert das Backend sie). */
export function tripPoints(activities: readonly ActivityDto[], stays: readonly AccommodationOptionDto[],
  routes: readonly RouteDto[]): MapPoint[] {
  const points: MapPoint[] = [];
  const perDay = new Map<string, number>();
  // Nach Datum, dann Uhrzeit; ohne Uhrzeit hinter den festen Terminen des Tages. Die Reihenfolge aus dem
  // Backend (Position) bleibt bei Gleichstand. So stimmt die Nummer auch bei offline angelegten Einträgen.
  const byTime = [...activities].sort((x, y) => x.date.localeCompare(y.date)
    || (x.startTime == null ? 1 : y.startTime == null ? -1 : x.startTime.localeCompare(y.startTime)));
  for (const a of byTime) {
    if (!valid(a.latitude, a.longitude)) continue;
    const n = (perDay.get(a.date) ?? 0) + 1;
    perDay.set(a.date, n);
    points.push({
      key: `a:${a.id}`, kind: 'activity', lat: a.latitude, lon: a.longitude!, title: a.title,
      subtitle: [a.startTime?.slice(0, 5), a.placeName].filter(Boolean).join(' · '),
      day: a.date, order: n, group: FOOD.has(a.category) ? 'food' : SEE.has(a.category) ? 'see' : 'other', activity: a,
    });
    // Stopps einer Tour als eigene Punkte am Tag der Tour, Endpunkt zuletzt
    for (const [i, t] of (a.tour?.stops ?? []).entries()) {
      if (!valid(t.latitude, t.longitude)) continue;
      points.push({
        key: `t:${a.id}:${i}`, kind: 'stop', lat: t.latitude, lon: t.longitude!, title: t.name,
        subtitle: [`Stopp ${i + 1} · ${a.title}`, t.time?.slice(0, 5)].filter(Boolean).join(' · '),
        day: a.date, order: null, group: 'other',
      });
    }
    const end = a.tour;
    if (end?.endPlaceName && valid(end.endLatitude, end.endLongitude)) {
      points.push({
        key: `t:${a.id}:end`, kind: 'stop', lat: end.endLatitude, lon: end.endLongitude!, title: end.endPlaceName,
        subtitle: `Ende · ${a.title}`, day: a.date, order: null, group: 'other',
      });
    }
  }
  for (const s of stays) {
    if (s.status === 'DISCARDED' || !valid(s.latitude, s.longitude)) continue;
    points.push({
      key: `s:${s.id}`, kind: 'stay', lat: s.latitude, lon: s.longitude!, title: s.name,
      subtitle: s.status === 'BOOKED' ? 'Unterkunft, gebucht' : 'Unterkunft, im Blick', day: null, order: null, group: 'other',
    });
  }
  // Häfen einer Kreuzfahrt: je Tag der Hafen, in dem das Schiff liegt (ohne Seetage)
  for (const s of stays) {
    if (s.status === 'DISCARDED') continue;
    for (const c of s.stay?.portCalls ?? []) {
      const pt = portPoint(c);
      if (!c.placeName || !valid(pt.latitude, pt.longitude)) continue;
      points.push({
        key: `p:${s.id}:${c.date}`, kind: 'port', lat: pt.latitude, lon: pt.longitude!, title: c.placeName,
        subtitle: [`Hafen · ${s.name}`, c.arrivalTime?.slice(0, 5) && `ab ${c.arrivalTime.slice(0, 5)}`].filter(Boolean).join(' · '),
        day: c.date, order: null, group: 'other',
      });
    }
  }
  const seen = new Set<string>();
  for (const r of routes) {
    for (const [place, label] of [[r.from, 'Abfahrt'], [r.to, 'Ankunft']] as const) {
      if (!valid(place.latitude, place.longitude)) continue;
      const key = routePlaceKey(place);
      if (seen.has(key)) continue;
      seen.add(key);
      points.push({
        key, kind: 'route', lat: place.latitude, lon: place.longitude!, title: place.name ?? place.code ?? 'Ort',
        subtitle: `${label}${r.number ? ` · ${r.number}` : ''}`, day: null, order: null, group: 'other',
        ...(r.mode === 'CAR' ? { car: true } : {}),
      });
    }
  }
  return points;
}

export interface ArrivalStops {
  /** Ankunftsort (Flughafen, Bahnhof …) des Tages – nur die erste Ankunft der Reise. */
  arrival: MapPoint | null;
  /** Unterkunft, in der man an diesem Tag ankommt – nur zusammen mit der Ankunft. */
  stay: MapPoint | null;
}

/**
 * Anreise auf der Tageskarte: die früheste Strecke mit Ankunftsort. Ihr Tag bekommt Ankunftsort und Unterkunft als
 * Anfang der Tagesroute. Rückflüge enden zu Hause und zählen deshalb nicht, weil sie nie die früheste Ankunft sind.
 */
export function arrivalOn(day: string, points: readonly MapPoint[], routes: readonly RouteDto[],
  stays: readonly AccommodationOptionDto[]): ArrivalStops {
  const first = routes
    .filter((r) => valid(r.to.latitude, r.to.longitude))
    .sort((a, b) => a.arrivalAt.localeCompare(b.arrivalAt))[0];
  if (!first || first.arrivalDay !== day) return { arrival: null, stay: null };
  const arrival = points.find((p) => p.key === routePlaceKey(first.to)) ?? null;
  const covering = stays.find((s) => s.status !== 'DISCARDED' && valid(s.latitude, s.longitude) && stayCoversDay(s.stay, day));
  const stay = covering ? points.find((p) => p.key === `s:${covering.id}`) ?? null : null;
  return arrival ? { arrival, stay } : { arrival: null, stay: null };
}

/** Anreise nur als Luftlinie: eine Gehzeit vom Flughafen zur Unterkunft wäre falsch. */
export function arrivalLabel(meters: number): string {
  const km = meters >= 1000 ? `${(meters / 1000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} km` : `${Math.round(meters / 10) * 10} m`;
  return `Anreise · ${km} Luftlinie`;
}

/** Schiffsroute einer Kreuzfahrt: Linie durch die Häfen in Reihenfolge der Tage (für die Gesamtkarte). */
export function cruiseRoutes(stays: readonly AccommodationOptionDto[]): Array<Array<{ lat: number; lon: number }>> {
  return stays.filter((s) => s.status !== 'DISCARDED').map((s) => (s.stay?.portCalls ?? [])
    .filter((c) => c.placeName && valid(portPoint(c).latitude, portPoint(c).longitude))
    .sort((a, b) => a.date.localeCompare(b.date))
    .map((c) => ({ lat: portPoint(c).latitude as number, lon: portPoint(c).longitude as number })))
    .filter((line) => line.length > 1);
}

/** Lesbarer Name (z. B. Umschrift eines japanischen Namens) und Originalname, falls verschieden. */
function names(item: { name: string; readableName?: string | null }): { title: string; original: string | null } {
  return item.readableName && item.readableName !== item.name
    ? { title: item.readableName, original: item.name }
    : { title: item.name, original: null };
}

/** Ideen ohne die Orte, die schon im Plan stehen (gleicher Name, wenige Meter auseinander). Übernommene Ideen heißen
 * „lesbar (Original)“, deshalb zählen alle drei Schreibweisen. */
export function ideaPoints(sights: readonly SightItemDto[], restaurants: readonly RestaurantItemDto[],
  planned: readonly MapPoint[]): MapPoint[] {
  const taken = (lat: number, lon: number, item: { name: string; readableName?: string | null }) => {
    const n = names(item);
    const titles = [item.name, n.title, n.original ? `${n.title} (${n.original})` : null];
    return planned.some((p) => p.kind === 'activity' && (distanceM(p, { lat, lon }) < 40 || titles.includes(p.title)));
  };
  const out: MapPoint[] = [];
  for (const s of sights) {
    if (taken(s.latitude, s.longitude, s)) continue;
    const n = names(s);
    out.push({ key: `i:${s.id}`, kind: 'idea', lat: s.latitude, lon: s.longitude, title: n.title,
      subtitle: [n.original, s.categoryLabel].filter(Boolean).join(' · '),
      day: null, order: null, group: 'see', idea: { source: 'sight', sight: s } });
  }
  for (const r of restaurants) {
    if (taken(r.latitude, r.longitude, r)) continue;
    const n = names(r);
    out.push({ key: `i:${r.id}`, kind: 'idea', lat: r.latitude, lon: r.longitude, title: n.title,
      subtitle: [n.original, r.kindLabel, r.cuisineLabel].filter(Boolean).join(' · '), day: null, order: null, group: 'food',
      idea: { source: 'restaurant', restaurant: r } });
  }
  return out;
}

/** Luftlinie in Metern (Haversine). */
export function distanceM(a: { lat: number; lon: number }, b: { lat: number; lon: number }): number {
  const R = 6371000;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(b.lat - a.lat);
  const dLon = toRad(b.lon - a.lon);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(h));
}

/** Grobe Gehzeit: Straßen sind ~30 % länger als die Luftlinie, 4,5 km/h. */
export const walkMinutes = (meters: number) => Math.max(1, Math.round((meters * 1.3) / 75));

export function legLabel(meters: number): string {
  const km = meters >= 1000 ? `${(meters / 1000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} km` : `${Math.round(meters / 10) * 10} m`;
  return meters > 3000 ? `${km} Luftlinie` : `${km} · ca. ${walkMinutes(meters)} Min. zu Fuß`;
}

/** Ab hier lohnt ein Hinweis „langer Weg“. */
export const LONG_LEG_M = 2500;

/**
 * Kürzere Reihenfolge für die Ideen eines Tages (ohne Uhrzeit), Start beim letzten festen Termin bzw. der Unterkunft:
 * nächster Nachbar, danach 2-opt. Für eine Handvoll Stopps genau genug und berechenbar.
 */
export function shorterOrder<T extends { lat: number; lon: number }>(start: { lat: number; lon: number } | null, stops: readonly T[]): T[] {
  if (stops.length < 3) return [...stops];
  const rest = [...stops];
  const order: T[] = [];
  let here: { lat: number; lon: number } = start ?? rest[0];
  while (rest.length) {
    let best = 0;
    for (let i = 1; i < rest.length; i++) if (distanceM(here, rest[i]) < distanceM(here, rest[best])) best = i;
    const next = rest.splice(best, 1)[0];
    order.push(next);
    here = next;
  }
  const length = (o: readonly T[]) => o.reduce((sum, p, i) => sum + (i === 0 ? (start ? distanceM(start, p) : 0) : distanceM(o[i - 1], p)), 0);
  let improved = true;
  while (improved) {
    improved = false;
    for (let i = 0; i < order.length - 1; i++) {
      for (let j = i + 1; j < order.length; j++) {
        const next = [...order.slice(0, i), ...order.slice(i, j + 1).reverse(), ...order.slice(j + 1)];
        if (length(next) + 1 < length(order)) {
          order.splice(0, order.length, ...next);
          improved = true;
        }
      }
    }
  }
  return order;
}

export function totalM(stops: readonly { lat: number; lon: number }[]): number {
  return stops.reduce((s, p, i) => (i === 0 ? 0 : s + distanceM(stops[i - 1], p)), 0);
}

/** Route in Google Maps (zu Fuß), höchstens 9 Zwischenstopps – so viele nimmt der Link. */
export function googleMapsUrl(stops: readonly { lat: number; lon: number }[]): string | null {
  if (stops.length < 2) return null;
  const c = (p: { lat: number; lon: number }) => `${p.lat.toFixed(6)},${p.lon.toFixed(6)}`;
  const params = new URLSearchParams({ api: '1', origin: c(stops[0]), destination: c(stops[stops.length - 1]), travelmode: 'walking' });
  const between = stops.slice(1, -1).slice(0, 9);
  if (between.length) params.set('waypoints', between.map(c).join('|'));
  return `https://www.google.com/maps/dir/?${params}`;
}

/** Eine Aktivität mit neuem Tag – alle anderen Angaben bleiben. */
export function movedActivity(a: ActivityDto, date: string): ActivityInput {
  return {
    date, startTime: a.startTime, title: a.title, category: a.category, placeName: a.placeName, latitude: a.latitude,
    longitude: a.longitude, amount: a.amount, currency: a.currency, exchangeRate: a.exchangeRate,
    bookingStatus: a.bookingStatus, link: a.link, notes: a.notes,
  };
}

/** Ausschnitt, der alle Punkte zeigt; ein einzelner Punkt bekommt etwas Rand. */
export function bounds(points: readonly { lat: number; lon: number }[]): [[number, number], [number, number]] | null {
  if (!points.length) return null;
  let [w, s, e, n] = [180, 90, -180, -90];
  for (const p of points) {
    w = Math.min(w, p.lon); e = Math.max(e, p.lon); s = Math.min(s, p.lat); n = Math.max(n, p.lat);
  }
  const pad = 0.005;
  return [[w - pad, s - pad], [e + pad, n + pad]];
}

/**
 * Start der Tagesroute: der Hafen des Tages, wenn das Schiff dort liegt – außer vorn steht schon ein Ankunftsort
 * (Flughafen, Bahnhof). Auf Seetagen gibt es keinen Hafen, also auch keinen Start.
 */
export function routeWithPortStart(dayStops: readonly MapPoint[], port: MapPoint | null): MapPoint[] {
  if (!port || dayStops[0]?.kind === 'route') return [...dayStops];
  return [port, ...dayStops];
}

/** Ist der erste Punkt der Tagesroute ein Hafen als Start? */
export const hasPortStart = (stops: readonly MapPoint[]) => stops[0]?.kind === 'port';

/**
 * Anzeige je Position der Tagesroute: der Hafen als Start heißt „Start“ und zählt nicht; die Stopps danach zählen
 * ab 1 wie bisher.
 */
export function stopLabel(stops: readonly MapPoint[], index: number): string {
  if (!hasPortStart(stops)) return String(index + 1);
  return index === 0 ? 'Start' : String(index);
}

/**
 * Autofahrten (Mietwagen und eigenes Auto) mit Koordinaten an beiden Enden, für die Karte. Mit Tag: nur dieser Tag.
 * `road`: Straßenverlauf (#78); sonst die Luftlinie zwischen den Enden.
 */
export function carLines(routes: readonly RouteDto[], day: string | null, driving: ReadonlyMap<string, DrivingRouteDto> = new Map()):
  Array<{ road: boolean; line: Array<{ lat: number; lon: number }> }> {
  return routes
    .filter((r) => r.mode === 'CAR' && (day == null || r.departureDay === day)
      && valid(r.from.latitude, r.from.longitude) && valid(r.to.latitude, r.to.longitude))
    .map((r) => {
      const found = driving.get(r.id);
      return found && found.source !== 'LINE' ? { road: true, line: found.line } : { road: false, line: [
        { lat: r.from.latitude as number, lon: r.from.longitude as number },
        { lat: r.to.latitude as number, lon: r.to.longitude as number },
      ] };
    });
}

/** Tourlinien: Start, Stopps und Endpunkt je Tour in Reihenfolge; nur Touren des Tages, sonst alle. */
export function tourLines(activities: readonly ActivityDto[], day: string | null): Array<Array<{ lat: number; lon: number }>> {
  return activities
    .filter((a) => a.tour && (day == null || a.date === day))
    .map((a) => {
      const t = a.tour!;
      return [
        ...(valid(a.latitude, a.longitude) ? [{ lat: a.latitude as number, lon: a.longitude as number }] : []),
        ...t.stops.filter((s) => valid(s.latitude, s.longitude)).map((s) => ({ lat: s.latitude as number, lon: s.longitude as number })),
        ...(t.endPlaceName && valid(t.endLatitude, t.endLongitude) ? [{ lat: t.endLatitude as number, lon: t.endLongitude as number }] : []),
      ];
    })
    .filter((line) => line.length > 1);
}
