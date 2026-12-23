// Unterkunfts-Optionen (#19): Preisregeln und Vergleich – dieselben Regeln wie das Backend
// (OptionPrice): kaufmännisch auf Cent gerundet, Fremdwährung nur mit erfasstem Kurs, kein Kursabruf.
// Dazu die Unterbringung gebuchter Unterkünfte (#20): Zeitraum mit Uhrzeit, Lücken und Reihenfolge –
// gespiegelt aus StayDetails und AccommodationService.

// Nur Typen aus dem API-Client: die Regeln bleiben auch ohne Browser lauffähig (Tests, Node).
import type {
  AccommodationOptionDto, AccommodationOptionInput, Board, OptionStatus, PriceUnit,
  PortCallDto, StayDetailsDto, StayDetailsInput, TripDto,
} from '../api/client';
import { addDays } from './calendar';
import { formatRange } from './format';
import { FieldProblem } from './formErrors';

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
  'JPY', 'CAD', 'AUD', 'NZD', 'THB', 'AED', 'MXN',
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
    throw new FieldProblem('nights', 'Die Anzahl der Nächte muss zwischen 1 und 365 liegen.');
  }
  if (input.amount != null && input.amount <= 0) throw new FieldProblem('amount', 'Der Preis muss größer als 0 sein.');
  const given = (input.currency ?? '').trim().toUpperCase();
  if (given && !/^[A-Z]{3}$/.test(given)) throw new FieldProblem('currency', 'Währung als ISO-4217-Code angeben, z. B. EUR.');
  const currency = given || tripCurrency;
  const rate = input.exchangeRate ?? null;
  if (rate != null && rate <= 0) throw new FieldProblem('exchangeRate', 'Der Kurs muss größer als 0 sein.');
  if (currency === tripCurrency) {
    if (rate != null && rate !== 1) {
      throw new FieldProblem('exchangeRate', 'Ein Preis in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
    }
    return { currency, exchangeRate: 1 };
  }
  if (rate == null) {
    throw new FieldProblem('exchangeRate', `Für einen Preis in ${currency} fehlt der Kurs: 1 ${currency} = ? ${tripCurrency}.`);
  }
  return { currency, exchangeRate: rate };
}

/** Sortierung des Vergleichs: Preise in Reiserwährung, Fristen, Name – und die gespeicherte Reihenfolge (#20). */
export type SortKey = 'name' | 'pricePerNight' | 'priceTotal' | 'freeCancellationUntil' | 'position';
export type SortDir = 'asc' | 'desc';

export const SORT_LABELS: Record<SortKey, string> = {
  priceTotal: 'Gesamtpreis',
  pricePerNight: 'Preis je Nacht',
  freeCancellationUntil: 'Stornierfrist',
  name: 'Name',
  position: 'Reihenfolge',
};

function sortValue(o: AccommodationOptionDto, key: SortKey): string | number | null {
  switch (key) {
    case 'name': return o.name;
    case 'pricePerNight': return o.pricePerNightInTripCurrency;
    case 'priceTotal': return o.priceTotalInTripCurrency;
    case 'freeCancellationUntil': return o.freeCancellationUntil;
    case 'position': return o.position;
  }
}

/**
 * Verworfene zuletzt; sonst nach dem gewählten Feld in Reiserwährung, fehlende Werte am Ende; gleiche
 * Werte in Anlegereihenfolge. Ausnahme „Reihenfolge“ (#20): die gespeicherte Reihenfolge steht unverändert.
 */
export function sortOptions(options: AccommodationOptionDto[], key: SortKey, dir: SortDir): AccommodationOptionDto[] {
  if (key === 'position') {
    const ordered = byPosition(options);
    return dir === 'asc' ? ordered : ordered.reverse();
  }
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

// --- Unterbringung (#20): Zeitraum, Lücken, Reihenfolge ---

/** Gespeicherte Reihenfolge (Position, dann Anlegezeitpunkt) – wie findByTripId im Backend. */
export function byPosition(options: AccommodationOptionDto[]): AccommodationOptionDto[] {
  return [...options].sort((a, b) =>
    a.position - b.position || a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id));
}

/** Uhrzeit ohne Sekunden („15:00:00“ aus der Antwort wird „15:00“). */
export function timeText(time: string | null | undefined): string {
  return time ? time.slice(0, 5) : '';
}

/** Wahr, wenn der Aufenthalt die Nacht dieses Tages umfasst – der Check-out-Tag gehört nicht mehr dazu. */
export function stayCoversDay(stay: StayDetailsDto | null | undefined, isoDay: string): boolean {
  return !!stay?.checkInDate && !!stay.checkOutDate && isoDay >= stay.checkInDate && isoDay < stay.checkOutDate;
}

function moment(isoDate: string, time: string | null | undefined): number {
  const [y, mo, d] = isoDate.slice(0, 10).split('-').map(Number);
  const [h, mi] = (time ? timeText(time).split(':').map(Number) : [0, 0]);
  return Date.UTC(y, mo - 1, d, h, mi);
}

