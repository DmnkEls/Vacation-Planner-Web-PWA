// Kosten je Buchung (#26): Summen einer Position, Formular-Übersetzung und Fristen – reine Funktionen,
// damit Mock-Backend und Oberfläche dieselben Regeln rechnen wie das Backend (BudgetSummary, CostItem).
import type { BudgetDto, CostCategory, CostItemDto, CostItemInput, PaymentInput, ShareDto, SplitMode } from '../api/client';
import { parseAmount } from './format';
import type { FieldError } from './formErrors';

export const COST_CATEGORIES = ['ACCOMMODATION', 'TRANSPORT', 'ACTIVITY', 'OTHER'] as const;
export const CATEGORY_LABELS: Record<CostCategory, string> = {
  ACCOMMODATION: 'Unterkunft',
  TRANSPORT: 'Anreise & Transport',
  ACTIVITY: 'Aktivitäten',
  OTHER: 'Sonstiges',
};
/** Titel der Position, die V1002 aus der alten Zahlungsbedingung angelegt hat (seit V1005 ohne Zusatz, #88). */
export const MIGRATED_TITLE = 'Veranstalter';
export const MAX_PAYMENTS = 20;
export const MAX_COST_ITEMS = 200;
/** Anteile (#27) sind ganze Zahlen von 1 bis 1000 – wie im Backend (CostDistribution.MAX_WEIGHT). */
export const MAX_WEIGHT = 1000;

/** Eine Position ohne die vom Server gerechneten Summen. */
export type CostItemBase = Omit<
  CostItemDto,
  'estimateInTripCurrency' | 'actualInTripCurrency' | 'totalInTripCurrency' | 'paidInTripCurrency'
    | 'openInTripCurrency' | 'nextDueDate' | 'nextDueAmountInTripCurrency'
>;

/** Rechnet einen Betrag mit dem Kurs in die Reiserwährung um – auf Cent, wie das Backend. */
export function inTripCurrency(amount: number, rate: number): number {
  return Math.round(amount * rate * 100) / 100;
}

/**
 * Eine Position mit allen Summen in Reiserwährung: geleistet, offen und die nächste fällige Zahlung. Zahlungen
 * werden in der Währung der Position summiert und dann einmal umgerechnet – einzeln gerundet ließen zwei
 * Teilzahlungen, die zusammen den Betrag ergeben, sonst einen Cent offen (rechnet das Backend genauso).
 */
export function withTotals(item: CostItemBase): CostItemDto {
  const rate = item.exchangeRate;
  const paid = inTripCurrency(item.payments.filter((p) => p.paidOn !== null).reduce((sum, p) => sum + p.amount, 0), rate);
  const estimateInTripCurrency = item.estimate === null ? 0 : inTripCurrency(item.estimate, rate);
  const actualInTripCurrency = item.actual === null ? null : inTripCurrency(item.actual, rate);
  const totalInTripCurrency = actualInTripCurrency ?? estimateInTripCurrency;
  const open = item.payments.filter((p) => p.paidOn === null).sort((a, b) => a.date.localeCompare(b.date));
  const nextDueDate = open.length > 0 ? open[0].date : null;
  return {
    ...item,
    estimateInTripCurrency,
    actualInTripCurrency,
    totalInTripCurrency,
    paidInTripCurrency: paid,
    openInTripCurrency: Math.max(Math.round((totalInTripCurrency - paid) * 100) / 100, 0),
    nextDueDate,
    nextDueAmountInTripCurrency: open.length > 0
      ? inTripCurrency(open.filter((p) => p.date === nextDueDate).reduce((sum, p) => sum + p.amount, 0), rate)
      : null,
  };
}

