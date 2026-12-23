// Strecken (#21): Anreise, Abreise und Wege unterwegs – reine Hilfsfunktionen für Ansicht, Formular und Mock.
// Die Fachregeln und Meldungen spiegeln das Backend (Route, RouteCost, ItineraryService). Zeiten stehen als
// Ortszeit mit Zone („2027-06-14T09:30:00+02:00“); der Tagesplan führt jede Strecke an ihrem Abfahrts- und
// Ankunftstag, je Kalendertag am Ort.
import type { CarKind, FlightStatusDto, RouteCostDto, RouteDto, RouteInput, RoutePlaceDto, RoutePlaceInput, TravelMode } from '../api/client';
import { formatMoney, joinPlace, parseAmount } from './format';
import type { FieldError } from './formErrors';
import { parseRate } from './accommodation';

export const TRAVEL_MODES: readonly TravelMode[] = ['CAR', 'TRAIN', 'FLIGHT', 'FERRY', 'OTHER'];

export const MODE_LABELS: Record<TravelMode, string> = {
  CAR: 'Auto',
  TRAIN: 'Bahn',
  FLIGHT: 'Flug',
  FERRY: 'Schiff',
  OTHER: 'Sonstiges',
};

const OFFSET_TIME = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?(Z|[+-]\d{2}:\d{2})?$/;

/** Zone einer Zeitangabe in Minuten gegen UTC: „+02:00“ → 120, „-04:00“ → −240; „Z“ oder ohne Zone → 0. */
export function offsetMinutes(iso: string): number {
  const zone = OFFSET_TIME.exec(iso)?.[7];
  if (!zone || zone === 'Z') return 0;
  const minutes = Number(zone.slice(1, 3)) * 60 + Number(zone.slice(4, 6));
  return zone[0] === '-' ? -minutes : minutes;
}

/** Zeitpunkt in Millisekunden seit 1970 – aus Ortszeit und Zone der Angabe, unabhängig von der Browser-Zone. */
export function instant(iso: string): number {
  const m = OFFSET_TIME.exec(iso);
  if (!m) return Number.NaN;
  const utc = Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]), Number(m[4]), Number(m[5]), Number(m[6] ?? 0));
  return utc - offsetMinutes(iso) * 60_000;
}

/** Ortszeit am Platz, wie die Uhr dort steht („09:30“) – aus der Angabe mit ihrer eigenen Zone. */
export function wallClock(iso: string): string {
  return /T(\d{2}:\d{2})/.exec(iso)?.[1] ?? '–';
}

/** Datumsteil einer Zeitangabe in ihrer eigenen Zone („2027-06-14“). */
export function wallDate(iso: string): string {
  return /^\d{4}-\d{2}-\d{2}/.exec(iso)?.[0] ?? '';
}

/** Reisedauer aus Abfahrt und Ankunft: „3 h 25 min“, unter einer Stunde „25 min“; ohne gültige Zeiten „–“. */
export function durationLabel(route: Pick<RouteDto, 'departureAt' | 'arrivalAt'>): string {
  const minutes = Math.round((instant(route.arrivalAt) - instant(route.departureAt)) / 60_000);
  if (!Number.isFinite(minutes) || minutes < 0) return '–';
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (!h) return `${m} min`;
  return m ? `${h} h ${m} min` : `${h} h`;
}

/** Ort einer Strecke: Name mit Stadt („Hamburg Hauptbahnhof, Hamburg“); ohne Name der Flughafencode. */
export function placeLabel(p: RoutePlaceDto): string {
  return joinPlace(p.name?.trim() || p.code, p.city);
}

/** So heißt eine Strecke: „Hamburg Airport, Hamburg → Lisbon …, Lisbon“. */
export function legLabel(r: Pick<RouteDto, 'from' | 'to'>): string {
  return `${placeLabel(r.from)} → ${placeLabel(r.to)}`;
}

/**
 * So steht ein Ort in der Liste: ein Flughafen aus dem Verzeichnis kurz mit Stadt und Code („Hamburg (HAM)“),
 * damit Start und Ziel auch auf dem Handy lesbar sind; alles andere wie `placeLabel`.
 */
