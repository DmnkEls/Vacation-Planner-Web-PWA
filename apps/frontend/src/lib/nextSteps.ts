// „Als Nächstes“ auf der Übersicht einer Reise: was zu prüfen, zu entscheiden und zu bezahlen ist, das Dringendste zuerst.
import { api, type AccommodationOptionDto, type BookingImportDto, type BookingReviewDto, type BudgetDto, type TripDto } from '../api/client';
import { stayCoversDay } from './accommodation';
import { tripDays } from './activities';
import { importTitle, recognizedLine, SOURCE_HINTS } from './bookingImports';
import { openPayments, paymentTask, type OpenPayment } from './budget';
import { relativeDayLabel } from './deadlines';
import { moneyWithDisplay } from './displayCurrency';
import { formatMoney, formatNearDate } from './format';

export type NextStep = { key: string; title: string; sub: string; to: string; late?: boolean } & (
  | { kind: 'check' | 'decide' }
  | { kind: 'pay'; payment: OpenPayment }
  | { kind: 'confirm'; review: BookingReviewDto });

export interface StepFacts {
  trip: TripDto;
  today: string;
  budget: BudgetDto | null;
  stays: readonly AccommodationOptionDto[];
  /** Gelesene Importe dieser Reise, die noch nicht eingetragen sind. */
  checking: readonly BookingImportDto[];
  /** Eingetragenes aus Importen, das noch bestätigt werden soll. */
  reviews: readonly BookingReviewDto[];
}

/** Optionen, die noch im Rennen sind. */
export const undecided = (stays: readonly AccommodationOptionDto[]) =>
  stays.filter((o) => o.status === 'FAVORITE' || o.status === 'WATCHING');

/** Ob noch eine Unterkunft fehlt: Es gibt Optionen, und die gebuchten decken nicht alle Nächte ab. */
export function stayMissing(trip: Pick<TripDto, 'startDate' | 'endDate'>, stays: readonly AccommodationOptionDto[], today: string): boolean {
  if (!undecided(stays).length || (trip.endDate && trip.endDate < today)) return false;
  const booked = stays.filter((o) => o.status === 'BOOKED');
  if (!booked.length) return true;
  const nights = tripDays(trip.startDate, trip.endDate).slice(0, -1);
  // Ohne Daten lässt sich nicht sagen, was fehlt – dann gilt die Buchung für die ganze Reise
  if (!nights.length || booked.some((o) => !o.stay?.checkInDate || !o.stay.checkOutDate)) return false;
  return nights.some((day) => !booked.some((o) => stayCoversDay(o.stay, day)));
}

function dueLine(p: OpenPayment, trip: TripDto, today: string): string {
  const day = formatNearDate(p.date, today);
  const due = p.date === today ? 'Heute fällig'
    : p.date < today ? `War am ${day} fällig, ${relativeDayLabel(p.date, today)}`
      : `Fällig am ${day}, ${relativeDayLabel(p.date, today)}`;
  return p.currency === trip.currency ? due : `${due} ·\u00a0${formatMoney(p.amount, p.currency)}`;
}

export function nextSteps({ trip, today, budget, stays, checking, reviews }: StepFacts): NextStep[] {
  if (trip.status === 'ARCHIVED') return [];
  const base = `/trips/${trip.id}`;
  const payments = (budget ? openPayments(budget) : []).map((p): NextStep => ({
    kind: 'pay', key: `pay:${p.paymentId}`, payment: p, late: p.date < today, to: `${base}/costs?ansicht=geplant`,
    title: paymentTask(moneyWithDisplay(p.amountInTripCurrency, trip.currency), p.title), sub: dueLine(p, trip, today),
  }));
  const steps: NextStep[] = payments.filter((s) => s.late);
  for (const i of checking) {
    steps.push({ kind: 'check', key: `check:${i.id}`, title: `${importTitle(i)} prüfen`, sub: recognizedLine(i), to: `/import/${i.id}` });
  }
  if (stayMissing(trip, stays, today)) {
    const open = undecided(stays);
    const favorites = open.filter((o) => o.status === 'FAVORITE');
    steps.push({
      kind: 'decide', key: 'decide:stay', title: 'Unterkunft auswählen', to: `${base}/accommodation`,
      sub: `${open.length} ${open.length === 1 ? 'Option' : 'Optionen'}${favorites.length === 1 ? `, ${favorites[0].name} ist Favorit` : ''}`,
    });
  }
  steps.push(...payments.filter((s) => !s.late));
  for (const r of reviews) {
    steps.push({
      kind: 'confirm', key: `confirm:${r.itemId}`, review: r, title: r.summary,
      sub: `Importiert. ${SOURCE_HINTS[r.source] ?? ''}`.trim(), to: `${base}/${r.kind === 'STAY' ? 'accommodation' : 'routes'}`,
    });
  }
  return steps;
}

/** Der dringendste Schritt einer Reise für die Reisenliste; fehlt eine Abfrage, zählt der Rest. */
export async function loadFirstStep(trip: TripDto, today: string): Promise<NextStep | null> {
  const [budget, stays, imports, reviews] = await Promise.all([
    api.getBudget(trip.id).catch(() => null),
    api.listAccommodation(trip.id).catch(() => []),
    api.bookingImports().catch(() => []),
    api.bookingReviews(trip.id).catch(() => []),
  ]);
  const checking = imports.filter((i) => i.tripId === trip.id && i.status === 'NEEDS_REVIEW');
  return nextSteps({ trip, today, budget, stays, checking, reviews })[0] ?? null;
}