/** Die Summen einer Reise wie das Backend: alles in Reiserwährung, Kategorien nur, wenn es Positionen gibt. */
export function summarize(items: CostItemBase[]): BudgetDto {
  const sorted = [...items].sort((a, b) => a.position - b.position).map(withTotals);
  const totalsOf = (list: CostItemDto[]) => ({
    estimated: list.reduce((s, i) => s + i.estimateInTripCurrency, 0),
    booked: list.reduce((s, i) => s + (i.actualInTripCurrency ?? 0), 0),
    total: list.reduce((s, i) => s + i.totalInTripCurrency, 0),
    paid: list.reduce((s, i) => s + i.paidInTripCurrency, 0),
    open: list.reduce((s, i) => s + i.openInTripCurrency, 0),
  });
  const round = (t: ReturnType<typeof totalsOf>) => Object.fromEntries(Object.entries(t).map(([k, v]) => [k, Math.round(v * 100) / 100])) as ReturnType<typeof totalsOf>;
  const total = round(totalsOf(sorted));
  const categories = COST_CATEGORIES
    .map((category) => ({ category, ...round(totalsOf(sorted.filter((i) => i.category === category))) }))
    .filter((c) => sorted.some((i) => i.category === c.category));
  return { items: sorted, total, categories };
}

export interface PaymentForm { id?: string; date: string; amount: string; paid: boolean; paidOn: string; paidBy: string }
export interface CostItemForm {
  category: CostCategory; title: string;
  estimate: string; actual: string; bookedBy: string;
  currency: string; exchangeRate: string;
  payments: PaymentForm[];
  /** Verteilung (#27): gleichmäßig oder Anteile je Teilnehmer (Text, leer = trägt nichts). */
  splitMode: SplitMode; weights: Record<string, string>;
}

export function emptyForm(tripCurrency: string, today: string): CostItemForm {
  return { category: 'ACCOMMODATION', title: '', estimate: '', actual: '', bookedBy: '', currency: tripCurrency, exchangeRate: '',
    payments: [{ date: today, amount: '', paid: false, paidOn: today, paidBy: '' }],
    splitMode: 'EQUAL', weights: {} };
}

export function formOf(item: CostItemDto): CostItemForm {
  return {
    category: item.category, title: item.title,
    estimate: item.estimate === null ? '' : String(item.estimate), actual: item.actual === null ? '' : String(item.actual),
    bookedBy: item.bookedBy ?? '', currency: item.currency,
    exchangeRate: item.exchangeRate === 1 ? '' : String(item.exchangeRate),
    payments: item.payments.map((p) => ({ id: p.id, date: p.date, amount: String(p.amount), paid: p.paidOn !== null, paidOn: p.paidOn ?? '', paidBy: p.paidBy ?? '' })),
    splitMode: item.splitMode ?? 'EQUAL',
    weights: Object.fromEntries((item.shares ?? []).map((s) => [s.userId, String(s.weight)])),
  };
}

/** Die Zahlungen einer Position als Request-Körper (Ids mitgeben, damit „bezahlt“ erhalten bleibt). */
export function paymentInputs(item: CostItemDto): PaymentInput[] {
  return item.payments.map((p) => ({ id: p.id, date: p.date, amount: p.amount, paidOn: p.paidOn, paidBy: p.paidBy }));
}

/** `field`: das Feld mit dem Fehler – die Ansicht springt dorthin. */
export type FormResult = { input: CostItemInput; error?: undefined } | { input?: undefined; error: string; field: string };

/** Ein Betragsfeld: leer heißt „nicht angegeben“, sonst muss ein Betrag größer als 0 dastehen. */
function amountOrError(text: string, message: string): number | null | string {
  if (!text.trim()) return null;
  const amount = parseAmount(text);
  return amount === null || amount <= 0 ? message : amount;
}

