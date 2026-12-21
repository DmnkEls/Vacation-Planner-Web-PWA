// Tab „Welt“: besuchte Länder auf der Weltkarte und eine Bucketlist daraus. Alles lokal, ohne externen Dienst:
// Länder kommen aus world-atlas (50 m, gemeinfrei), die Empfehlungen aus der Liste unten.
import type { AccommodationOptionDto, PortCallDto, RouteDto, TripDto } from '../api/client';

/** Ein Land als Ring-Liste in [Länge, Breite]-Paaren; Mehrfachpolygone als eigene Polygone. */
export interface Country { name: string; polygons: number[][][][] }

/** Zeitraum steht fest (reserviert, geplant, gebucht, archiviert): die Reise findet statt, sobald sie begonnen hat. */
const COUNTED = new Set(['RESERVED', 'PLANNED', 'BOOKED', 'ARCHIVED']);

function insideRing(lon: number, lat: number, ring: number[][]): boolean {
  let inside = false;
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [xi, yi] = ring[i];
    const [xj, yj] = ring[j];
    if (yi > lat !== yj > lat && lon < ((xj - xi) * (lat - yi)) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
}

/**
 * Ring ohne Sprung an der Datumsgrenze: Längen laufen stetig weiter (z. B. 181° statt −179°).
 * Sonst verbindet der Globus +180° und −180° quer über den Pol und füllt die Fläche um ihn (Russland, Fidschi).
 */
export function unwrapRing(ring: readonly number[][]): number[][] {
  let shift = 0;
  return ring.map(([lon, lat], i) => {
    if (i > 0) {
      const prev = ring[i - 1][0];
      if (lon - prev > 180) shift -= 360;
      else if (prev - lon > 180) shift += 360;
    }
    return [lon + shift, lat];
  });
}

/** Höchstens so weit (in Grad, ca. 30 km) darf ein Punkt vor der Küste vom Land entfernt liegen. */
const COAST_TOLERANCE = 0.3;

/**
 * Liegt der Punkt im Land? Zuerst exakt im äußeren Ring; wenn er knapp daneben liegt (Küste, Hafen,
 * Stadt am Fluss), zählt das nächste Land innerhalb von ca. 30 km.
 */
export function countryAt(countries: readonly Country[], lat: number, lon: number): string | null {
  return locate(countries, lat, lon)?.name ?? null;
}

/** Fläche (Land oder Region) zu einem Punkt: exakt im Ring, sonst die nächste innerhalb der Küstentoleranz. */
export function locate<T extends { polygons: number[][][][] }>(items: readonly T[], lat: number, lon: number): T | null {
  for (const c of items) {
    for (const poly of c.polygons) {
      if (poly[0] && insideRing(lon, lat, poly[0])) return c;
    }
  }
  let best: T | null = null;
  let bestDist = COAST_TOLERANCE;
  const scale = Math.cos((lat * Math.PI) / 180);
  for (const c of items) {
    for (const poly of c.polygons) {
      for (const ring of poly) {
        for (let i = 1; i < ring.length; i++) {
          const d = segmentDistance(lon, lat, ring[i - 1], ring[i], scale);
          if (d < bestDist) {
            bestDist = d;
            best = c;
          }
        }
      }
    }
  }
  return best;
}

/** Abstand eines Punktes zu einer Strecke, in Grad; Längen werden mit cos(Breite) gestreckt. */
function segmentDistance(lon: number, lat: number, a: number[], b: number[], scale: number): number {
  const ax = a[0] * scale, ay = a[1];
  const bx = b[0] * scale, by = b[1];
  const px = lon * scale, py = lat;
  const dx = bx - ax, dy = by - ay;
  const len2 = dx * dx + dy * dy;
  const t = len2 === 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
  return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
}

/**
 * Inseln, die auf der Karte eigene Flächen sind statt Teil des Landes (Mittelpunkt in Grad). Ein Polygon
 * des Landes zählt als diese Insel, wenn die Mitte seines Rahmens höchstens 0,5° davon entfernt liegt.
 * Alle übrigen Polygone bleiben beim Land. Erweiterbar: neue Einträge brauchen nur Name und Mitte.
 */
export const ISLANDS: { name: string; country: string; lon: number; lat: number }[] = [
  { name: 'Lanzarote', country: 'Spain', lon: -13.64, lat: 29.05 },
  { name: 'Fuerteventura', country: 'Spain', lon: -14.16, lat: 28.4 },
  { name: 'Gran Canaria', country: 'Spain', lon: -15.6, lat: 27.96 },
  { name: 'Teneriffa', country: 'Spain', lon: -16.51, lat: 28.3 },
  { name: 'La Gomera', country: 'Spain', lon: -17.22, lat: 28.11 },
  { name: 'La Palma', country: 'Spain', lon: -17.86, lat: 28.67 },
  { name: 'El Hierro', country: 'Spain', lon: -18.03, lat: 27.75 },
  { name: 'Mallorca', country: 'Spain', lon: 2.92, lat: 39.63 },
  { name: 'Menorca', country: 'Spain', lon: 4.08, lat: 39.95 },
  { name: 'Ibiza', country: 'Spain', lon: 1.42, lat: 38.99 },
  { name: 'Formentera', country: 'Spain', lon: 1.5, lat: 38.71 },
  { name: 'Madeira', country: 'Portugal', lon: -16.96, lat: 32.76 },
  { name: 'São Miguel', country: 'Portugal', lon: -25.51, lat: 37.81 },
  { name: 'Santa Maria', country: 'Portugal', lon: -25.11, lat: 36.98 },
  { name: 'Terceira', country: 'Portugal', lon: -27.21, lat: 38.71 },
  { name: 'São Jorge', country: 'Portugal', lon: -28.04, lat: 38.64 },
  { name: 'Pico', country: 'Portugal', lon: -28.3, lat: 38.47 },
  { name: 'Faial', country: 'Portugal', lon: -28.72, lat: 38.58 },
  { name: 'Flores', country: 'Portugal', lon: -31.21, lat: 39.44 },
  { name: 'Sizilien', country: 'Italy', lon: 14.1, lat: 37.6 },
  { name: 'Sardinien', country: 'Italy', lon: 9.0, lat: 40.1 },
  { name: 'Korsika', country: 'France', lon: 9.1, lat: 42.15 },
  { name: 'Kreta', country: 'Greece', lon: 24.9, lat: 35.25 },
];

/** Fläche auf der Karte: das Festland eines Landes (Schlüssel = Ländername) oder eine eigene Insel. */
export interface Region {
  key: string;
  country: string;
  /** Inselname; null für das Land selbst. */
  label: string | null;
  polygons: number[][][][];
}

function center(poly: number[][][]): [number, number] {
  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  for (const [x, y] of poly[0] ?? []) {
    minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
  }
  return [(minX + maxX) / 2, (minY + maxY) / 2];
}

/** Länder in Regionen aufteilen: bekannte Inseln eigen, der Rest bleibt beim Land. */
export function splitRegions(countries: readonly Country[]): Region[] {
  const out = new Map<string, Region>();
  for (const c of countries) {
    const islands = ISLANDS.filter((i) => i.country === c.name);
    for (const poly of c.polygons) {
      const [x, y] = center(poly);
      // Nächste Insel, nicht die erste in Reichweite: Ibiza/Formentera und Pico/Faial liegen dicht beieinander
      const island = islands
        .map((i) => ({ i, d: Math.hypot(i.lon - x, i.lat - y) }))
        .filter((c) => c.d <= 0.5)
        .sort((a, b) => a.d - b.d)[0]?.i;
      const key = island ? `${c.name}|${island.name}` : c.name;
      const r = out.get(key) ?? { key, country: c.name, label: island?.name ?? null, polygons: [] };
      r.polygons.push(poly);
      out.set(key, r);
    }
  }
  return [...out.values()];
}

/** Ort einer Reise mit dem Tag, an dem man dort ist. */
interface Place { lat: number; lon: number; day: string }

/** Ein Halt einer Reise mit dem Tag, an dem man dort ist: Strecken-Endpunkt oder Hafen einer Kreuzfahrt. */
export interface Stop { latitude: number | null; longitude: number | null; day: string }

/** Start und Ziel jeder Strecke, am Abfahrts- bzw. Ankunftstag. */
export function routeStops(routes: readonly RouteDto[]): Stop[] {
  return routes.flatMap((r) => [
    { latitude: r.from.latitude, longitude: r.from.longitude, day: r.departureDay },
    { latitude: r.to.latitude, longitude: r.to.longitude, day: r.arrivalDay },
  ]);
}

/**
 * Koordinaten eines Hafens: die des Hafenplans, sonst die Mitte der Insel, deren Name im Hafennamen steht
 * („Santa Cruz de La Palma“ → La Palma). Ohne beides bleibt der Hafen ohne Ort.
 */
export function portPoint(c: PortCallDto): { latitude: number | null; longitude: number | null } {
  if (c.latitude != null && c.longitude != null) return { latitude: c.latitude, longitude: c.longitude };
  const name = (c.placeName ?? '').toLowerCase();
  const island = name ? ISLANDS.find((i) => name.includes(i.name.toLowerCase())) : undefined;
  return island ? { latitude: island.lat, longitude: island.lon } : { latitude: null, longitude: null };
}

/** Häfen aus dem Hafenplan der Unterkünfte (ohne verworfene); jeder Hafen zählt an seinem Tag. */
export function portStops(options: readonly AccommodationOptionDto[]): Stop[] {
  return options
    .filter((o) => o.status !== 'DISCARDED')
    .flatMap((o) => (o.stay?.portCalls ?? []).map((c) => ({ ...portPoint(c), day: c.date })));
}

/** Orte einer Reise: das Ziel ab Reisebeginn, dazu die Halte (Strecken und Häfen) mit Koordinaten. */
export function tripPlaces(trip: TripDto, stops: readonly Stop[] = []): Place[] {
  const out: Place[] = [];
  if (trip.startDate && trip.latitude != null && trip.longitude != null) {
    out.push({ lat: trip.latitude, lon: trip.longitude, day: trip.startDate });
  }
  for (const s of stops) {
    if (s.latitude != null && s.longitude != null) out.push({ lat: s.latitude, lon: s.longitude, day: s.day });
  }
  return out;
}

/**
 * Reisen je Fläche (Schlüssel aus `keyOf`), getrennt nach bereist und geplant. Ein Ort zählt als bereist,
 * sobald sein Tag erreicht ist; eine Reise steht je Fläche nur einmal da, bereist schlägt geplant.
 */
export function tripsBy(
  trips: readonly TripDto[], today: string, keyOf: (lat: number, lon: number) => string | null,
  routes: ReadonlyMap<string, readonly Stop[]> = new Map(),
): Map<string, CountryTrips> {
  const been = new Map<string, Map<string, TripDto>>();
  const planned = new Map<string, Map<string, TripDto>>();
  for (const t of trips) {
    for (const p of tripPlaces(t, routes.get(t.id))) {
      const past = p.day <= today;
      if (past ? !COUNTED.has(t.status) : !PLANNED.has(t.status)) continue;
      const key = keyOf(p.lat, p.lon);
      if (!key) continue;
      const target = past ? been : planned;
      if (!target.has(key)) target.set(key, new Map());
      target.get(key)!.set(t.id, t);
    }
  }
  const out = new Map<string, CountryTrips>();
  for (const key of new Set([...been.keys(), ...planned.keys()])) {
    const b = [...(been.get(key)?.values() ?? [])].sort((x, y) => (y.startDate ?? '').localeCompare(x.startDate ?? ''));
    const p = [...(planned.get(key)?.values() ?? [])].filter((t) => !b.includes(t))
      .sort((x, y) => (x.startDate ?? '').localeCompare(y.startDate ?? ''));
    out.set(key, { state: b.length ? 'been' : 'planned', been: b, planned: p });
  }
  return out;
}

/** Besuchte Länder aus den Reisen und ihren Strecken, sobald der Tag des Ortes erreicht ist. */
export function visitedCountries(
  trips: readonly TripDto[], today: string, countries: readonly Country[],
  routes: ReadonlyMap<string, readonly Stop[]> = new Map(),
): Set<string> {
  const by = tripsBy(trips, today, (lat, lon) => countryAt(countries, lat, lon), routes);
  return new Set([...by].filter(([, e]) => e.state === 'been').map(([k]) => k));
}

/** Zukünftige Reisen zählen als geplant, sobald sie mehr als eine Idee sind. */
const PLANNED = new Set(['RESERVED', 'PLANNED', 'BOOKED']);

export interface CountryTrips {
  /** Bereist schlägt geplant: Wer schon dort war, sieht das Land in der Farbe für bereist. */
  state: 'been' | 'planned';
  been: TripDto[];
  planned: TripDto[];
}

/** Reisen je Land (englischer Name aus world-atlas), getrennt nach bereist und geplant. */
export function countryTrips(
  trips: readonly TripDto[], today: string, countries: readonly Country[],
  routes: ReadonlyMap<string, readonly Stop[]> = new Map(),
): Map<string, CountryTrips> {
  return tripsBy(trips, today, (lat, lon) => countryAt(countries, lat, lon), routes);
}

/** Reisen je Region (Festland oder Insel), Schlüssel wie in `splitRegions`. */
export function regionTrips(
  trips: readonly TripDto[], today: string, regions: readonly Region[],
  routes: ReadonlyMap<string, readonly Stop[]> = new Map(),
): Map<string, CountryTrips> {
  return tripsBy(trips, today, (lat, lon) => locate(regions, lat, lon)?.key ?? null, routes);
}

export interface Suggestion {
  name: string;
  country: string;
  blurb: string;
  /** Besuchte Länder, die den Vorschlag nahelegen. */
  because: string[];
}

/** Vorschläge: Ziel → Länder, die man besucht haben muss, um es naheliegend zu finden („near“). */
const CATALOG: { name: string; country: string; blurb: string; near: string[] }[] = [
  { name: 'Porto', country: 'Portugal', blurb: 'Städtetrip mit Weinkellern am Douro', near: ['Spain'] },
  { name: 'Azoren, São Miguel', country: 'Portugal', blurb: 'Vulkane und grüne Seen, kürzer als Festlandziele', near: ['Portugal'] },
  { name: 'Teneriffa, Teide', country: 'Spain', blurb: 'Vulkanlandschaft und Aussichtspunkte', near: ['Portugal'] },
  { name: 'La Gomera', country: 'Spain', blurb: 'Ruhige Wanderinseln, Lorbeerwald', near: ['Portugal', 'Spain'] },
  { name: 'Marrakesch', country: 'Morocco', blurb: 'Medina, Gärten, Wüste als Tagesausflug', near: ['Spain', 'Portugal'] },
  { name: 'Kreta', country: 'Greece', blurb: 'Strände, Schluchten, gutes Essen', near: ['Italy'] },
  { name: 'Kroatien, Dalmatien', country: 'Croatia', blurb: 'Küste mit Inseln und Altstädten', near: ['Italy', 'Austria'] },
  { name: 'Kopenhagen', country: 'Denmark', blurb: 'Städtetrip, gut mit Zug erreichbar', near: ['Germany'] },
  { name: 'Island, Ring-Straße', country: 'Iceland', blurb: 'Wasserfälle, Gletscher, Geysire', near: ['Norway', 'United Kingdom'] },
  { name: 'Kyoto', country: 'Japan', blurb: 'Tempel und Gärten, am besten im Frühjahr oder Herbst', near: [] },
  { name: 'Neuseeland, Südinsel', country: 'New Zealand', blurb: 'Berge, Fjorde, lange Autofahrten', near: ['Australia'] },
];

/** Vorschläge für Länder, die noch nicht besucht wurden. Mehr Bezug zu besuchten Ländern steht oben. */
export function suggest(visited: ReadonlySet<string>, limit = 8): Suggestion[] {
  return CATALOG
    .filter((s) => !visited.has(s.country))
    .map((s) => ({ s, because: s.near.filter((n) => visited.has(n)) }))
    .sort((a, b) => b.because.length - a.because.length || a.s.name.localeCompare(b.s.name, 'de'))
    .slice(0, limit)
    .map(({ s, because }) => ({ name: s.name, country: s.country, blurb: s.blurb, because }));
}
