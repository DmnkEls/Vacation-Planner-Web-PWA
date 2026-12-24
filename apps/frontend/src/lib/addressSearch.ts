// Adresssuche für „Meine Adresse“: Straße, Hausnummer und Ort beim Tippen, zur Not nur der Ort.
// Photon (komoot, Daten von OpenStreetMap), kostenlos und ohne Schlüssel. Der Dienst bremst bei zu vielen Anfragen
// (503), deshalb fragt die Seite erst nach einer Tipp-Pause (HomeAddressView.vue).
import type { FetchJson, Place } from './weather';

export interface AddressHit extends Place {
  /** Erste Zeile: „Burgplatz 19“, „Burgplatz“ oder „Duisburg“ */
  line: string;
  /** Zweite Zeile: „47051 Duisburg“, außerhalb Deutschlands mit Land */
  area: string;
  kind: 'house' | 'street' | 'place';
}

interface PhotonFeature {
  geometry?: { coordinates?: [number, number] };
  properties?: {
    type?: string; name?: string; street?: string; housenumber?: string; postcode?: string;
    district?: string; city?: string; county?: string; state?: string; country?: string; countrycode?: string;
  };
}

export const MIN_QUERY = 3;
export const MAX_HITS = 5;

const round = (n: number) => Math.round(n * 10_000) / 10_000;
const compact = (s: string) => s.toLowerCase().replace(/\s+/g, '');
/** Zahl mit höchstens vier Stellen: könnte eine Hausnummer sein, eine deutsche Postleitzahl nicht */
const hasHouseNumber = (query: string) => /(?<!\d)\d{1,4}(?!\d)/.test(query);
/** Zahlen in der Eingabe: „Burgplatz 19 a, 47051“ → 19a, 19, 47051 */
const numbersIn = (query: string) => new Set([...query.matchAll(/\d+(?:\s?[a-z](?![a-zäöüß]))?/gi)].flatMap(([n]) => [compact(n), n.match(/\d+/)![0]]));

export function addressSearchUrl(query: string): string {
  // Mitte von Deutschland mit großem Umkreis: Gleichnamige Straßen im Ausland stehen dann weiter hinten.
  const params = new URLSearchParams({ q: query.trim(), lang: 'de', limit: '15', lat: '51.2', lon: '10.4', zoom: '5' });
  // Ohne Hausnummer hießen Treffer der Art „house“ nur zufällig so (Haltestellen, Geschäfte)
  for (const layer of hasHouseNumber(query) ? ['house', 'street', 'city'] : ['street', 'city', 'district']) params.append('layer', layer);
  return `https://photon.komoot.io/api/?${params.toString()}`;
}

/** Treffer in der Reihenfolge des Dienstes, jede Adresse einmal; Gebäude nur mit der eingetippten Hausnummer. */
export function parseAddressHits(data: unknown, query: string): AddressHit[] {
  const features = (data as { features?: PhotonFeature[] } | null)?.features ?? [];
  const numbers = numbersIn(query);
  const seen = new Set<string>();
  const out: AddressHit[] = [];
  for (const f of features) {
    const p = f.properties ?? {};
    const c = f.geometry?.coordinates;
    if (!c || c.length < 2) continue;
    const kind = p.type === 'house' || p.type === 'street' ? p.type : 'place';
    const street = kind === 'house' ? p.street ?? p.district ?? p.city : p.name;
    if (!street || (kind === 'house' && (!p.housenumber || !numbers.has(compact(p.housenumber))))) continue;
    const line = kind === 'house' ? `${street} ${p.housenumber}` : street;
    const town = p.city ?? p.district ?? p.county ?? p.state;
    const country = p.countrycode === 'DE' && kind !== 'place' ? null : p.country;
    const area = [[kind === 'place' ? null : p.postcode, town === line ? null : town].filter(Boolean).join(' '), country].filter(Boolean).join(', ');
    const label = [line, area].filter(Boolean).join(', ');
    if (seen.has(label)) continue;
    seen.add(label);
    out.push({ label, line, area, kind, latitude: round(c[1]), longitude: round(c[0]) });
  }
  return out.slice(0, MAX_HITS);
}

export async function searchAddresses(query: string, fetchJson: FetchJson): Promise<AddressHit[]> {
  if (query.trim().length < MIN_QUERY) return [];
  const ask = async (q: string) => parseAddressHits(await fetchJson(addressSearchUrl(q)), q);
  const hits = await ask(query);
  // „47051 Duisburg“ oder eine falsche Postleitzahl findet der Dienst nicht: dann ohne sie
  const withoutPostcode = query.replace(/(?<!\d)\d{5}(?!\d)/g, ' ').replace(/\s+/g, ' ').trim();
  return hits.length || withoutPostcode.length < MIN_QUERY || withoutPostcode === query.trim().replace(/\s+/g, ' ') ? hits : ask(withoutPostcode);
}

/** Hinweis am Treffer, wenn er ungenauer ist als eine Hausadresse */
export function hitNote(hit: AddressHit, query: string): string | null {
  if (hit.kind === 'place') return 'nur Ort';
  return hit.kind === 'street' && hasHouseNumber(query) ? 'ohne Hausnummer' : null;
}
