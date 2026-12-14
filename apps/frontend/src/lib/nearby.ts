import { distanceM } from './tripMap';

/** Ab dieser Entfernung zählt ein Treffer als „weit weg“ (z. B. Washington bei einer Reise nach Spanien). */
export const FAR_M = 150_000;

export interface Located { latitude: number; longitude: number }

/**
 * Sortiert nach Entfernung zu `near` (nächster zuerst). Treffer weiter als FAR_M fallen weg, sobald es
 * mindestens einen näheren gibt. Ohne `near` bleibt die Reihenfolge, wie sie kam.
 */
export function rankByDistance<T extends Located>(items: readonly T[], near: Located | null | undefined): T[] {
  if (!near) return [...items];
  const dist = (p: T) => distanceM({ lat: p.latitude, lon: p.longitude }, { lat: near.latitude, lon: near.longitude });
  const sorted = items.map((p) => ({ p, d: dist(p) })).sort((a, b) => a.d - b.d);
  const close = sorted.filter((x) => x.d <= FAR_M);
  return (close.length ? close : sorted).map((x) => x.p);
}

/** Entfernung als Text („350 m“, „12,4 km“) für Vorschläge. */
export function distanceText(meters: number): string {
  return meters < 1000 ? `${Math.round(meters / 10) * 10} m` : `${(meters / 1000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} km`;
}
