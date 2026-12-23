// Reihenfolge der Reisenliste: anstehende zuerst (nächste oben), dann vergangene (letzte oben), Reisen ohne Datum am Ende.
import type { TripDto } from '../api/client';
import { activeTrip, nextTrip } from './nowTrip';

export interface DatedTrip { startDate?: string | null; endDate?: string | null }

export function sortTrips<T extends DatedTrip>(trips: readonly T[], today: string): T[] {
  const bucket = (t: T) => (!t.startDate ? 2 : (t.endDate ?? t.startDate) >= today ? 0 : 1);
  return [...trips].sort((a, b) => {
    const ba = bucket(a);
    const bb = bucket(b);
    if (ba !== bb) return ba - bb;
    const sa = a.startDate ?? '';
    const sb = b.startDate ?? '';
    if (ba === 1) return sb.localeCompare(sa); // vergangen: neueste zuerst
    return sa.localeCompare(sb); // anstehend und undatiert: nach Startdatum
  });
}

export interface TripGroups {
  /** Die laufende, sonst die nächste feste Reise – steht groß oben. */
  main: TripDto | null;
  running: boolean;
  planned: TripDto[];
  ideas: TripDto[];
  /** Archiviert oder schon zu Ende. */
  past: TripDto[];
}

/** Gliederung der Reisenliste; jede Reise steht genau einmal da. */
export function groupTrips(trips: readonly TripDto[], today: string): TripGroups {
  const sorted = sortTrips(trips, today);
  const active = activeTrip(trips, today);
  const main = active ?? nextTrip(trips, today);
  const over = (t: TripDto) => t.status === 'ARCHIVED' || (t.status !== 'IDEA' && !!t.startDate && (t.endDate ?? t.startDate) < today);
  return {
    main,
    running: !!active,
    planned: sorted.filter((t) => t.id !== main?.id && t.status !== 'IDEA' && !over(t)),
    ideas: sorted.filter((t) => t.status === 'IDEA'),
    past: sorted.filter(over).sort((a, b) => (b.startDate ?? '').localeCompare(a.startDate ?? '')),
  };
}