export function listPlaceLabel(p: RoutePlaceDto): string {
  if (!p.resolved || !p.code) return placeLabel(p);
  return `${p.city?.trim() || p.name?.trim() || p.code} (${p.code})`;
}

/**
 * Kosten für die Anzeige: in der Reiserwährung; in Fremdwährung zusätzlich, wie sie erfasst wurden.
 * Ohne Kosten ein leerer Text.
 */
export function costLabel(cost: RouteCostDto | null, tripCurrency: string): string {
  if (!cost) return '';
  const own = formatMoney(cost.amount, cost.currency);
  return cost.currency === tripCurrency
    ? own
    : `${formatMoney(cost.amountInTripCurrency, tripCurrency)} · ${own} erfasst`;
}

// ---- Tagesplan ----

export interface RouteDay {
  /** Kalendertag („2027-06-14“), für den der Plan gilt. */
  day: string;
  routes: RouteDto[];
  /** erster Tag mit Strecken */
  isArrival: boolean;
  /** letzter Tag mit Strecken */
  isDeparture: boolean;
}

/**
 * Kalendertage, an denen die Strecke läuft: Abfahrts- und Ankunftstag nach Ortszeit und alles dazwischen,
 * aufsteigend. Liegt der Ankunftstag vor dem Abfahrtstag (über die Datumsgrenze), zählen beide. Kaputte
 * Angaben (kein Datum, mehr als ein Jahr) laufen wie eine Strecke am Abfahrtstag.
 */
export function daysOf(r: Pick<RouteDto, 'departureDay' | 'arrivalDay'>): string[] {
  const utc = (iso: string) => Date.UTC(Number(iso.slice(0, 4)), Number(iso.slice(5, 7)) - 1, Number(iso.slice(8, 10)));
  const a = utc(r.departureDay);
  const b = utc(r.arrivalDay);
  if (!Number.isFinite(a) || !Number.isFinite(b) || Math.abs(a - b) > 366 * 86_400_000) return [r.departureDay];
  const [from, to] = a <= b ? [a, b] : [b, a];
  const days: string[] = [];
  for (let t = from; t <= to; t += 86_400_000) days.push(new Date(t).toISOString().slice(0, 10));
  return days;
}

/** Läuft die Strecke an diesem Kalendertag (Abfahrt, Ankunft oder unterwegs)? So filtert `?on=` im Backend. */
export function isOnDay(r: Pick<RouteDto, 'departureDay' | 'arrivalDay'>, day: string): boolean {
  return daysOf(r).includes(day);
}

/**
 * Tagesplan: Jede Strecke steht an ihrem Abfahrts- und an ihrem Ankunftstag (und an den Tagen dazwischen),
 * Tage aufsteigend, die Strecken eines Tages nach Abfahrtszeit. Der erste Tag mit Strecken ist die Anreise,
 * der letzte die Abreise, dazwischen „Unterwegs“. Kennt man das Reiseende, gilt der letzte Tag nur als Abreise,
 * wenn er höchstens einen Tag davor liegt; sonst fehlt die Rückreise noch und er heißt „Unterwegs“.
 */
export function planDays(routes: readonly RouteDto[], tripEnd?: string | null): RouteDay[] {
  const byDay = new Map<string, RouteDto[]>();
  for (const r of routes) {
    for (const day of daysOf(r)) {
      const list = byDay.get(day);
      if (list) list.push(r);
      else byDay.set(day, [r]);
    }
  }
  const days = [...byDay.keys()].sort();
  return days.map((day, i) => ({
    day,
    routes: [...(byDay.get(day) ?? [])].sort((a, b) => instant(a.departureAt) - instant(b.departureAt)),
    isArrival: i === 0,
    isDeparture: i === days.length - 1 && nearEnd(day, tripEnd),
  }));
}

const dayNumber = (iso: string) => Date.UTC(Number(iso.slice(0, 4)), Number(iso.slice(5, 7)) - 1, Number(iso.slice(8, 10))) / 86_400_000;

/** Liegt der Tag höchstens einen Tag vor dem Reiseende (oder ist das Ende unbekannt)? */
function nearEnd(day: string, tripEnd?: string | null): boolean {
  if (!tripEnd) return true;
  const gap = dayNumber(tripEnd) - dayNumber(day);
  return !Number.isFinite(gap) || gap <= 1;
}

