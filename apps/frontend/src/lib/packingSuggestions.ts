import type { ClimateDto, PackingSuggestionRequest, TripDto } from '../api/client';
import { cleanPlace, parseIsoDate } from './format';

// Packvorschläge (#115): Lage der Reise für den Nachtlauf zusammenstellen und Vorschläge gegen die Liste abgleichen.

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];

/** Klima in einem Satz, z. B. „tagsüber 24 °C, nachts 15 °C, Regen an 3 von 7 Tagen“. */
export function climateText(c: ClimateDto | null): string {
  if (!c) return '';
  const parts: string[] = [];
  if (c.avgMaxC !== null) parts.push(`tagsüber ${Math.round(c.avgMaxC)} °C`);
  if (c.avgMinC !== null) parts.push(`nachts ${Math.round(c.avgMinC)} °C`);
  if (c.rainyDays !== null && c.totalDays) parts.push(`Regen an ${Math.round(c.rainyDays)} von ${c.totalDays} Tagen`);
  return parts.join(', ');
}

/** `null`, wenn Ziel oder Zeitraum fehlen – dann gibt es keine sinnvollen Vorschläge. */
export function packingRequest(
  trip: Pick<TripDto, 'destination' | 'startDate' | 'endDate'>, climate: ClimateDto | null, activities: string[], existing: string[],
): PackingSuggestionRequest | null {
  if (!trip.destination || !trip.startDate || !trip.endDate) return null;
  const start = parseIsoDate(trip.startDate);
  const nights = Math.round((parseIsoDate(trip.endDate).getTime() - start.getTime()) / 86_400_000);
  return {
    destination: cleanPlace(trip.destination),
    month: MONTHS[start.getMonth()],
    nights: nights > 0 ? nights : null,
    climate: climateText(climate),
    activities: [...new Set(activities.map((a) => a.trim()).filter(Boolean))].sort().slice(0, 20),
    existing: existing.map((e) => e.trim()).filter(Boolean),
  };
}

/** Begriffe, die dasselbe meinen, auch wenn sie anders heißen (Reiseapotheke = Medizinische Notfallausrüstung). */
const CONCEPTS: Array<[string, RegExp]> = [
  // Nur ganze Begriffe (^…$), sonst fallen Dinge mit gleichem Wortteil zusammen: „Impfausweis“ ≠ „Reisepass“,
  // „Ladegerät Kamera“ ≠ „Ladekabel“, „Regenschirm“ ≠ „Regenjacke“. „Notfall“ allein sagt nichts über Medizin.
  ['medizin', /apotheke|medikament|medizin|ersthilfe|erstehilfe|pflaster|verbandk/],
  ['sonnenschutz', /sonnencreme|sonnenmilch|sonnenschutz|sonnenblocker|sonnenspray/],
  ['ladegeraet', /^(ladekabel|ladegerät|ladegerat|ladegeraet|netzteil|ladeadapter)$/],
  ['stromadapter', /reiseadapter|reisestecker|steckdosenadapter|stromadapter|adapterstecker/],
  ['ausweis', /^(reisepass|personalausweis|ausweis|passport)$/],
  ['regen', /^(regenjacke|regenmantel|regenkleidung|regencape)$/],
  ['badebekleidung', /badehose|badeanzug|bikini|badebekleidung|badesachen/],
  ['sonnenbrille', /sonnenbrille/],
  ['zahnpflege', /zahnbuerste|zahnburste|zahnpasta|zahnpflege|zahnputz/],
];

const norm = (s: string) => s.toLocaleLowerCase('de').replace(/ü/g, 'u').replace(/[^\p{L}\p{N}]/gu, '');
const conceptOf = (s: string) => {
  const n = norm(s);
  return CONCEPTS.find(([, re]) => re.test(n))?.[0] ?? null;
};

/** Vorschläge ohne das, was inzwischen (auch unter anderem Namen oder in ähnlicher Schreibweise) auf der Liste steht,
 *  und ohne Doppelte untereinander. */
export function openSuggestions<T extends { item: string }>(suggestions: T[], existing: string[]): T[] {
  const have = existing.map(norm).filter(Boolean);
  const haveConcepts = new Set(existing.map(conceptOf).filter((c): c is string => c !== null));
  const seen = new Set<string>();
  const seenConcepts = new Set<string>();
  return suggestions.filter((s) => {
    const n = norm(s.item);
    if (!n || seen.has(n)) return false;
    const c = conceptOf(s.item);
    if (c && (haveConcepts.has(c) || seenConcepts.has(c))) return false;
    if (have.some((h) => h.includes(n) || n.includes(h))) return false;
    seen.add(n);
    if (c) seenConcepts.add(c);
    return true;
  });
}
