// „Jetzt“ vor der Reise: offene Zahlungen und Termine aller Reisen nach Monat. Der Titel sagt, was zu tun ist.
import type { BudgetDto, DeadlineDto, DeadlineOverviewDto, RouteDto, RoutePlaceDto, TripDto } from '../api/client';
import { openPayments, paymentTask } from './budget';
import { targetTab } from './deadlines';
import { moneyWithDisplay } from './displayCurrency';
import { parseIsoDate } from './format';
import { wallClock } from './routes';

export interface AgendaItem {
  key: string;
  tripId: string;
  date: string;
  title: string;
  sub: string;
  late: boolean;
  /** Bereich der Reise, in dem der Eintrag liegt. */
  section: ReturnType<typeof targetTab>;
  /** Offene Zahlung, die sich hier als bezahlt markieren lässt. */
  paymentId: string | null;
}
export interface AgendaGroup { key: string; label: string; items: AgendaItem[] }

/**
 * Gehört die Frist unter „Jetzt“? Erledigtes und Archiviertes nicht. Vorbei zählt nur, was noch zu bezahlen ist – ein
 * Abflug von gestern ist keine Aufgabe mehr. Bei Ideen zählt nur, was Geld kostet, nicht die Reisetage selbst.
 */
export function belongs(d: DeadlineDto, trip: TripDto | undefined): boolean {
  if (!trip || trip.status === 'ARCHIVED' || d.status === 'DONE') return false;
  if (d.status === 'MISSED') return d.kind === 'BUDGET_PAYMENT';
  return trip.status !== 'IDEA' || d.kind === 'BUDGET_PAYMENT' || d.kind === 'ACCOMMODATION_CANCELLATION';
}

const city = (p: RoutePlaceDto) => p.city?.trim() || p.name?.trim() || p.code || '';

function describe(d: DeadlineDto, trip: TripDto, budget: BudgetDto | undefined, routes: readonly RouteDto[]) {
  switch (d.kind) {
    case 'BUDGET_PAYMENT': {
      const p = budget && openPayments(budget).find((x) => x.paymentId === d.referenceId);
      return {
        title: paymentTask(moneyWithDisplay(d.amountInTripCurrency ?? 0, trip.currency), d.title),
        sub: p && p.count > 1 ? `Rate\u00a0${p.index}\u00a0von\u00a0${p.count}` : null,
      };
    }
    case 'ACCOMMODATION_CANCELLATION':
      return { title: `Stornofrist: ${d.title}`, sub: 'letzter Tag ohne Kosten' };
    case 'ACCOMMODATION_CHECKIN':
      return { title: `Check-in: ${d.title}`, sub: null };
    case 'ROUTE_BOARDING': {
      const r = routes.find((x) => x.id === d.referenceId);
      if (!r) return { title: d.title, sub: null };
      const departure = `Abflug\u00a0${wallClock(r.departureAt)}`;
      return { title: `Flug ${city(r.from)} → ${city(r.to)}`, sub: r.number ? `${r.number}, ${departure}` : departure };
    }
    default:
      return { title: d.title, sub: null };
  }
}

/** „Januar“; mit Jahr, sobald derselbe Monat auch schon früher kommt. */
function monthLabel(month: string, today: string): string {
  const [y, m] = month.split('-').map(Number);
  const [ty, tm] = today.split('-').map(Number);
  const far = (y - ty) * 12 + (m - tm) >= 12;
  return parseIsoDate(`${month}-01`).toLocaleDateString('de-DE', { month: 'long', ...(far ? { year: 'numeric' } : {}) });
}

export function agenda(
  overview: DeadlineOverviewDto, trips: readonly TripDto[],
  budgets: ReadonlyMap<string, BudgetDto> = new Map(), routes: ReadonlyMap<string, RouteDto[]> = new Map(),
): AgendaGroup[] {
  const items: AgendaItem[] = [];
  for (const group of overview.trips) {
    const trip = trips.find((t) => t.id === group.tripId);
    for (const d of group.deadlines) {
      if (!trip || !belongs(d, trip)) continue;
      const budget = budgets.get(trip.id);
      const { title, sub } = describe(d, trip, budget, routes.get(trip.id) ?? []);
      items.push({
        key: `${d.kind}:${d.referenceId}`, tripId: trip.id, date: d.dueOn, title, sub: [trip.title, sub].filter(Boolean).join(' ·\u00a0'),
        late: d.status === 'MISSED', section: targetTab(d.kind),
        paymentId: d.kind === 'BUDGET_PAYMENT' && group.editable && budget ? d.referenceId : null,
      });
    }
  }
  items.sort((a, b) => a.date.localeCompare(b.date) || a.title.localeCompare(b.title));
  const groups = new Map<string, AgendaGroup>();
  for (const item of items) {
    const key = item.late ? 'late' : item.date.slice(0, 7);
    if (!groups.has(key)) groups.set(key, { key, label: item.late ? 'Überfällig' : monthLabel(key, overview.today), items: [] });
    groups.get(key)!.items.push(item);
  }
  return [...groups.values()]; // Überfälliges liegt vor allen Monaten, weil nach Datum sortiert ist
}