/** Hinweis, wenn die Strecken vor dem Reiseende aufhören: die Rückreise fehlt wohl noch. */
export function missingReturnHint(days: readonly RouteDay[], tripEnd: string | null | undefined, format: (iso: string) => string): string | null {
  const last = days[days.length - 1];
  if (!last || !tripEnd || nearEnd(last.day, tripEnd)) return null;
  return `Rückreise am ${format(tripEnd)} noch nicht eingetragen.`;
}

/** Überschrift eines Tages im Plan; An- und Abreise am selben Tag heißen zusammen „An- und Abreise“. */
export function dayKindLabel(day: RouteDay): string {
  if (day.isArrival && day.isDeparture) return 'An- und Abreise';
  return day.isArrival ? 'Anreise' : day.isDeparture ? 'Abreise' : 'Unterwegs';
}

export type RouteView = 'ALL' | 'ARRIVAL' | 'ON_THE_WAY' | 'DEPARTURE';

/** Ansichten „Anreise“, „Abreise“ und „Unterwegs“ je Tag. */
export const ROUTE_VIEWS: readonly { value: RouteView; label: string }[] = [
  { value: 'ALL', label: 'Alle' },
  { value: 'ARRIVAL', label: 'Anreise' },
  { value: 'ON_THE_WAY', label: 'Unterwegs' },
  { value: 'DEPARTURE', label: 'Abreise' },
];

export function inView(day: RouteDay, view: RouteView): boolean {
  if (view === 'ARRIVAL') return day.isArrival;
  if (view === 'DEPARTURE') return day.isDeparture;
  if (view === 'ON_THE_WAY') return !day.isArrival && !day.isDeparture;
  return true;
}

// ---- Formular ----

export interface RouteForm {
  /** Nur bei Verkehrsart Auto: Mietwagen oder eigenes Auto; leer = keine Angabe. */
  carKind: CarKind | '';
  mode: TravelMode;
  fromCode: string;
  fromName: string;
  fromCity: string;
  toCode: string;
  toName: string;
  toCity: string;
  /** Koordinaten aus der Adresssuche; leer, sobald der Name von Hand geändert wird. */
  fromAt: { latitude: number; longitude: number } | null;
  toAt: { latitude: number; longitude: number } | null;
  /** Ortszeit im Formular (datetime-local): „2027-06-14T09:30“ */
  departure: string;
  /** Ortszeit am Ziel (datetime-local) */
  arrival: string;
  /** Zeitversatz des Ziels gegenüber dem Start in Stunden; 0 = gleiche Zeitzone */
  shift: number;
  number: string;
  bookingReference: string;
  seat: string;
  luggage: string;
  amount: string;
  currency: string;
  exchangeRate: string;
  link: string;
  notes: string;
}

/** Leeres Formular; Währung der Kosten ist die Reiserwährung. */
export function emptyRouteForm(tripCurrency: string): RouteForm {
  return {
    mode: TRAVEL_MODES[0], carKind: '', fromCode: '', fromName: '', fromCity: '', toCode: '', toName: '', toCity: '', fromAt: null, toAt: null,
    departure: '', arrival: '', shift: 0,
    number: '', bookingReference: '', seat: '', luggage: '', amount: '', currency: tripCurrency || 'EUR', exchangeRate: '',
    link: '', notes: '',
  };
}

const LOCAL_TIME = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::\d{2})?$/;

/** Ortszeit einer gespeicherten Strecke (mit Zone) als Wert für das datetime-local-Feld („2027-06-14T09:30“). */
function localPart(iso: string): string {
  return OFFSET_TIME.test(iso) ? iso.slice(0, 16) : '';
}

/**
 * Formular aus einer gespeicherten Strecke: Ortszeiten wie am Platz, der Zeitversatz aus beiden Zonen.
 * Aufgelöste Flughäfen schickt das Formular wieder nur mit ihrem Code (das Backend löst neu auf).
 */
