import type { AccommodationOptionDto } from '../api/client';
import { stayCoversDay } from './accommodation';
import { cruiseDay, portCoords } from './dayPlace';

/** Ort, um den Ideen gesucht werden: eine Unterkunft mit Koordinaten. */
export interface Anchor {
  id: string;
  name: string;
  lat: number;
  lon: number;
}

const MAX_ANCHORS = 4;

/**
 * Unterkünfte, rund um die Ideen gesucht werden. Mit einem gewählten Tag nur die, in der man an diesem Tag übernachtet
 * (ohne Übernachtung an dem Tag: leer, dann gibt es keine Ideen). Ohne Tag alle, je Ort einmal. Verworfene zählen nicht.
 */
export function anchorsOn(stays: readonly AccommodationOptionDto[], day: string | null): Anchor[] {
  // Kreuzfahrt: im Hafen gibt es Ideen rund um den Hafen, auf See keine
  if (day != null) {
    const cruise = cruiseDay(stays, day);
    if (cruise) {
      const port = portCoords(cruise);
      return port ? [{ id: `${cruise.optionId}:${day}`, name: port.name, lat: port.lat, lon: port.lon }] : [];
    }
  }
  const seen = new Set<string>();
  const out: Anchor[] = [];
  for (const s of stays) {
    if (s.status === 'DISCARDED' || s.latitude == null || s.longitude == null) continue;
    if (day != null && !stayCoversDay(s.stay, day)) continue;
    const key = `${s.latitude.toFixed(3)}:${s.longitude.toFixed(3)}`;
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ id: s.id, name: s.name, lat: s.latitude, lon: s.longitude });
  }
  return out.slice(0, MAX_ANCHORS);
}