/** Prüft das Formular mit den Regeln und Meldungen des Backends, bevor es abgeschickt wird. */
export function toInput(form: CostItemForm, tripCurrency: string): FormResult {
  const title = form.title.trim();
  if (!title) return { error: 'Der Titel fehlt.', field: 'title' };
  if (title.length > 255) return { error: 'Der Titel darf höchstens 255 Zeichen lang sein.', field: 'title' };
  const currency = form.currency.trim().toUpperCase() || tripCurrency;
  if (!/^[A-Z]{3}$/.test(currency)) return { error: 'Währung als ISO-4217-Code angeben, z. B. EUR.', field: 'currency' };
  let exchangeRate = 1;
  if (currency === tripCurrency) {
    if (form.exchangeRate.trim() && parseAmount(form.exchangeRate) !== 1) {
      return { error: 'Ein Betrag in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.', field: 'exchangeRate' };
    }
  } else {
    const rate = parseAmount(form.exchangeRate);
    if (rate === null) return { error: `Für einen Betrag in ${currency} fehlt der Kurs: 1 ${currency} = ? ${tripCurrency}.`, field: 'exchangeRate' };
    if (rate <= 0) return { error: 'Der Kurs muss größer als 0 sein.', field: 'exchangeRate' };
    exchangeRate = rate;
  }
  const estimate = amountOrError(form.estimate, 'Der geschätzte Betrag muss größer als 0 sein.');
  if (typeof estimate === 'string') return { error: estimate, field: 'estimate' };
  const actual = amountOrError(form.actual, 'Der gebuchte Betrag muss größer als 0 sein.');
  if (typeof actual === 'string') return { error: actual, field: 'actual' };
  if (estimate === null && actual === null) return { error: 'Die Position braucht einen geschätzten oder einen gebuchten Betrag.', field: 'estimate' };
  if (form.bookedBy && actual === null) return { error: '„Gebucht von“ gehört zu einer gebuchten Position mit Ist-Betrag.', field: 'actual' };
  if (form.payments.length > MAX_PAYMENTS) return { error: `Höchstens ${MAX_PAYMENTS} Zahlungen je Position.`, field: 'payments' };
  const payments: PaymentInput[] = [];
  for (const [i, p] of form.payments.entries()) {
    // Eine Zeile ohne Betrag, die nicht als bezahlt markiert ist, ist keine Zahlung (auch nicht mit vorbelegtem Datum).
    if (!p.amount.trim() && !p.paid) continue;
    if (!p.date) return { error: 'Eine Zahlung braucht ein Datum.', field: `payment-${i}-date` };
    const amount = amountOrError(p.amount, 'Der Betrag einer Zahlung muss größer als 0 sein.');
    if (amount === null || typeof amount === 'string') return { error: 'Der Betrag einer Zahlung muss größer als 0 sein.', field: `payment-${i}-amount` };
    if (p.paid && !p.paidBy) return { error: 'Wenn eine Zahlung als bezahlt markiert ist, fehlt „bezahlt von“.', field: `payment-${i}-paidBy` };
    if (p.paid && !p.paidOn) return { error: 'Wenn eine Zahlung als bezahlt markiert ist, fehlt das Datum der Zahlung.', field: `payment-${i}-paidOn` };
    payments.push({ id: p.id, date: p.date, amount, paidOn: p.paid ? p.paidOn : null, paidBy: p.paid ? p.paidBy : null });
  }
  // Verteilung (#27): Anteile nur, wenn gewählt; leer gelassene Zeilen tragen nichts
  let split: Pick<CostItemInput, 'splitMode' | 'shares'> = {};
  if (form.splitMode === 'SHARES') {
    const shares: ShareDto[] = [];
    for (const [userId, text] of Object.entries(form.weights)) {
      if (!text.trim()) continue;
      const weight = Number(text.trim());
      if (!Number.isInteger(weight) || weight < 1 || weight > MAX_WEIGHT) {
        return { error: `Anteile sind ganze Zahlen von 1 bis ${MAX_WEIGHT}.`, field: `weight-${userId}` };
      }
      shares.push({ userId, weight });
    }
    if (!shares.length) return { error: 'Bei Anteilen braucht mindestens ein Teilnehmer einen Anteil.', field: 'split' };
    split = { splitMode: 'SHARES', shares };
  }
  return { input: {
    category: form.category, title, referenceType: null, referenceId: null,
    estimate, actual, currency, exchangeRate, bookedBy: form.bookedBy || null, payments, ...split,
  } };
}