/**
 * Wahr, wenn sich beide Zeiträume schneiden – mit Uhrzeit verglichen wie im Backend (StayDetails.overlaps):
 * Auschecken um 11 Uhr und Einchecken am selben Tag um 15 Uhr ist keine Überschneidung.
 */
export function staysOverlap(a: StayDetailsDto | null | undefined, b: StayDetailsDto | null | undefined): boolean {
  if (!a?.checkInDate || !a.checkOutDate || !b?.checkInDate || !b.checkOutDate) return false;
  return moment(a.checkInDate, a.checkInTime) < moment(b.checkOutDate, b.checkOutTime)
    && moment(a.checkOutDate, a.checkOutTime) > moment(b.checkInDate, b.checkInTime);
}

/** Zeitraum einer Unterkunft: „20. Mai – 23. Mai 2027“, mit Uhrzeiten „… · Check-in 15:00, Check-out 11:00“. */
export function stayLabel(stay: StayDetailsDto | null | undefined, separator = ' · '): string | null {
  if (!stay?.checkInDate || !stay.checkOutDate) return null;
  const times = [
    stay.checkInTime ? `Check-in ${timeText(stay.checkInTime)}` : null,
    stay.checkOutTime ? `Check-out ${timeText(stay.checkOutTime)}` : null,
  ].filter(Boolean);
  const range = formatRange(stay.checkInDate, stay.checkOutDate);
  return times.length ? `${range}${separator}${times.join(', ')}` : range;
}

/** Eine Station der Reise: zusammenhängende Nächte mit derselben gebuchten Unterkunft oder ohne. */
export interface StaySegment {
  /** Erster Reisetag der Station (erste Nacht). */
  from: string;
  /** Tag nach der letzten Nacht – Check-out oder Abreisetag; gehört selbst nicht mehr zur Station. */
  to: string;
  nights: number;
  /** Die für diese Nächte gebuchte Unterkunft; null = ohne Unterkunft (unterwegs oder noch offen). */
  option: AccommodationOptionDto | null;
}

/**
 * Stationen der Reise von Anfang bis Tag vor dem Ende: Folgt ein Reisetag auf den nächsten und gilt
 * dafür dieselbe gebuchte Unterkunft, gehören sie zusammen. `to` ist wie das Reiseende der Tag nach der
 * letzten Nacht, damit die Anzeige zum Check-out passt. Ohne Reisezeitraum gibt es keine Stationen.
 */
export function staySegments(
  trip: Pick<TripDto, 'startDate' | 'endDate'> | null | undefined,
  options: AccommodationOptionDto[],
): StaySegment[] {
  if (!trip?.startDate || !trip.endDate) return [];
  const booked = options.filter((o) => o.status === 'BOOKED' && !!o.stay?.checkInDate && !!o.stay.checkOutDate);
  const segments: StaySegment[] = [];
  let current: StaySegment | null = null;
  for (let day = trip.startDate; day < trip.endDate; day = addDays(day, 1)) {
    const option = booked.find((o) => stayCoversDay(o.stay, day)) ?? null;
    if (current && (current.option?.id ?? null) === (option?.id ?? null)) {
      current.to = addDays(day, 1);
      current.nights += 1;
    } else {
      current = { from: day, to: addDays(day, 1), nights: 1, option };
      segments.push(current);
    }
  }
  return segments;
}

/** Räumt die Eingabe auf wie das Backend (StayDetails): Leerraum weg, Leeres als null; ganz leer → null. */
export function normalizeStay(input: StayDetailsInput | null | undefined): StayDetailsDto | null {
  const text = (v: unknown): string | null => (typeof v === 'string' && v.trim() ? v.trim() : null);
  const time = (v: unknown): string | null => { const t = text(v); return t ? timeText(t) : null; };
  const s: StayDetailsDto = {
    checkInDate: text(input?.checkInDate),
    checkInTime: time(input?.checkInTime),
    checkOutDate: text(input?.checkOutDate),
    checkOutTime: time(input?.checkOutTime),
    address: text(input?.address),
    bookingReference: text(input?.bookingReference),
    contactName: text(input?.contactName),
    contactPhone: text(input?.contactPhone),
    contactEmail: text(input?.contactEmail),
  };
  const calls = normalizePortCalls(input?.portCalls);
  if (calls.length) s.portCalls = calls;
  return Object.values(s).every((v) => v === null) ? null : s;
}

