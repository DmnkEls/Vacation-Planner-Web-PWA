// Kosten verteilen (#27): wer trägt was – reine Funktionen, in Cent gerechnet, damit Mock-Backend und
// Oberfläche dieselben Regeln anwenden wie das Backend (Money.allocate, CostSplitCalculator, SettlementPlanner).
import type { CostItemDto, CostSplitDto, CostSplitPersonDto, ExpenseDto, TransferDto } from '../api/client';
import { inTripCurrency, MAX_WEIGHT, type CostItemForm } from './budget';
import { parseAmount } from './format';

export const cents = (amount: number): number => Math.round(amount * 100);
export const fromCents = (value: number): number => Math.round(value) / 100;

/** Teilt einen Betrag (Cent) nach Gewichten auf, ohne einen Cent zu verlieren – wie Money.allocate(List). */
export function allocate(totalCents: number, weights: number[]): number[] {
  const safe = weights.map((w) => Math.max(w, 0));
  const sum = safe.reduce((s, w) => s + w, 0);
  if (sum <= 0) return safe.map(() => 0);
  const parts = safe.map((w) => Math.floor((totalCents * w) / sum));
  const rest = totalCents - parts.reduce((s, p) => s + p, 0);
  const step = Math.sign(rest);
  let remainder = Math.abs(rest);
  for (let i = 0; i < parts.length && remainder > 0; i++) {
    if (safe[i] > 0) {
      parts[i] += step;
      remainder--;
    }
  }
  return parts;
}

/** Die Gewichte einer Position in Teilnehmer-Reihenfolge; ohne Anteile trägt jeder 1. */
export function weightsOf(item: Pick<CostItemDto, 'splitMode' | 'shares'>, participants: string[]): number[] {
  if (item.splitMode !== 'SHARES') return participants.map(() => 1);
  const weights = new Map(item.shares.map((s) => [s.userId, s.weight]));
  const own = participants.map((id) => weights.get(id) ?? 0);
  // trägt laut Anteilen niemand mehr (alle haben die Reise verlassen), teilen die Teilnehmer gleich
  return own.some((w) => w > 0) ? own : participants.map(() => 1);
}

/** Was von einer Position auf jeden Teilnehmer entfällt, in Cent der Reiserwährung. */
export function itemShares(item: CostItemDto, participants: string[]): Map<string, number> {
  const parts = allocate(cents(item.totalInTripCurrency), weightsOf(item, participants));
  return new Map(participants.map((id, i) => [id, parts[i]]));
}

/** Zeile unter einer Position: „gleichmäßig“ oder die Anteile in Teilnehmer-Reihenfolge. */
export function splitLabel(item: Pick<CostItemDto, 'splitMode' | 'shares'>, participants: string[]): string {
  return item.splitMode === 'SHARES' ? `Anteile ${weightsOf(item, participants).join(' : ')}` : 'gleichmäßig';
}

/** „bekommt zurück“, „zahlt ein“ oder „ausgeglichen“ – die Differenz als Satzteil; `you` für die eigene Person. */
export function differenceLabel(difference: number, you = false): string {
  if (difference > 0.004) return you ? 'bekommst zurück' : 'bekommt zurück';
  if (difference < -0.004) return you ? 'zahlst ein' : 'zahlt ein';
  return 'ausgeglichen';
}

/** Monatsrate wie das Backend: Rest / volle Monatsanfänge bis zur Frist; ohne Frist kein Vorschlag. */
export function savingsRate(targetCents: number, today: string, deadline: string | null): number | null {
  if (deadline === null) return null;
  if (targetCents <= 0) return 0;
  const months = monthAnchors(today, deadline);
  return fromCents(months > 0 ? Math.round(targetCents / months) : targetCents);
}

/** Volle Monate zwischen zwei Tagen, beide auf den Monatsanfang gesetzt – wie ChronoUnit.MONTHS.between. */
function monthAnchors(from: string, to: string): number {
  const [fy, fm] = from.split('-').map(Number);
  const [ty, tm] = to.split('-').map(Number);
  return (ty - fy) * 12 + (tm - fm);
}

