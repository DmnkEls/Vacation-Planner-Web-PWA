import type { AccommodationOptionDto, PortCallDto } from '../api/client';
import { stayCoversDay } from './accommodation';
import { portPoint } from './world';

// Kreuzfahrt: Wo ist man an einem Tag? Liegt das Schiff im Hafen, zählt der Hafen – nicht der Ort der
// Unterkunft (das Schiff). Auf See gibt es keinen Ort an Land. Wetter, Ideen und Restaurants fragen hier.

export type CruiseDay =
  | { kind: 'port'; optionId: string; ship: string; call: PortCallDto }
  | { kind: 'sea'; optionId: string; ship: string; call: PortCallDto };

const RANK: Record<string, number> = { BOOKED: 0, FAVORITE: 1, WATCHING: 2 };

/**
 * Hafen oder Seetag an diesem Tag, wenn man auf einer Kreuzfahrt ist; sonst null. Gebuchte Kreuzfahrten gehen vor.
 * Der Ausschiffungstag (Check-out) zählt nur, wenn an dem Tag keine andere gebuchte Unterkunft beginnt.
 */
export function cruiseDay(options: readonly AccommodationOptionDto[], day: string): CruiseDay | null {
  const live = options.filter((o) => o.status !== 'DISCARDED');
  const candidates = live
    .filter((o) => (o.stay?.portCalls?.length ?? 0) > 0)
    .sort((a, b) => (RANK[a.status] ?? 9) - (RANK[b.status] ?? 9));
  for (const o of candidates) {
    const call = o.stay?.portCalls?.find((c) => c.date === day);
    if (!call) continue;
    const onBoard = stayCoversDay(o.stay, day)
      || (o.stay?.checkOutDate === day && !live.some((x) => x.id !== o.id && x.status === 'BOOKED' && stayCoversDay(x.stay, day)));
    if (!onBoard) continue;
    return { kind: call.placeName ? 'port' : 'sea', optionId: o.id, ship: o.name, call };
  }
  return null;
}

/** Koordinaten des Hafens an diesem Tag; null auf See oder ohne gefundenen Hafen. */
export function portCoords(d: CruiseDay | null): { lat: number; lon: number; name: string } | null {
  if (!d || d.kind !== 'port') return null;
  const p = portPoint(d.call);
  if (p.latitude == null || p.longitude == null) return null;
  return { lat: p.latitude, lon: p.longitude, name: d.call.placeName as string };
}

/**
 * Ungefähre Position auf See: Mitte zwischen dem letzten Hafen davor und dem nächsten danach (je mit Koordinaten).
 * Fehlt einer, gilt der andere; fehlen beide, null.
 */
export function seaPosition(option: AccommodationOptionDto, day: string): { lat: number; lon: number } | null {
  const calls = (option.stay?.portCalls ?? []).filter((c) => c.latitude != null && c.longitude != null);
  const before = [...calls].reverse().find((c) => c.date < day);
  const after = calls.find((c) => c.date > day);
  if (before && after) {
    return { lat: ((before.latitude as number) + (after.latitude as number)) / 2, lon: ((before.longitude as number) + (after.longitude as number)) / 2 };
  }
  const one = before ?? after;
  return one ? { lat: one.latitude as number, lon: one.longitude as number } : null;
}

/** Liegezeit eines Hafens: „08:00–17:00“, „ab 08:00“, „bis 17:00“ oder null. */
export function berthLabel(call: PortCallDto): string | null {
  const hm = (t: string | null) => (t ? t.slice(0, 5) : null);
  const a = hm(call.arrivalTime);
  const d = hm(call.departureTime);
  if (a && d) return `${a}–${d}`;
  if (a) return `ab ${a}`;
  if (d) return `bis ${d}`;
  return null;
}

/** Wo das Schiff an einem Tag ist – die Zeile unter einer Schiffsstrecke. `arrival`: der Ankunftstag der Strecke. */
export function shipDayLabel(c: CruiseDay | null, arrival: boolean): string {
  if (c?.kind === 'port') return arrival ? `Ankunft in ${c.call.placeName}` : `Schiff liegt in ${c.call.placeName}`;
  if (c?.kind === 'sea') return 'Seetag auf dem Schiff';
  return arrival ? 'Ankunft an diesem Tag' : 'Schiff unterwegs – die Häfen stehen im Hafenplan der Unterkunft';
}
