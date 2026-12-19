// Tab „Welt“: besuchte Länder auf der Weltkarte und eine Bucketlist daraus. Alles lokal, ohne externen Dienst:
// Länder kommen aus world-atlas (110 m, gemeinfrei), die Empfehlungen aus der Liste unten.
import type { TripDto } from '../api/client';

/** Ein Land als Ring-Liste in [Länge, Breite]-Paaren; Mehrfachpolygone als eigene Polygone. */
export interface Country { name: string; polygons: number[][][][] }

/** Eine Reise zählt als besucht, sobald sie begonnen hat und nicht nur als Idee oder Reservierung steht. */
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

/** Liegt der Punkt im Land? (Äußerer Ring; Löcher werden ignoriert, für Reiseziele genügt das.) */
export function countryAt(countries: readonly Country[], lat: number, lon: number): string | null {
  for (const c of countries) {
    for (const poly of c.polygons) {
      if (poly[0] && insideRing(lon, lat, poly[0])) return c.name;
    }
  }
  return null;
}

/** Besuchte Länder aus den Reisen mit Koordinaten, die schon begonnen haben. */
export function visitedCountries(trips: readonly TripDto[], today: string, countries: readonly Country[]): Set<string> {
  const out = new Set<string>();
  for (const t of trips) {
    if (!COUNTED.has(t.status) || !t.startDate || t.startDate > today) continue;
    if (t.latitude == null || t.longitude == null) continue;
    const name = countryAt(countries, t.latitude, t.longitude);
    if (name) out.add(name);
  }
  return out;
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
export function countryTrips(trips: readonly TripDto[], today: string, countries: readonly Country[]): Map<string, CountryTrips> {
  const out = new Map<string, CountryTrips>();
  for (const t of trips) {
    if (!t.startDate || t.latitude == null || t.longitude == null) continue;
    const past = t.startDate <= today;
    if (past ? !COUNTED.has(t.status) : !PLANNED.has(t.status)) continue;
    const name = countryAt(countries, t.latitude, t.longitude);
    if (!name) continue;
    const entry = out.get(name) ?? { state: 'planned', been: [], planned: [] };
    (past ? entry.been : entry.planned).push(t);
    entry.state = entry.been.length ? 'been' : 'planned';
    out.set(name, entry);
  }
  for (const e of out.values()) {
    e.been.sort((a, b) => (b.startDate ?? '').localeCompare(a.startDate ?? ''));
    e.planned.sort((a, b) => (a.startDate ?? '').localeCompare(b.startDate ?? ''));
  }
  return out;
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