/** Die Ausgleichsliste: größter Schuldner an größten Gläubiger, bei Gleichstand nach Nutzer-Id – auf den Cent. */
export function planTransfers(balances: Map<string, number>): TransferDto[] {
  const byId = (a: [string, number], b: [string, number]) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0);
  const debtors = [...balances].filter(([, b]) => b < 0).sort((a, b) => a[1] - b[1] || byId(a, b));
  const creditors = [...balances].filter(([, b]) => b > 0).sort((a, b) => b[1] - a[1] || byId(a, b));
  const out: TransferDto[] = [];
  let i = 0;
  let j = 0;
  while (i < debtors.length && j < creditors.length) {
    const amount = Math.min(-debtors[i][1], creditors[j][1]);
    out.push({ from: debtors[i][0], to: creditors[j][0], amount: fromCents(amount) });
    debtors[i][1] += amount;
    creditors[j][1] -= amount;
    if (debtors[i][1] >= 0) i++;
    if (creditors[j][1] <= 0) j++;
  }
  return out;
}

export interface CostSplitInput {
  items: CostItemDto[]; expenses: ExpenseDto[]; participants: string[]; today: string;
  /** Frist für den Sparvorschlag (der Reisebeginn); leer ohne Vorschlag. */
  savingsDeadline?: string | null; currency?: string;
}

/** Die Verteilung einer Reise wie das Backend: Soll, gezahlt, offen und Differenz je Person plus Ausgleichsliste. */
export function costSplitOf({ items, expenses, participants, today, savingsDeadline = null, currency = 'EUR' }: CostSplitInput): CostSplitDto {
  const users = [...participants];
  for (const item of items) {
    for (const p of item.payments) {
      if (p.paidOn !== null && p.paidBy && !users.includes(p.paidBy)) users.push(p.paidBy);
    }
  }
  for (const e of expenses) {
    if (!users.includes(e.payerId)) users.push(e.payerId);
  }
  const share = new Map<string, number>();
  const paidShare = new Map<string, number>();
  const paid = new Map<string, number>();
  const add = (map: Map<string, number>, id: string, value: number) => map.set(id, (map.get(id) ?? 0) + value);

  for (const item of items) {
    const weights = weightsOf(item, participants);
    const totalParts = allocate(cents(item.totalInTripCurrency), weights);
    const paidParts = allocate(cents(item.paidInTripCurrency), weights);
    participants.forEach((id, i) => {
      add(share, id, totalParts[i]);
      add(paidShare, id, paidParts[i]);
    });
    for (const p of item.payments) {
      if (p.paidOn !== null && p.paidBy) add(paid, p.paidBy, cents(inTripCurrency(p.amount, item.exchangeRate)));
    }
  }
  for (const e of expenses) {
    // eine Ausgabe ist vollständig bezahlt und wird gleichmäßig unter den Beteiligten aufgeteilt
    const split = e.participants.length ? e.participants : [e.payerId];
    const parts = allocate(cents(e.amount), split.map(() => 1));
    add(paid, e.payerId, cents(e.amount));
    split.forEach((id, i) => {
      add(share, id, parts[i]);
      add(paidShare, id, parts[i]);
    });
  }

  const differences = new Map<string, number>();
  const persons: CostSplitPersonDto[] = users.map((userId) => {
    const s = share.get(userId) ?? 0;
    const p = paid.get(userId) ?? 0;
    const ps = paidShare.get(userId) ?? 0;
    const open = s - ps;
    const difference = p - ps;
    differences.set(userId, difference);
    // Sparziel: das Offene plus ein noch auszugleichender Betrag; zurückliegendes muss niemand sparen
    const target = Math.max(p >= ps ? open : s - p, 0);
    return {
      userId, share: fromCents(s), paid: fromCents(p), open: fromCents(open), difference: fromCents(difference),
      savingsTarget: fromCents(target), savingsRate: savingsRate(target, today, savingsDeadline), savingsDeadline,
    };
  });
  return { currency, today, persons, transfers: planTransfers(differences) };
}

/** Was von der Position im Formular auf jeden Teilnehmer entfällt (Reiserwährung) – leer ohne Betrag oder Anteil. */
export function splitPreview(form: CostItemForm, participants: string[]): Map<string, number> {
  const total = parseAmount(form.actual) ?? parseAmount(form.estimate);
  if (total === null || participants.length === 0) return new Map();
  const weights = form.splitMode === 'SHARES'
    ? participants.map((id) => Number(form.weights[id]) || 0)
    : participants.map(() => 1);
  if (!weights.some((w) => w > 0)) return new Map();
  const parts = allocate(cents(total), weights);
  return new Map(participants.map((id, i) => [id, fromCents(parts[i])]));
}

export { MAX_WEIGHT };
