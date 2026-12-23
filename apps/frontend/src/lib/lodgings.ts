import { rankByDistance } from './nearby';
import type { FetchJson } from './weather';

// Unterkunft suchen (#150): Hotels, Pensionen, Ferienwohnungen … aus OpenStreetMap über Photon (komoot), kostenlos
// und ohne Schlüssel. Ein Treffer füllt Name, Adresse, Ort und Koordinaten vor; ohne Treffer bleibt der Freitext.

export interface Lodging {
  /** Stabile Kennung aus OSM, z. B. „N123“. */
  id: string;
  name: string;
  /** Art auf Deutsch, z. B. „Hotel“. */
  kind: string;
  /** Straße und Hausnummer, Postleitzahl und Ort – so weit bekannt. */
  address: string;
  /** Ort für das Formularfeld „Ort“, z. B. „Carvoeiro, Portugal“. */
  place: string;
  latitude: number;
  longitude: number;
  /** Ländercode (ISO 3166-1 Alpha-2) aus Photon, z. B. „PT“; leer, wenn unbekannt. */
  countryCode: string;
}

/** OSM-Werte von tourism=…, die als Unterkunft zählen, mit deutscher Bezeichnung. */
export const LODGING_KINDS: Record<string, string> = {
  hotel: 'Hotel',
  motel: 'Motel',
  guest_house: 'Pension',
  hostel: 'Hostel',
  apartment: 'Ferienwohnung',
  chalet: 'Ferienhaus',
  camp_site: 'Campingplatz',
  caravan_site: 'Wohnmobilstellplatz',
  alpine_hut: 'Hütte',
  wilderness_hut: 'Hütte',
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
export function lodgingSearchUrl(query: string, near?: { latitude: number; longitude: number } | null): string {
  const params = new URLSearchParams({ q: query.trim(), limit: '8', lang: 'de' });
  for (const kind of Object.keys(LODGING_KINDS)) params.append('osm_tag', `tourism:${kind}`);
  if (near) {
    params.set('lat', String(near.latitude));
    params.set('lon', String(near.longitude));
  }
  return `https://photon.komoot.io/api/?${params.toString()}`;
}

/** Wandelt die Antwort von Photon in Treffer um; Einträge ohne Namen, Koordinaten oder Unterkunfts-Art fallen weg. */
export function parseLodgings(data: unknown): Lodging[] {
  const features = (data as { features?: PhotonFeature[] } | null)?.features ?? [];
  const out: Lodging[] = [];
  const seen = new Set<string>();
  for (const f of features) {
    const p = f.properties ?? {};
    const c = f.geometry?.coordinates;
    const kind = p.osm_key === 'tourism' && p.osm_value ? LODGING_KINDS[p.osm_value] : undefined;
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
      kind,
      address: [street, postTown, p.country].filter(Boolean).join(', '),
      place: [town || p.state, p.country].filter(Boolean).join(', '),
      latitude: round(c[1]),
      longitude: round(c[0]),
      countryCode: (p.countrycode ?? '').toUpperCase(),
    });
  }
  return out;
}

export async function searchLodgings(
  query: string, fetchJson: FetchJson, near?: { latitude: number; longitude: number } | null,
): Promise<Lodging[]> {
  if (query.trim().length < 3) return [];
  return rankByDistance(parseLodgings(await fetchJson(lodgingSearchUrl(query, near))), near);
}

// ------------------------------------------------------- Adresse

/** Ein Adress-Treffer für das Feld „Adresse“ einer Unterkunft. */
export interface AddressHit {
  id: string;
  /** Adresse so, wie sie ins Feld kommt, z. B. „Rua do Farol 12, 8400-505 Carvoeiro, Portugal“. */
  address: string;
  /** Ort für das Formularfeld „Ort“. */
  place: string;
  latitude: number;
  longitude: number;
}

/** Bahnhöfe, Haltestellen, Flughäfen und Häfen heißen nach ihrem Namen, nicht nach der Straße davor. */
const isStation = (key?: string, value?: string) =>
  ['railway', 'public_transport', 'aeroway'].includes(key ?? '') || ['ferry_terminal', 'bus_station'].includes(value ?? '');

/** URL der Adresssuche über Photon (Straßen, Hausnummern, Orte); `near` bevorzugt Treffer in der Nähe. */
export function addressSearchUrl(query: string, near?: { latitude: number; longitude: number } | null): string {
  const params = new URLSearchParams({ q: query.trim(), limit: '6', lang: 'de' });
  for (const layer of ['house', 'street', 'locality', 'district', 'city']) params.append('layer', layer);
  if (near) {
    params.set('lat', String(near.latitude));
    params.set('lon', String(near.longitude));
  }
  return `https://photon.komoot.io/api/?${params.toString()}`;
}

export function parseAddresses(data: unknown): AddressHit[] {
  const features = (data as { features?: PhotonFeature[] } | null)?.features ?? [];
  const out: AddressHit[] = [];
  const seen = new Set<string>();
  for (const f of features) {
    const p = f.properties ?? {};
    const c = f.geometry?.coordinates;
    if (!c || c.length < 2) continue;
    const town = p.city ?? p.town ?? p.village ?? p.district ?? '';
    const street = [p.street, p.housenumber].filter(Boolean).join(' ');
    // Orte, Straßen und Haltestellen stehen mit Namen da; bei Häusern zählt die Adresse
    const first = p.name && (!p.street || isStation(p.osm_key, p.osm_value)) ? p.name : street;
    const postTown = [p.postcode, town].filter(Boolean).join(' ');
    const address = [first, postTown, p.country].filter(Boolean).join(', ');
    if (!address || seen.has(address)) continue;
    seen.add(address);
    out.push({
      id: `${(p.osm_type ?? '?').slice(0, 1).toUpperCase()}${p.osm_id ?? out.length}`,
      address,
      // Eine Stadt nennt sich selbst nicht noch einmal als Ort
      place: [town || (p.osm_key === 'place' ? p.name : undefined) || p.state, p.country].filter(Boolean).join(', '),
      latitude: round(c[1]),
      longitude: round(c[0]),
    });
  }
  return out;
}

export async function searchAddresses(
  query: string, fetchJson: FetchJson, near?: { latitude: number; longitude: number } | null,
): Promise<AddressHit[]> {
  if (query.trim().length < 4) return [];
  return rankByDistance(parseAddresses(await fetchJson(addressSearchUrl(query, near))), near);
}
