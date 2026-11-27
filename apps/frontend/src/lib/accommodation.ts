// Unterkunfts-Optionen (#19): Preisregeln und Vergleich – dieselben Regeln wie das Backend
// (OptionPrice): kaufmännisch auf Cent gerundet, Fremdwährung nur mit erfasstem Kurs, kein Kursabruf.

import type {
  AccommodationOptionDto, AccommodationOptionInput, Board, OptionStatus, PriceUnit,
} from '../api/client';

export const OPTION_STATUSES: readonly OptionStatus[] = ['WATCHING', 'FAVORITE', 'DISCARDED', 'BOOKED'];

export const OPTION_STATUS_LABELS: Record<OptionStatus, string> = {
  WATCHING: 'Im Blick',
  FAVORITE: 'Favorit',
  DISCARDED: 'Verworfen',
  BOOKED: 'Gebucht',
};

export const BOARD_LABELS: Record<Board, string> = {
  NONE: 'Ohne Verpflegung',
  BREAKFAST: 'Frühstück',
  HALF_BOARD: 'Halbpension',
  FULL_BOARD: 'Vollpension',
  ALL_INCLUSIVE: 'All inclusive',
};

export const PRICE_UNIT_LABELS: Record<PriceUnit, string> = { TOTAL: 'gesamt', PER_NIGHT: 'je Nacht' };

/** Auswahl für das Währungsfeld; die Reiserwährung steht in der Ansicht immer voran. */
export const COMMON_CURRENCIES: readonly string[] = [
  'EUR', 'CHF', 'NOK', 'SEK', 'DKK', 'GBP', 'USD', 'CZK', 'PLN', 'HUF', 'TRY',
];

/**
 * Betrag in Cent, kaufmännisch gerundet. Rechnen über die Dezimaldarstellung: `1.005 * 100` ist im
 * Binärsystem 100.4999…, das Backend (BigDecimal, HALF_UP) rechnet daraus aber 1.01.
 */
export function toCents(amount: number): number {
  if (!Number.isFinite(amount)) return 0;
  if (Math.abs(amount) >= 1e15 || Math.abs(amount) < 1e-6) return Math.round(amount * 100);
  return Math.floor(Number(`${amount}e2`) + 0.5);
}

/** Kurs als Zahl: „0,085“ oder „1,1“; ungültig oder ≤ 0 → null. */
export function parseRate(text: string): number | null {
  const t = text.trim().replace(/\s/g, '').replace(',', '.');
  if (!/^\d+(\.\d{1,6})?$/.test(t)) return null;
  const n = Number(t);
  return n > 0 ? n : null;
}

/** Preis je Nacht und gesamt in der erfassten Währung, in Cent; ohne Betrag oder Nächte bleibt offen, was nicht bekannt ist. */
export function priceCents(
  amount: number | null | undefined, unit: PriceUnit | null | undefined, nights: number | null | undefined,
): { perNight: number | null; total: number | null } {
  if (amount == null) return { perNight: null, total: null };
  const cents = toCents(amount);
  const perNightGiven = (unit ?? 'TOTAL') === 'PER_NIGHT';
  if (nights == null) return perNightGiven ? { perNight: cents, total: null } : { perNight: null, total: cents };
  return perNightGiven
    ? { perNight: cents, total: cents * nights }
    // Gesamtpreis durch Nächte, kaufmännisch: floor(cents / nights + 0,5) – nur ganze Zahlen, kein Binärrauschen
    : { perNight: Math.floor((cents * 2 + nights) / (nights * 2)), total: cents };
}

/** Rechnet Cent mit dem erfassten Kurs in die Reiserwährung um (kaufmännisch, wie das Backend). */
export function convertCents(valueCents: number, rate: number): number {
  if (rate === 1) return valueCents;
  const m = /^(\d+)(?:\.(\d+))?$/.exec(`${rate}`);
  if (!m) return toCents((valueCents / 100) * rate);
  const scale = (m[2] ?? '').length;
  const unit = 10 ** scale;
  const digits = Number(m[1] + (m[2] ?? ''));
  // cents × Kurs, kaufmännisch: floor(cents × digits / 10^scale + 0,5); erst jenseits sicherer Ganzzahlen in Fließkomma
  return valueCents * digits < Number.MAX_SAFE_INTEGER / 4
    ? Math.floor((valueCents * digits * 2 + unit) / (unit * 2))
    : toCents((valueCents / 100) * rate);
}

type PriceFields = Pick<AccommodationOptionDto, 'amount' | 'priceUnit' | 'nights' | 'exchangeRate'>;
export type ComputedPrices = Pick<
  AccommodationOptionDto, 'pricePerNight' | 'priceTotal' | 'pricePerNightInTripCurrency' | 'priceTotalInTripCurrency'
