import type { AccommodationOptionDto, BudgetDto, DeadlineDto, PackingItemDto } from '../api/client';
import { formatNearDate } from './format';

/** Bereiche einer Reise (#85) und Titel der Unterseiten. */
export const TRIP_SECTIONS = [
  { name: 'trip-activities', label: 'Aktivitäten' },
  { name: 'trip-routes', label: 'Strecken' },
  { name: 'trip-accommodation', label: 'Unterkunft' },
  { name: 'trip-map', label: 'Karte' },
  { name: 'trip-costs', label: 'Kosten' },
  { name: 'trip-deadlines', label: 'Fristen' },
  { name: 'trip-packing', label: 'Packliste' },
  { name: 'trip-people', label: 'Personen' },
] as const;

export type TripSectionName = (typeof TRIP_SECTIONS)[number]['name'];

/** Titel einer Unterseite; null für die Übersicht. */
export function sectionTitle(routeName: unknown): string | null {
  return TRIP_SECTIONS.find((s) => s.name === routeName)?.label ?? null;
}

/** Gruppen der Bereiche auf der Reise-Übersicht. */
export const TRIP_GROUPS: { label: string; names: TripSectionName[] }[] = [
  { label: 'Planen', names: ['trip-activities', 'trip-routes', 'trip-accommodation', 'trip-map'] },
  { label: 'Geld und Gepäck', names: ['trip-costs', 'trip-deadlines', 'trip-packing', 'trip-people'] },
];

/** Was die Übersicht über eine Reise weiß; fehlt eine Abfrage, bleibt das Feld leer. */
export interface TripFacts {
  today: string;
  currency: string;
  budget: BudgetDto | null;
  stays: readonly AccommodationOptionDto[];
  routes: number;
  activities: number;
  deadlines: readonly DeadlineDto[];
  packing: readonly PackingItemDto[];
  people: number;
}

/** Runde Beträge reichen für den Überblick: „1.638 €“. */
export const roundMoney = (n: number, currency: string) =>
  new Intl.NumberFormat('de-DE', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n);

/** Aktueller Stand eines Bereichs, z. B. „1.638 € offen“; null, wenn es nichts zu sagen gibt. `warn`: überfällig. */
export function sectionStatus(name: TripSectionName, f: TripFacts): { text: string; warn?: boolean } | null {
  switch (name) {
    case 'trip-activities':
      return f.activities ? { text: `${f.activities} geplant` } : null;
    case 'trip-routes':
      return f.routes ? { text: f.routes === 1 ? '1 Strecke' : `${f.routes} Strecken` } : null;
    case 'trip-accommodation': {
      const booked = f.stays.filter((o) => o.status === 'BOOKED').length;
      const open = f.stays.filter((o) => o.status === 'FAVORITE' || o.status === 'WATCHING').length;
      if (booked) return { text: `${booked} gebucht` };
      return open ? { text: open === 1 ? '1 Option' : `${open} Optionen` } : null;
    }
    case 'trip-costs': {
      const total = f.budget?.total;
      if (!total?.total) return null;
      return { text: total.open > 0 ? `${roundMoney(total.open, f.currency)} offen` : 'bezahlt' };
    }
    case 'trip-deadlines': {
      const late = f.deadlines.filter((d) => d.status === 'MISSED' && d.kind === 'BUDGET_PAYMENT').length;
      if (late) return { text: `${late} überfällig`, warn: true };
      const next = f.deadlines.filter((d) => d.status === 'OPEN').map((d) => d.dueOn).sort()[0];
      if (!next) return null;
      return { text: next === f.today ? 'nächste heute' : `nächste am ${formatNearDate(next, f.today)}` };
    }
    case 'trip-packing':
      return f.packing.length ? { text: `${f.packing.filter((i) => i.checked).length} von ${f.packing.length}` } : null;
    case 'trip-people':
      return f.people ? { text: String(f.people) } : null;
    default:
      return null;
  }
}
