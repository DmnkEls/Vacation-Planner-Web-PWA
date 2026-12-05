import type { ClimateDto, PackingSuggestionRequest, TripDto } from '../api/client';
import { parseIsoDate } from './format';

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
    destination: trip.destination,
    month: MONTHS[start.getMonth()],
    nights: nights > 0 ? nights : null,
    climate: climateText(climate),
    activities: [...new Set(activities.map((a) => a.trim()).filter(Boolean))].sort().slice(0, 20),
    existing: existing.map((e) => e.trim()).filter(Boolean),
  };
}

const norm = (s: string) => s.toLocaleLowerCase('de').replace(/[^\p{L}\p{N}]/gu, '');

/** Vorschläge ohne das, was inzwischen (in ähnlicher Schreibweise) auf der Liste steht. */
export function openSuggestions<T extends { item: string }>(suggestions: T[], existing: string[]): T[] {
  const have = existing.map(norm).filter(Boolean);
  return suggestions.filter((s) => {
    const n = norm(s.item);
    return n && !have.some((h) => h.includes(n) || n.includes(h));
  });
}