>;

/** Die vier Vergleichsbeträge einer Option, wie sie das Backend ausrechnet. */
export function computePrices(o: PriceFields): ComputedPrices {
  const { perNight, total } = priceCents(o.amount, o.priceUnit, o.nights);
  const rate = o.exchangeRate ?? 1;
  return {
    pricePerNight: perNight === null ? null : perNight / 100,
    priceTotal: total === null ? null : total / 100,
    pricePerNightInTripCurrency: perNight === null ? null : convertCents(perNight, rate) / 100,
    priceTotalInTripCurrency: total === null ? null : convertCents(total, rate) / 100,
  };
}

/** Ergänzt eine Option um die Vergleichsbeträge (Mock-Backend). */
export function withPrices(
  o: Omit<AccommodationOptionDto, keyof ComputedPrices>,
): AccommodationOptionDto {
  return { ...o, ...computePrices(o) };
}

/**
 * Prüft die Preiseingabe wie das Backend und liefert Währung und Kurs. Fehlt die Währung, gilt die
 * Reiserwährung (Kurs 1); eine Fremdwährung braucht einen erfassten Kurs. Wirft mit dem Text des Backends.
 */
export function checkedPrice(
  input: Pick<AccommodationOptionInput, 'amount' | 'priceUnit' | 'nights' | 'currency' | 'exchangeRate'>,
  tripCurrency: string,
): { currency: string; exchangeRate: number } {
  const nights = input.nights ?? null;
  if (nights != null && (!Number.isInteger(nights) || nights < 1 || nights > 365)) {
    throw new Error('Die Anzahl der Nächte muss zwischen 1 und 365 liegen.');
  }
  if (input.amount != null && input.amount <= 0) throw new Error('Der Preis muss größer als 0 sein.');
  const given = (input.currency ?? '').trim().toUpperCase();
  if (given && !/^[A-Z]{3}$/.test(given)) throw new Error('Währung als ISO-4217-Code angeben, z. B. EUR.');
  const currency = given || tripCurrency;
  const rate = input.exchangeRate ?? null;
  if (rate != null && rate <= 0) throw new Error('Der Kurs muss größer als 0 sein.');
  if (currency === tripCurrency) {
    if (rate != null && rate !== 1) {
      throw new Error('Ein Preis in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
    }
    return { currency, exchangeRate: 1 };
  }
  if (rate == null) {
    throw new Error(`Für einen Preis in ${currency} fehlt der Kurs: 1 ${currency} = ? ${tripCurrency}.`);
  }
  return { currency, exchangeRate: rate };
}

/** Sortierung des Vergleichs: Preise in Reiserwährung, Fristen, Name. */
export type SortKey = 'name' | 'pricePerNight' | 'priceTotal' | 'freeCancellationUntil';
export type SortDir = 'asc' | 'desc';

export const SORT_LABELS: Record<SortKey, string> = {
  priceTotal: 'Gesamtpreis',
  pricePerNight: 'Preis je Nacht',
  freeCancellationUntil: 'Stornierfrist',
  name: 'Name',
};

function sortValue(o: AccommodationOptionDto, key: SortKey): string | number | null {
  switch (key) {
    case 'name': return o.name;
    case 'pricePerNight': return o.pricePerNightInTripCurrency;
    case 'priceTotal': return o.priceTotalInTripCurrency;
    case 'freeCancellationUntil': return o.freeCancellationUntil;
  }
}

/** Verworfene zuletzt; sonst nach dem gewählten Feld in Reiserwährung, fehlende Werte am Ende; gleiche Werte in Anlegereihenfolge. */
export function sortOptions(options: AccommodationOptionDto[], key: SortKey, dir: SortDir): AccommodationOptionDto[] {
  const sign = dir === 'asc' ? 1 : -1;
  return [...options].sort((a, b) => {
    const discarded = Number(a.status === 'DISCARDED') - Number(b.status === 'DISCARDED');
    if (discarded) return discarded;
    const va = sortValue(a, key);
    const vb = sortValue(b, key);
    if (va === null && vb === null) return 0;
    if (va === null) return 1;
    if (vb === null) return -1;
    const c = typeof va === 'string' ? va.localeCompare(vb as string) : va - (vb as number);
    return c * sign;
  });
}

export function statusChipClass(status: OptionStatus): string {
  switch (status) {
    case 'FAVORITE': return 'chip-accent';
    case 'BOOKED': return 'chip-booked';
    case 'DISCARDED': return 'chip-archived';
    default: return '';
  }
}