/** Was im Formular noch fehlt oder nicht stimmt, je Feld: erst die fehlenden Pflichtangaben, dann der Rest. */
export function costItemErrors(form: CostItemForm, tripCurrency: string): FieldError[] {
  const missing: FieldError[] = [];
  if (!form.title.trim()) missing.push({ field: 'title', message: 'Trag ein, wofür das Geld ist.', missing: true });
  if (!form.estimate.trim() && !form.actual.trim()) {
    missing.push({ field: 'estimate', message: 'Trag einen der beiden Beträge ein.', missing: true });
  }
  if (missing.length) return missing;
  const result = toInput(form, tripCurrency);
  return result.input ? [] : [{ field: result.field, message: result.error }];
}

/** Die Position unverändert als Eingabe – zum Ersetzen und um eine Änderung rückgängig zu machen. */
export function costItemInput(item: CostItemDto): CostItemInput & { payments: PaymentInput[] } {
  return {
    category: item.category, title: item.title, referenceType: item.referenceType, referenceId: item.referenceId,
    estimate: item.estimate, actual: item.actual, currency: item.currency, exchangeRate: item.exchangeRate, bookedBy: item.bookedBy,
    // die Verteilung mitgeben: die Position wird als Ganzes ersetzt, ohne sie wäre sie wieder gleichmäßig
    splitMode: item.splitMode ?? 'EQUAL', shares: (item.shares ?? []).map((s) => ({ userId: s.userId, weight: s.weight })),
    payments: item.payments.map((p) => ({ id: p.id, date: p.date, amount: p.amount, paidOn: p.paidOn, paidBy: p.paidBy })),
  };
}

/** Markiert eine offene Zahlung als geleistet; alles andere an der Position bleibt, wie es ist. */
export function markPaymentPaid(item: CostItemDto, paymentId: string, paidOn: string, paidBy: string): CostItemInput | null {
  if (!item.payments.some((p) => p.id === paymentId && p.paidOn === null)) return null;
  const input = costItemInput(item);
  return { ...input, payments: input.payments.map((p) => (p.id === paymentId ? { ...p, paidOn, paidBy } : p)) };
}

/** Markiert die nächste fällige offene Zahlung als geleistet. */
export function markNextPaymentPaid(item: CostItemDto, paidOn: string, paidBy: string): CostItemInput | null {
  const next = item.payments.filter((p) => p.paidOn === null).sort((a, b) => a.date.localeCompare(b.date))[0];
  return next ? markPaymentPaid(item, next.id, paidOn, paidBy) : null;
}

/** Eine offene Zahlung einer Kostenposition; `index`/`count` unterscheiden gleichnamige Zeilen (mehrere Raten einer Position). */
export interface OpenPayment {
  paymentId: string; itemId: string; title: string; index: number; count: number;
  date: string; amount: number; currency: string; amountInTripCurrency: number;
}

/** Was zu tun ist: „300,00 € an den Veranstalter“, „138,00 € für Surfkurs“. */
export function paymentTask(amount: string, title: string): string {
  return title === MIGRATED_TITLE ? `${amount} an den ${title}` : `${amount} für ${title}`;
}

/** Alle offenen Zahlungen einer Reise nach Fälligkeit – die Übersicht zeigt sie als anstehende Zahlungen. */
export function openPayments(budget: BudgetDto): OpenPayment[] {
  return budget.items
    .flatMap((item) => item.payments.flatMap((p, i) => (p.paidOn === null ? [{
      paymentId: p.id, itemId: item.id, title: item.title, index: i + 1, count: item.payments.length,
      date: p.date, amount: p.amount, currency: item.currency,
      amountInTripCurrency: inTripCurrency(p.amount, item.exchangeRate),
    }] : [])))
    .sort((a, b) => a.date.localeCompare(b.date));
}