export function routeFormOf(r: RouteDto, tripCurrency: string): RouteForm {
  const own = (p: RoutePlaceDto): [string, string] => (p.resolved ? ['', ''] : [p.name ?? '', p.city ?? '']);
  const [fromName, fromCity] = own(r.from);
  const [toName, toCity] = own(r.to);
  const at = (p: RoutePlaceDto) => (!p.resolved && p.latitude != null && p.longitude != null
    ? { latitude: p.latitude, longitude: p.longitude } : null);
  return {
    ...emptyRouteForm(tripCurrency),
    mode: r.mode,
    carKind: r.carKind ?? '',
    fromCode: r.from.code ?? '', fromName, fromCity,
    toCode: r.to.code ?? '', toName, toCity,
    fromAt: at(r.from), toAt: at(r.to),
    departure: localPart(r.departureAt), arrival: localPart(r.arrivalAt),
    shift: (offsetMinutes(r.arrivalAt) - offsetMinutes(r.departureAt)) / 60,
    number: r.number ?? '', bookingReference: r.bookingReference ?? '', seat: r.seat ?? '', luggage: r.luggage ?? '',
    amount: r.cost ? String(r.cost.amount) : '', currency: r.cost?.currency ?? (tripCurrency || 'EUR'),
    exchangeRate: r.cost && r.cost.exchangeRate !== 1 ? String(r.cost.exchangeRate) : '',
    link: r.link ?? '', notes: r.notes ?? '',
  };
}

/** Zeitversatz des Ziels gegenüber dem Start in Stunden (halbstündige Schritte von −12 h bis +14 h). */
export const SHIFTS: readonly number[] = Array.from({ length: 53 }, (_, i) => -12 + i / 2);

export function shiftLabel(hours: number): string {
  if (hours === 0) return '0 h – gleiche Zeitzone';
  const text = new Intl.NumberFormat('de-DE', { maximumFractionDigits: 1 }).format(Math.abs(hours));
  return `${hours < 0 ? '−' : '+'}${text} h`;
}

/**
 * Ortszeit im Formular als Zeitangabe mit Zone: „2027-06-14T09:30“ mit 120 Minuten → „2027-06-14T09:30:00+02:00“.
 * Ungültige Ortszeit oder eine Zone außerhalb der Zeitzonen der Welt (−12 h bis +14 h gegen UTC) liefert null.
 */
