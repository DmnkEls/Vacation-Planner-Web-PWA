// Tab „Jetzt“: Es gibt nur eine laufende Reise. Sie liegt heute im Zeitraum. Ideen (Zeitraum nur ausprobiert) und
// Archiviertes zählen nicht.
import type { TripDto } from '../api/client';

const live = (t: TripDto) => t.status !== 'ARCHIVED' && t.status !== 'IDEA' && !!t.startDate && !!t.endDate;

/** Die Reise, die heute läuft (bei mehreren die zuerst begonnene). */
export function activeTrip(trips: readonly TripDto[], today: string): TripDto | null {
  return trips
    .filter((t) => live(t) && t.startDate! <= today && today <= t.endDate!)
    .sort((a, b) => a.startDate!.localeCompare(b.startDate!))[0] ?? null;
}

/** Die nächste Reise, die noch nicht begonnen hat. */
export function nextTrip(trips: readonly TripDto[], today: string): TripDto | null {
  return trips
    .filter((t) => live(t) && t.startDate! > today)
    .sort((a, b) => a.startDate!.localeCompare(b.startDate!))[0] ?? null;
}
