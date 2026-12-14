import type { Place, FetchJson } from './weather';
import { rankByDistance, type Located } from './nearby';

// Hafensuche für den Hafenplan einer Kreuzfahrt: nur Häfen, Fähr- und Kreuzfahrtterminals, keine Städte.
// Photon (komoot, OpenStreetMap), kostenlos, ohne Schlüssel.

const PORT_TAGS = ['harbour:yes', 'landuse:harbour', 'industrial:port', 'amenity:ferry_terminal', 'leisure:marina', 'man_made:pier'];
const PORT_KEYS = new Set(['harbour', 'landuse', 'industrial', 'amenity', 'leisure', 'man_made']);

interface PhotonFeature {
  geometry?: { coordinates?: [number, number] };
  properties?: { name?: string; osm_key?: string; osm_value?: string; city?: string; town?: string; country?: string; state?: string };
}

const round = (n: number) => Math.round(n * 10_000) / 10_000;

export function portSearchUrl(query: string, near?: Located | null): string {
  const params = new URLSearchParams({ q: query.trim(), limit: '8', lang: 'de' });
  for (const tag of PORT_TAGS) params.append('osm_tag', tag);
  if (near) {
    params.set('lat', String(near.latitude));
    params.set('lon', String(near.longitude));
  }
  return `https://photon.komoot.io/api/?${params.toString()}`;
}

/** Nur Treffer, die wirklich ein Hafen oder Terminal sind (kein Ort, keine Straße). */
export function parsePortHits(data: unknown): Place[] {
  const features = (data as { features?: PhotonFeature[] } | null)?.features ?? [];
  const out: Place[] = [];
  for (const f of features) {
    const p = f.properties ?? {};
    const c = f.geometry?.coordinates;
    if (!p.name || !c || c.length < 2 || !p.osm_key || !PORT_KEYS.has(p.osm_key)) continue;
    const where = [p.city ?? p.town ?? p.state, p.country].filter(Boolean).join(', ');
    out.push({ label: where ? `${p.name.trim()}, ${where}` : p.name.trim(), latitude: round(c[1]), longitude: round(c[0]) });
  }
  return out;
}

/** Häfen, nächster zum Ort des Tages zuerst (Vorheriger Hafen bzw. Unterkunft). */
export async function searchPorts(query: string, fetchJson: FetchJson, near?: Located | null): Promise<Place[]> {
  if (query.trim().length < 3) return [];
  const hits = parsePortHits(await fetchJson(portSearchUrl(query, near)));
  return rankByDistance(hits, near);
}