export function toOffsetIso(local: string, offset: number): string | null {
  const m = LOCAL_TIME.exec(local);
  if (!m || !Number.isInteger(offset) || offset < -12 * 60 || offset > 14 * 60) return null;
  const abs = Math.abs(offset);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${m[1]}-${m[2]}-${m[3]}T${m[4]}:${m[5]}:00${offset < 0 ? '-' : '+'}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`;
}

/**
 * Zone des Browsers für eine Ortszeit in Minuten gegen UTC (Sommerzeit berücksichtigt). Die Zone wird
 * injiziert, damit Tests unabhängig vom Rechner rechnen können; im Browser: `browserZone`.
 */
export function zoneOffsetAt(local: string, zone: (ms: number) => number): number | null {
  const m = LOCAL_TIME.exec(local);
  if (!m) return null;
  const guess = Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]), Number(m[4]), Number(m[5]));
  const first = zone(guess);
  return zone(guess - first * 60_000);
}

/** Zone des Browsers zu einem Zeitpunkt (Millisekunden) in Minuten gegen UTC. */
export const browserZone = (ms: number): number => -new Date(ms).getTimezoneOffset();

/** `field`: das Feld mit dem Fehler – die Ansicht springt dorthin. */
export type RouteInputResult = { input: RouteInput; error: null } | { input: null; error: string; field: string };

const invalid = (error: string, field: string): RouteInputResult => ({ input: null, error, field });
const text = (s: string): string | null => (s.trim() ? s.trim() : null);
const NO_TIMES = 'Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.';
const NO_ZONE = 'Mit diesem Zeitversatz liegt das Ziel in keiner Zeitzone der Welt – bitte den Zeitversatz prüfen.';

/**
 * Formular als Request. Prüft, was das Backend mit 422 ablehnen würde, mit dessen Meldungen – so steht der
 * Fehler direkt am Formular statt als Antwort des Servers. Die Abfahrt gilt in der Zone des Browsers (der
 * Planende trägt ein, was bei ihm auf der Uhr steht), die Ankunft liegt um den Zeitversatz des Ziels daneben.
 */
export function toRouteInput(form: RouteForm, tripCurrency: string, zone: (ms: number) => number): RouteInputResult {
  const flight = form.mode === 'FLIGHT';
  const fromCode = form.fromCode.trim().toUpperCase();
  const toCode = form.toCode.trim().toUpperCase();
  if (flight) {
    if (!/^[A-Z]{3}$/.test(fromCode) || !/^[A-Z]{3}$/.test(toCode)) {
      return invalid('Ein Flughafencode hat 3 Buchstaben, z. B. HAM.', /^[A-Z]{3}$/.test(fromCode) ? 'to' : 'from');
    }
    if (fromCode === toCode) return invalid('Abflug und Ankunft sind derselbe Flughafen – bitte das Ziel prüfen.', 'to');
  }
  const fromName = form.fromName.trim();
  const fromCity = form.fromCity.trim();
  const toName = form.toName.trim();
  const toCity = form.toCity.trim();
  if (!flight && (!fromName || !toName)) {
    return invalid('Start und Ziel brauchen einen Namen – Adresse, Bahnhof oder Hafen.', fromName ? 'to' : 'from');
  }
  const departureOffset = zoneOffsetAt(form.departure, zone);
  if (departureOffset === null) return invalid(NO_TIMES, 'departureDate');
  if (!LOCAL_TIME.test(form.arrival)) return invalid(NO_TIMES, 'arrivalDate');
  const shift = Number.isFinite(form.shift) ? Math.round(form.shift * 60) : 0;
  const departureAt = toOffsetIso(form.departure, departureOffset);
  if (!departureAt) return invalid(NO_TIMES, 'departureDate');
  const arrivalAt = toOffsetIso(form.arrival, departureOffset + shift);
  // Die Ortszeit der Ankunft war gültig – hier fehlt eine Zone: Abfahrtszone und Zeitversatz ergeben zusammen keine
  // der Zeitzonen der Welt (−12 h bis +14 h gegen UTC).
  if (!arrivalAt) return invalid(NO_ZONE, 'shift');
  if (instant(arrivalAt) < instant(departureAt)) {
    return invalid('Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.', 'arrivalTime');
  }

  const amountText = form.amount.trim();
  let amount: number | null = null;
  let currency: string | null = null;
  let exchangeRate: number | null = null;
  if (amountText) {
    amount = parseAmount(amountText);
    if (amount === null) return invalid('Die Kosten müssen größer als 0 sein.', 'amount');
    const given = form.currency.trim().toUpperCase();
    if (given && !/^[A-Z]{3}$/.test(given)) return invalid('Währung als ISO-4217-Code angeben, z. B. EUR.', 'currency');
    currency = given || tripCurrency;
    const rate = form.exchangeRate.trim() ? parseRate(form.exchangeRate) : null;
    if (form.exchangeRate.trim() && rate === null) return invalid('Der Kurs muss größer als 0 sein.', 'exchangeRate');
    if (currency === tripCurrency) {
      if (rate !== null && rate !== 1) {
        return invalid('Kosten in Reiserwährung haben den Kurs 1 – ein abweichender Kurs passt nicht dazu.', 'exchangeRate');
      }
      exchangeRate = 1;
    } else {
      if (rate === null) return invalid(`Für Kosten in ${currency} fehlt der Kurs: 1 ${currency} = ? ${tripCurrency}.`, 'exchangeRate');
      exchangeRate = rate;
    }
  }
  const link = form.link.trim();
  if (link && !/^https?:\/\/\S+$/i.test(link)) return invalid('Der Link muss mit http:// oder https:// beginnen.', 'link');

  const place = (code: string, name: string, city: string, at: RouteForm['fromAt']): RoutePlaceInput =>
    flight ? { code, name: name || null, city: city || null } : { name, city: city || null, ...at };
  return {
    input: {
      mode: form.mode,
      carKind: form.mode === 'CAR' && form.carKind ? form.carKind : null,
      from: place(fromCode, fromName, fromCity, form.fromAt),
      to: place(toCode, toName, toCity, form.toAt),
      departureAt,
      arrivalAt,
      number: text(form.number),
      bookingReference: text(form.bookingReference),
      seat: text(form.seat),
      luggage: text(form.luggage),
      amount,
      currency,
      exchangeRate,
      link: text(form.link),
      notes: text(form.notes),
    },
    error: null,
  };
}

/**
 * Was im Formular noch fehlt oder nicht stimmt, je Feld. Fehlende Pflichtangaben kommen zuerst und alle auf einmal,
 * erst danach prüft `toRouteInput` den Rest.
 */
export function routeErrors(form: RouteForm, tripCurrency: string, zone: (ms: number) => number): FieldError[] {
  const flight = form.mode === 'FLIGHT';
  const [departureDate, departureTime] = form.departure.split('T');
  const [arrivalDate, arrivalTime] = form.arrival.split('T');
  const required: [field: string, value: string | undefined, message: string][] = [
    ['from', flight ? form.fromCode : form.fromName, flight ? 'Trag den Code des Abflughafens ein, z. B. HAM.' : 'Trag ein, wo die Strecke beginnt.'],
    ['to', flight ? form.toCode : form.toName, flight ? 'Trag den Code des Zielflughafens ein, z. B. LIS.' : 'Trag ein, wo die Strecke endet.'],
    ['departureDate', departureDate, 'Wähl den Tag der Abfahrt.'],
    ['departureTime', departureTime, 'Trag die Uhrzeit ein.'],
    ['arrivalDate', arrivalDate, 'Wähl den Tag der Ankunft.'],
    ['arrivalTime', arrivalTime, 'Trag die Uhrzeit ein.'],
  ];
  const missing = required.filter(([, value]) => !value?.trim()).map(([field, , message]) => ({ field, message, missing: true }));
  if (missing.length) return missing;
  const result = toRouteInput(form, tripCurrency, zone);
  return result.input ? [] : [{ field: result.field, message: result.error }];
}

// --- Flugstatus (#159) ---

export interface FlightBadge {
  label: string;
  tone: 'danger' | 'warn' | 'ok' | 'info';
}

function minutesText(m: number): string {
  const a = Math.abs(m);
  const h = Math.floor(a / 60);
  return h ? `${h} h${a % 60 ? ` ${a % 60} min` : ''}` : `${a} min`;
}

/** Kurzmeldung zum Flug: ausgefallen, umgeleitet, verspätet um N Min., früher, pünktlich; ohne Angaben `null`. */
export function flightBadge(s: FlightStatusDto): FlightBadge | null {
  if (s.cancelled) return { label: 'Ausgefallen', tone: 'danger' };
  if (s.diverted) return { label: 'Umgeleitet', tone: 'danger' };
  const delay = s.departed && s.arrivalDelayMinutes != null ? s.arrivalDelayMinutes : s.departureDelayMinutes;
  if (s.arrived) return { label: 'Gelandet', tone: 'ok' };
  if (delay != null && delay >= 15) return { label: `Verspätet +${minutesText(delay)}`, tone: 'warn' };
  if (delay != null && delay <= -15) return { label: `Früher −${minutesText(delay)}`, tone: 'info' };
  if (s.expectedDeparture || s.expectedArrival) return { label: s.departed ? 'Unterwegs' : 'Pünktlich', tone: 'ok' };
  // Der Anbieter kennt den Flug, meldet aber noch keine Abweichung (üblich bis kurz vor dem Abflug).
  if (s.state) return { label: s.departed ? 'Unterwegs' : 'Planmäßig', tone: 'ok' };
  return null;
}

/** Zeile „Abflug 11:00 → jetzt 11:25“, nur wenn sich die Uhrzeit ändert; sonst `null`. Datum steht dabei, wenn es wechselt. */
export function shiftedTime(label: string, planned: string | null, expected: string | null): string | null {
  if (!planned || !expected || instant(planned) === instant(expected)) return null;
  const date = wallDate(expected) !== wallDate(planned) ? ` (${wallDate(expected).slice(8)}.${wallDate(expected).slice(5, 7)}.)` : '';
  return `${label} ${wallClock(planned)} → jetzt ${wallClock(expected)}${date}`;
}

/** Status je Strecke, damit die Liste ohne Suche nachschlägt. */
export function statusByRoute(list: FlightStatusDto[]): Map<string, FlightStatusDto> {
  return new Map(list.map((s) => [s.routeId, s]));
}
