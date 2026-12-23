// Kostenseite: Reiter, Zeilen der geplanten Kosten und mit wem noch auszugleichen ist – reine Funktionen.
import type { BudgetDto, CostItemDto, TransferDto } from '../api/client';
import { CATEGORY_LABELS } from './budget';
import { formatNearDate } from './format';

export const COST_TABS = [
  { id: 'geplant', label: 'Geplant' },
  { id: 'ausgaben', label: 'Ausgaben' },
  { id: 'ausgleich', label: 'Ausgleich' },
] as const;
export type CostTab = (typeof COST_TABS)[number]['id'];

/** Reiter aus der Adresse (`?ansicht=ausgleich`). Ohne Angabe während der Reise „Ausgaben“, sonst „Geplant“. */
export function costTab(query: unknown, running: boolean): CostTab {
  return COST_TABS.find((t) => t.id === query)?.id ?? (running ? 'ausgaben' : 'geplant');
}

/** Beträge unter einem halben Cent sind Rundungsreste. */
const EPSILON = 0.004;

/** Offenes nach der nächsten Fälligkeit (ohne Termin zuletzt), Bezahltes in der Reihenfolge des Anlegens. */
export function splitByOpen(budget: BudgetDto): { open: CostItemDto[]; paid: CostItemDto[] } {
  const isOpen = (i: CostItemDto) => i.openInTripCurrency > EPSILON;
  const due = (i: CostItemDto) => i.nextDueDate ?? '9999';
  return {
    open: budget.items.filter(isOpen).sort((a, b) => due(a).localeCompare(due(b)) || a.position - b.position),
    paid: budget.items.filter((i) => !isOpen(i)),
  };
}

/** Bezahlter Anteil in Prozent für den Balken. */
export function paidPercent({ paid, open }: { paid: number; open: number }): number {
  return paid + open > 0 ? Math.round((paid / (paid + open)) * 100) : 0;
}

const nb = (s: string) => s.replace(/ /g, '\u00a0');

/** „fällig am 12. Jan.“, „heute fällig“, „überfällig seit 12. Jan.“ */
export function dueLabel(date: string, today: string): { text: string; late: boolean } {
  if (date === today) return { text: nb('heute fällig'), late: false };
  const day = nb(formatNearDate(date, today));
  return date < today ? { text: `überfällig seit\u00a0${day}`, late: true } : { text: `fällig am\u00a0${day}`, late: false };
}

/** Zweite Zeile offener Kosten: die nächste Zahlung, ihr Betrag nur, wenn danach noch etwas offen bleibt. */
export function nextDueLine(item: CostItemDto, today: string, money: (n: number) => string): { text: string; late: boolean } {
  if (!item.nextDueDate) return { text: `${CATEGORY_LABELS[item.category]}, noch ohne Termin`, late: false };
  const next = item.nextDueAmountInTripCurrency ?? 0;
  const part = next > 0 && next < item.openInTripCurrency - EPSILON;
  const due = dueLabel(item.nextDueDate, today);
  if (part) return { ...due, text: `${nb(money(next))} ${due.text}` };
  return item.payments.length > 1 && !due.late && item.nextDueDate !== today
    ? { ...due, text: due.text.replace('fällig', 'letzte Rate') }
    : due;
}

/** Mit wem die eigene Person noch ausgleicht: „von Clara und Ben“ oder „an Ben“; leer, wenn nichts offen ist. */
export function settleWith(transfers: readonly TransferDto[], me: string | undefined, nameOf: (id: string) => string): string {
  const list = (ids: string[]) => new Intl.ListFormat('de', { type: 'conjunction' }).format(ids.map(nameOf));
  const from = transfers.filter((t) => t.to === me).map((t) => t.from);
  if (from.length) return `von ${list(from)}`;
  const to = transfers.filter((t) => t.from === me).map((t) => t.to);
  return to.length ? `an ${list(to)}` : '';
}

/** Der eigene Stand als Satz. */
export function standLabel(balance: number): string {
  return balance > EPSILON ? 'Du bekommst zurück' : balance < -EPSILON ? 'Du zahlst noch' : 'Alles ausgeglichen';
}
/** Farbe des Betrags: Guthaben grün, Schulden rot. */
export function standClass(balance: number): string {
  return balance > EPSILON ? 'text-success' : balance < -EPSILON ? 'text-danger' : '';
}
