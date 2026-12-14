// Reihenfolge der Reisenliste: anstehende zuerst (nächste oben), dann vergangene (letzte oben), Reisen ohne Datum am Ende.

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