/** Hafenplan aufräumen wie das Backend (PortCall): nach Datum sortiert, Seetage ohne Koordinaten und Zeiten. */
export function normalizePortCalls(input: unknown): PortCallDto[] {
  if (!Array.isArray(input)) return [];
  const text = (v: unknown): string | null => (typeof v === 'string' && v.trim() ? v.trim() : null);
  const num = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null);
  return input
    .filter((c): c is Record<string, unknown> => !!c && typeof c === 'object' && typeof (c as { date?: unknown }).date === 'string')
    .map((c) => {
      const placeName = text(c.placeName);
      const lat = placeName ? num(c.latitude) : null;
      const lon = placeName ? num(c.longitude) : null;
      const arrival = placeName ? text(c.arrivalTime) : null;
      const departure = placeName ? text(c.departureTime) : null;
      return {
        date: (c.date as string).slice(0, 10),
        placeName,
        latitude: lat != null && lon != null ? lat : null,
        longitude: lat != null && lon != null ? lon : null,
        arrivalTime: arrival ? timeText(arrival) : null,
        departureTime: departure ? timeText(departure) : null,
      };
    })
    .sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0));
}

/** Prüft den Hafenplan wie das Backend (StayDetails/PortCall) und wirft mit dessen Text. */
export function checkPortCalls(stay: StayDetailsDto): void {
  const calls = stay.portCalls ?? [];
  if (!calls.length) return;
  if (!stay.checkInDate || !stay.checkOutDate) {
    throw new FieldProblem('stay', 'Ein Hafenplan braucht den Zeitraum der Kreuzfahrt (Check-in und Check-out).');
  }
  const seen = new Set<string>();
  for (const c of calls) {
    if (seen.has(c.date)) throw new FieldProblem(`port-${c.date}`, `Der ${germanDate(c.date)} steht zweimal im Hafenplan.`);
    seen.add(c.date);
    if (c.date < stay.checkInDate || c.date > stay.checkOutDate) {
      throw new FieldProblem(`port-${c.date}`, `Der ${germanDate(c.date)} liegt nicht im Zeitraum der Kreuzfahrt.`);
    }
    if (c.arrivalTime && c.departureTime && c.departureTime <= c.arrivalTime) {
      throw new FieldProblem(`port-${c.date}-departure`, `Am ${germanDate(c.date)} muss die Abfahrt nach der Ankunft liegen.`);
    }
  }
}

/** Datum wie im Backend (DateTimeFormatter „dd.MM.yyyy“), für Meldungen, die den Reisezeitraum nennen. */
function germanDate(isoDate: string): string {
  const [y, mo, d] = isoDate.slice(0, 10).split('-');
  return `${d}.${mo}.${y}`;
}

/**
 * Prüft die Unterbringung wie das Backend (StayDetails und AccommodationService) und wirft mit dessen
 * Text. Gebuchte Unterkünfte brauchen Check-in und Check-out im Reisezeitraum, ohne Überschneidung mit
 * einer anderen gebuchten Unterkunft. Liefert die aufgeräumten Angaben – null, wenn nichts erfasst ist.
 */
export function checkedStay(
  input: StayDetailsInput | null | undefined,
  context: {
    trip: Pick<TripDto, 'startDate' | 'endDate'> | null | undefined;
    /** Die anderen gebuchten Unterkünfte der Reise */
    bookedOthers: AccommodationOptionDto[];
    booked: boolean;
  },
): StayDetailsDto | null {
  const s = normalizeStay(input);
  const inDate = s?.checkInDate ?? null;
  const outDate = s?.checkOutDate ?? null;
  if ((inDate === null) !== (outDate === null)) {
    throw new FieldProblem('stay', 'Check-in und Check-out gehören zusammen – trag beide Daten ein.');
  }
  if (inDate && outDate && outDate <= inDate) throw new FieldProblem('stay', 'Der Check-out muss nach dem Check-in liegen.');
  if (s) checkPortCalls(s);
  if (!context.booked) return s;
  if (!inDate || !outDate || !s) {
    throw new FieldProblem('stay', 'Gebuchte Unterkünfte brauchen Check-in und Check-out – sonst ist nicht klar, welche Unterkunft wann gilt.');
  }
  const { trip } = context;
  if (trip?.startDate && trip?.endDate && (inDate < trip.startDate || outDate > trip.endDate)) {
    throw new FieldProblem('stay', `Der Zeitraum liegt nicht im Reisezeitraum (${germanDate(trip.startDate)} bis ${germanDate(trip.endDate)}).`);
  }
  const other = context.bookedOthers.find((o) => staysOverlap(o.stay, s));
  if (other) {
    throw new FieldProblem('stay', `Der Zeitraum überschneidet sich mit der gebuchten Unterkunft „${other.name}“ – eine Nacht wohnt man nur an einem Ort.`);
  }
  return s;
}

/**
 * IDs in der neuen Reihenfolge, wenn `id` in der gespeicherten Reihenfolge eine Stelle nach vorn (-1)
 * oder hinten (+1) wandert; null, wenn es dort nichts zum Tauschen gibt (am Rand oder nicht dabei).
 */
export function movedOrder(options: AccommodationOptionDto[], id: string, direction: -1 | 1): string[] | null {
  const ids = byPosition(options).map((o) => o.id);
  const from = ids.indexOf(id);
  const to = from + direction;
  if (from < 0 || to < 0 || to >= ids.length) return null;
  [ids[from], ids[to]] = [ids[to], ids[from]];
  return ids;
}
