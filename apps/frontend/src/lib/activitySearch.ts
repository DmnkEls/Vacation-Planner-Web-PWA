import type { FetchJson } from './weather';
import { rankByDistance } from './nearby';
import type { ActivityCategory } from '../api/client';

// Aktivität mit Vorschlägen: Tippen sucht Sehenswürdigkeiten, Restaurants, Ausflugsziele … aus OpenStreetMap über
// Photon (komoot), kostenlos und ohne Schlüssel. Ein Treffer füllt Titel, Kategorie, Adresse und Koordinaten vor.

export interface ActivityHit {
  id: string;
  name: string;
  /** Art auf Deutsch, z. B. „Museum“. */
  kind: string;
  /** Vorschlag für die Kategorie der Aktivität. */
  category: ActivityCategory;
  /** Straße, Hausnummer, Postleitzahl und Ort – so weit bekannt. */
  address: string;
  /** Ort, z. B. „Lissabon, Portugal“. */
  place: string;
  latitude: number;
  longitude: number;
}

/** OSM-Tags (key:value) mit deutscher Art und passender Kategorie. */
export const ACTIVITY_KINDS: Record<string, { label: string; category: ActivityCategory }> = {
  'tourism:attraction': { label: 'Sehenswürdigkeit', category: 'SIGHTSEEING' },
  'tourism:museum': { label: 'Museum', category: 'CULTURE' },
  'tourism:gallery': { label: 'Galerie', category: 'CULTURE' },
  'tourism:viewpoint': { label: 'Aussichtspunkt', category: 'NATURE' },
  'tourism:zoo': { label: 'Zoo', category: 'SIGHTSEEING' },
  'tourism:aquarium': { label: 'Aquarium', category: 'SIGHTSEEING' },
  'tourism:theme_park': { label: 'Freizeitpark', category: 'EXCURSION' },
  'historic:castle': { label: 'Burg', category: 'CULTURE' },
  'historic:monument': { label: 'Denkmal', category: 'CULTURE' },
  'amenity:restaurant': { label: 'Restaurant', category: 'FOOD' },
  'amenity:cafe': { label: 'Café', category: 'FOOD' },
  'amenity:marketplace': { label: 'Markt', category: 'SIGHTSEEING' },
  'leisure:park': { label: 'Park', category: 'NATURE' },
  'leisure:beach_resort': { label: 'Strand', category: 'NATURE' },
  'natural:beach': { label: 'Strand', category: 'NATURE' },
  'natural:peak': { label: 'Gipfel', category: 'NATURE' },
  'leisure:water_park': { label: 'Erlebnisbad', category: 'SPORT' },
};

interface PhotonFeature {
  geometry?: { coordinates?: [number, number] };
  properties?: {
    osm_type?: string; osm_id?: number; osm_key?: string; osm_value?: string;
    name?: string; street?: string; housenumber?: string; postcode?: string; city?: string; town?: string;
    village?: string; district?: string; state?: string; country?: string; countrycode?: string;
  };
}

const round = (n: number) => Math.round(n * 1_000_000) / 1_000_000;

/** URL der Suche; mit `near` bevorzugt Photon Treffer in der Nähe (z. B. das Reiseziel). */
export function activitySearchUrl(query: string, near?: { latitude: number; longitude: number } | null): string {
  const params = new URLSearchParams({ q: query.trim(), limit: '8', lang: 'de' });
  for (const tag of Object.keys(ACTIVITY_KINDS)) params.append('osm_tag', tag);
  if (near) {
    params.set('lat', String(near.latitude));
    params.set('lon', String(near.longitude));
  }
  return `https://photon.komoot.io/api/?${params.toString()}`;
}

/** Wandelt die Antwort von Photon um; Einträge ohne Namen, Koordinaten oder bekannte Art fallen weg. */
export function parseActivityHits(data: unknown): ActivityHit[] {
  const features = (data as { features?: PhotonFeature[] } | null)?.features ?? [];
  const out: ActivityHit[] = [];
  const seen = new Set<string>();
  for (const f of features) {
    const p = f.properties ?? {};
    const c = f.geometry?.coordinates;
    const kind = p.osm_key && p.osm_value ? ACTIVITY_KINDS[`${p.osm_key}:${p.osm_value}`] : undefined;
    if (!p.name || !c || c.length < 2 || !kind) continue;
    const id = `${(p.osm_type ?? '?').slice(0, 1).toUpperCase()}${p.osm_id ?? ''}`;
    if (seen.has(id)) continue;
    seen.add(id);
    const town = p.city ?? p.town ?? p.village ?? p.district ?? '';
    const street = [p.street, p.housenumber].filter(Boolean).join(' ');
    const postTown = [p.postcode, town].filter(Boolean).join(' ');
    out.push({
      id,
      name: p.name.trim(),
      kind: kind.label,
      category: kind.category,
      address: [street, postTown, p.country].filter(Boolean).join(', '),
      place: [town || p.state, p.country].filter(Boolean).join(', '),
      latitude: round(c[1]),
      longitude: round(c[0]),
    });
  }
  return out;
}

export async function searchActivities(
  query: string, fetchJson: FetchJson, near?: { latitude: number; longitude: number } | null,
): Promise<ActivityHit[]> {
  if (query.trim().length < 3) return [];
  return rankByDistance(parseActivityHits(await fetchJson(activitySearchUrl(query, near))), near);
}
