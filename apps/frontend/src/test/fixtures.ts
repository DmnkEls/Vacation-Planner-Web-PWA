import type { AccommodationOptionDto, BookingImportDto, BookingReviewDto, BudgetDto, DeadlineDto, RouteDto, TripDto } from '../api/client';
import { summarize, withTotals, type CostItemBase } from '../lib/budget';

// Kleine Bausteine für Tests der Regeln: sinnvolle Vorgaben, die der Test nur dort überschreibt, wo es darauf ankommt.
export const trip = (over: Partial<TripDto> = {}): TripDto => ({
  id: 't1', title: 'Portugal 2027', destination: 'Algarve, Portugal', startDate: '2027-02-25', endDate: '2027-03-11', status: 'PLANNED',
  currency: 'EUR', organizerId: 'u-anna', ...over,
});

export const costItem = (over: Partial<CostItemBase> = {}) => withTotals({
  id: 'i1', tripId: 't1', position: 0, category: 'OTHER', title: 'Surfkurs', referenceType: null, referenceId: null,
  estimate: null, actual: 300, currency: 'EUR', exchangeRate: 1, bookedBy: null, splitMode: 'EQUAL', shares: [],
  payments: [{ id: 'p1', date: '2027-01-12', amount: 300, paidOn: null, paidBy: null }],
  ...over,
});
export const budget = (...items: ReturnType<typeof costItem>[]): BudgetDto => summarize(items);

export const stay = (over: Partial<AccommodationOptionDto> = {}) => ({
  id: 's1', tripId: 't1', name: 'Casa da Praia', status: 'WATCHING', stay: null, ...over,
}) as AccommodationOptionDto;
export const stayDates = (checkInDate: string | null, checkOutDate: string | null) => ({ checkInDate, checkOutDate }) as AccommodationOptionDto['stay'];

export const bookingImport = (over: Partial<BookingImportDto> = {}): BookingImportDto => ({
  id: 'imp-1', status: 'NEEDS_REVIEW', tripId: 't1', fileName: 'Reiseplan.pdf', source: 'PDF', message: null, items: [],
  createdAt: '2026-12-22T10:00:00Z', finishedAt: null, recognized: '2 Flüge', hints: 0, ...over,
});
export const review = (over: Partial<BookingReviewDto> = {}): BookingReviewDto => ({
  kind: 'ROUTE', itemId: 'r1', importId: 'imp-0', source: 'PDF', summary: 'Flug LH 1172 FRA → LIS am 25.02.', createdAt: '2026-12-20T10:00:00Z', ...over,
});

export const deadline = (over: Partial<DeadlineDto> = {}): DeadlineDto => ({
  tripId: 't1', kind: 'BUDGET_PAYMENT', referenceId: 'p1', title: 'Surfkurs', dueOn: '2027-01-12', amountInTripCurrency: 300,
  status: 'OPEN', doneOn: null, doneBySource: false, ...over,
});
export const flight = (over: Partial<RouteDto> = {}) => ({
  id: 'r1', mode: 'FLIGHT', number: 'TP 573', departureAt: '2027-02-25T09:30:00+01:00',
  from: { name: 'Hamburg Airport', city: 'Hamburg', code: 'HAM' }, to: { name: 'Humberto Delgado', city: 'Lissabon', code: 'LIS' }, ...over,
}) as RouteDto;
