import type { AccommodationOptionDto, ActivityDto, BudgetDto, DeadlineDto, PackingItemDto, RouteDto } from '../api/client';
import { formatNearDate } from './format';
import { wallClock } from './routes';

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

/** Was die Übersicht über eine Reise weiß; fehlt eine Abfrage, bleibt das Feld leer. */
export interface TripFacts {
  today: string;
  currency: string;
  budget: BudgetDto | null;
  stays: readonly AccommodationOptionDto[];
  routes: readonly RouteDto[];
  activities: readonly ActivityDto[];
  deadlines: readonly DeadlineDto[];
  packing: readonly PackingItemDto[];
  people: number;
}

/** Runde Beträge reichen für den Überblick: „1.638 €“. */
export const roundMoney = (n: number, currency: string) =>
  new Intl.NumberFormat('de-DE', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n);

/** Stand des Sparplans in der Kachel: „600 von 1.500 €“. */
export const savingsStatus = (plan: { savedAmount: number; targetAmount: number }, currency: string) =>
  `${new Intl.NumberFormat('de-DE', { maximumFractionDigits: 0 }).format(plan.savedAmount)} von ${roundMoney(plan.targetAmount, currency)}`;

/** „Hinflug 26. Feb.“: der nächste Flug, die Uhrzeit erst am Reisetag. Zwischenflüge heißen nur „Flug“. */
function nextFlight(f: TripFacts): string | null {
  const flights = f.routes.filter((r) => r.mode === 'FLIGHT').sort((a, b) => a.departureAt.localeCompare(b.departureAt));
  const at = flights.findIndex((r) => r.departureDay >= f.today);
  if (at < 0) return null;
  if (flights[at].departureDay === f.today) return `Flug heute ${wallClock(flights[at].departureAt)}`;
  const label = at === 0 ? 'Hinflug' : at === flights.length - 1 ? 'Rückflug' : 'Flug';
  return `${label} ${formatNearDate(flights[at].departureDay, f.today)}`;
}

const NONE = { text: 'noch nichts' };

/** Aktueller Stand eines Bereichs, z. B. „1.638 € offen“. `warn`: überfällig. */
export function sectionStatus(name: TripSectionName, f: TripFacts): { text: string; warn?: boolean } {
  switch (name) {
    case 'trip-activities':
      return f.activities.length ? { text: `${f.activities.length} geplant` } : NONE;
    case 'trip-routes':
      return f.routes.length ? { text: nextFlight(f) ?? (f.routes.length === 1 ? '1 Strecke' : `${f.routes.length} Strecken`) } : NONE;
    case 'trip-accommodation': {
      const booked = f.stays.filter((o) => o.status === 'BOOKED').length;
      const open = f.stays.filter((o) => o.status === 'FAVORITE' || o.status === 'WATCHING').length;
      if (booked) return { text: `${booked} gebucht` };
      return open ? { text: open === 1 ? '1 Option' : `${open} Optionen` } : NONE;
    }
    case 'trip-map': {
      const places = [...f.activities, ...f.stays.filter((o) => o.status !== 'DISCARDED')].filter((x) => x.latitude != null).length;
      return places ? { text: places === 1 ? '1 Ort' : `${places} Orte` } : NONE;
    }
    case 'trip-costs': {
      const total = f.budget?.total;
      if (!total?.total) return NONE;
      return { text: total.open > 0 ? `${roundMoney(total.open, f.currency)} offen` : 'bezahlt' };
    }
    case 'trip-deadlines': {
      const late = f.deadlines.filter((d) => d.status === 'MISSED' && d.kind === 'BUDGET_PAYMENT').length;
      if (late) return { text: `${late} überfällig`, warn: true };
      const next = f.deadlines.filter((d) => d.status === 'OPEN').map((d) => d.dueOn).sort()[0];
      if (!next) return { text: 'nichts offen' };
      return { text: next === f.today ? 'nächste heute' : `nächste ${formatNearDate(next, f.today)}` };
    }
    case 'trip-packing':
      return f.packing.length ? { text: `${f.packing.filter((i) => i.checked).length} von ${f.packing.length}` } : NONE;
    case 'trip-people':
      return { text: f.people === 1 ? 'nur du' : `${f.people} dabei` };
  }
}
