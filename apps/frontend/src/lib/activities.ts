// Aktivitäten je Reisetag (#23): Labels, Reisetage und die Folgeberechnung fürs Umsortieren. Keine Abhängigkeit
// zu Vue – gut testbar. Die Tagesplan-Reihenfolge liefert das Backend: mit Uhrzeit nach der Uhrzeit, Ideen
// (ohne Uhrzeit) danach in der gespeicherten Folge.
import type { ActivityCategory, ActivityDto, ActivityInput, BookingStatus, TourDto } from '../api/client';
import { addDays } from './calendar';
import { formatDate, formatMoney, parseAmount } from './format';
import { FieldProblem, caught, type FieldError } from './formErrors';
import { parseRate } from './accommodation';

export const ACTIVITY_CATEGORIES: readonly ActivityCategory[] = [
  'EXCURSION', 'SIGHTSEEING', 'TOUR', 'FOOD', 'CULTURE', 'NATURE', 'SPORT', 'OTHER',
];
export const CATEGORY_LABELS: Record<ActivityCategory, string> = {
  EXCURSION: 'Ausflug',
  SIGHTSEEING: 'Sehenswürdigkeit',
  TOUR: 'Tour',
  FOOD: 'Essen & Trinken',
  CULTURE: 'Kultur',
  NATURE: 'Natur',
  SPORT: 'Sport',
  OTHER: 'Sonstiges',
};
export const BOOKING_STATUSES: readonly BookingStatus[] = ['OPEN', 'BOOKED', 'PAID'];
export const BOOKING_STATUS_LABELS: Record<BookingStatus, string> = {
  OPEN: 'offen',
  BOOKED: 'gebucht',
  PAID: 'bezahlt',
};

/** Mehr als ein Jahr Reisetage würde niemand mehr durchschalten. */
const MAX_DAYS = 370;

/** Alle Reisetage der Reise in ISO-Form („2026-08-03“); leer, solange kein Zeitraum feststeht. */
export function tripDays(start?: string | null, end?: string | null): string[] {
  if (!start || !end || end < start) return [];
  const days: string[] = [];
  for (let d = start.slice(0, 10); d <= end.slice(0, 10) && days.length < MAX_DAYS; d = addDays(d, 1)) days.push(d);
  return days;
}

/** Der zuerst angezeigte Tag: heute, wenn er in der Reise liegt – sonst der erste Tag mit Aktivitäten. */
export function initialDay(days: readonly string[], activities: readonly ActivityDto[], today: string): string | null {
  if (days.length === 0) return null;
  if (days.includes(today)) return today;
  return activities.find((a) => days.includes(a.date))?.date ?? days[0];
}

/**
 * Aktivitäten eines Tages in Planfolge: zuerst die mit Uhrzeit (nach Uhrzeit, dann Position), danach die Ideen
 * ohne Uhrzeit nach Position. So wie das Backend sortiert. Offline angelegte Einträge hängen im Cache hinten an
 * und kommen hier an die richtige Stelle.
 */
export function activitiesOn(activities: readonly ActivityDto[], date: string): ActivityDto[] {
  const day = activities.filter((a) => a.date === date);
  const timed = day.filter((a) => a.startTime != null)
    .sort((a, b) => (a.startTime as string).localeCompare(b.startTime as string) || a.position - b.position);
  const ideas = day.filter((a) => a.startTime == null).sort((a, b) => a.position - b.position);
  return [...timed, ...ideas];
}

/**
 * Aktivitäten, deren Tag nicht mehr im Reisezeitraum liegt: Der Zeitraum einer Reise kann sich ändern,
 * gespeichert bleibt alles. Diese Einträge fehlen in der Tagesleiste und im Tagesplan – die Übersicht zeigt
 * sie deshalb gesondert („Außerhalb des Reisezeitraums“). Ohne Zeitraum liegt alles außerhalb.
 */
export function outsidePeriod(activities: readonly ActivityDto[], days: readonly string[]): ActivityDto[] {
  const inPeriod = new Set(days);
  return activities.filter((a) => !inPeriod.has(a.date));
}

/**
 * Aktivitäten, die beim Wechsel des Reisezeitraums aus ihm fallen: heute noch dabei, danach nicht mehr.
 * Das ist die Grundlage der Warnung im Formular für die Reisedaten. Einträge, die schon jetzt außerhalb
 * liegen, zählen nicht mit – sie fallen ja nicht neu heraus.
 */
export function leavingPeriod(
  activities: readonly ActivityDto[],
  currentStart: string | null | undefined,
  currentEnd: string | null | undefined,
  nextStart: string | null | undefined,
  nextEnd: string | null | undefined,
): ActivityDto[] {
  const current = new Set(tripDays(currentStart, currentEnd));
  return outsidePeriod(activities, tripDays(nextStart, nextEnd)).filter((a) => current.has(a.date));
}

/** Die betroffenen Tage einer Warnung als Kurztext („3. Aug., 4. Aug.“); ab dem vierten Tag „… und 2 weitere“. */
export function leavingDaysLabel(leaving: readonly ActivityDto[]): string {
  const days = [...new Set(leaving.map((a) => a.date))].sort();
  const shown = days.slice(0, 3).map((d) => formatDate(d));
  return days.length > 3 ? `${shown.join(', ')} und ${days.length - 3} weitere` : shown.join(', ');
}

/** „10:00:00“ → „10:00“; ohne Uhrzeit leer. */
export function timeLabel(startTime: string | null | undefined): string {
  return startTime ? startTime.slice(0, 5) : '';
}

/** Kurzbeschreibung einer Aktivität: Ort, Kategorie und Buchungsstatus. */
export function describeActivity(a: ActivityDto): string {
  return [
    a.placeName,
    a.tour?.stops.length ? `${a.tour.stops.length} Stopps` : null,
    CATEGORY_LABELS[a.category] ?? a.category,
    BOOKING_STATUS_LABELS[a.bookingStatus] ?? a.bookingStatus,
  ].filter(Boolean).join(' · ');
}

/** Kosten in der erfassten Währung; Fremdwährung zusätzlich umgerechnet in die Reiserwährung. */
export function costLabel(a: Pick<ActivityDto, 'amount' | 'currency' | 'tripCurrency' | 'amountInTripCurrency'>): string {
  if (a.amount == null || !a.currency) return '';
  if (a.currency === a.tripCurrency) return formatMoney(a.amount, a.currency);
  return `${formatMoney(a.amount, a.currency)} ≈ ${formatMoney(a.amountInTripCurrency ?? a.amount, a.tripCurrency)}`;
}

/**
 * Neue Reihenfolge eines Tages, wenn eine Idee (ohne Uhrzeit) um eine Stelle wandert. Das Backend stellt
 * Einträge mit Uhrzeit vor die Ideen – darum nennt die Folge alle Einträge des Tages: die mit Uhrzeit in
 * bisheriger Folge, danach die Ideen in der neuen. `null`, wenn nichts zu tun ist (keine Idee, ganz
 * oben/unten oder nicht auf diesem Tag).
 */
export function movedOrder(day: readonly ActivityDto[], activityId: string, delta: -1 | 1): string[] | null {
  const timed = day.filter((a) => a.startTime != null);
  const ideas = day.filter((a) => a.startTime == null);
  const from = ideas.findIndex((a) => a.id === activityId);
  if (from < 0) return null;
  const to = from + delta;
  if (to < 0 || to >= ideas.length) return null;
  const next = [...ideas];
  [next[from], next[to]] = [next[to], next[from]];
  return [...timed, ...next].map((a) => a.id);
}

export interface ActivityForm {
  date: string;
  /** „HH:MM“ aus dem Eingabefeld; leer = Idee ohne Uhrzeit. */
  time: string;
  title: string;
  category: ActivityCategory;
  placeName: string;
  latitude: number | null;
  longitude: number | null;
  /** Betrag und Kurs als getippte Zeichenketten; leer = nicht angegeben. */
  amount: string;
  currency: string;
  rate: string;
  bookingStatus: BookingStatus;
  link: string;
  notes: string;
  /** Nur bei Kategorie Tour: Stopps in Reihenfolge und Endpunkt. Fehlt das Feld, ist nichts eingetragen. */
  stops?: TourStopForm[];
  endPlace?: string;
  endLatitude?: number | null;
  endLongitude?: number | null;
}

/** Ein Stopp im Formular: Uhrzeit als „HH:MM“ oder leer. */
export interface TourStopForm {
  name: string;
  latitude: number | null;
  longitude: number | null;
  time: string;
  note: string;
}

/** Höchstens so viele Stopps je Tour – wie im Backend. */
export const MAX_TOUR_STOPS = 20;

export function emptyTourStop(): TourStopForm {
  return { name: '', latitude: null, longitude: null, time: '', note: '' };
}

/** Das Formular einer bestehenden Aktivität mit ihrer Tour, für das Bearbeiten. */
export function tourFormOf(a: ActivityDto): Pick<ActivityForm, 'stops' | 'endPlace' | 'endLatitude' | 'endLongitude'> {
  return {
    stops: (a.tour?.stops ?? []).map((s) => ({
      name: s.name, latitude: s.latitude, longitude: s.longitude,
      time: s.time ? s.time.slice(0, 5) : '', note: s.note ?? '',
    })),
    endPlace: a.tour?.endPlaceName ?? '',
    endLatitude: a.tour?.endLatitude ?? null,
    endLongitude: a.tour?.endLongitude ?? null,
  };
}

/**
 * Die Tour aus dem Formular; nur bei Kategorie Tour. Leere Stopp-Zeilen fallen weg, eine Zeile mit Uhrzeit oder
 * Notiz ohne Namen ist ein Fehler. Die Uhrzeit ist „HH:MM“, wie der Scheduler sie verlangt.
 */
export function tourFromForm(form: ActivityForm): TourDto | null {
  if (form.category !== 'TOUR') return null;
  const stops: TourDto['stops'] = [];
  for (const [i, s] of (form.stops ?? []).entries()) {
    const name = s.name.trim();
    const note = s.note.trim();
    const time = s.time.trim();
    if (!name && !note && !time) continue;
    if (!name) throw new FieldProblem(`stop-${i}`, `Stopp ${i + 1} braucht einen Namen.`);
    if (time && !/^\d{2}:\d{2}$/.test(time)) throw new FieldProblem(`stop-${i}-time`, `Die Uhrzeit von „${name}“ passt nicht – z. B. 10:30.`);
    if (name.length > 200) throw new FieldProblem(`stop-${i}`, `Der Name von „${name.slice(0, 20)}…“ ist zu lang – höchstens 200 Zeichen.`);
    if (note.length > 500) throw new FieldProblem(`stop-${i}-note`, `Die Notiz zu „${name}“ ist zu lang – höchstens 500 Zeichen.`);
    stops.push({ name, latitude: s.latitude, longitude: s.longitude, time: time || null, note: note || null });
  }
  if (stops.length > MAX_TOUR_STOPS) throw new Error(`Eine Tour hat höchstens ${MAX_TOUR_STOPS} Stopps.`);
  const endPlaceName = (form.endPlace ?? '').trim() || null;
  return {
    endPlaceName,
    endLatitude: endPlaceName ? (form.endLatitude ?? null) : null,
    endLongitude: endPlaceName ? (form.endLongitude ?? null) : null,
    stops,
  };
}

function limited(value: string, max: number, what: string, field: string): string | null {
  const v = value.trim();
  if (v.length > max) throw new FieldProblem(field, `${what} ist mit ${v.length} Zeichen zu lang – höchstens ${max}.`);
  return v || null;
}

/**
 * Prüft das Formular vor dem Absenden und wandelt es in den Request. Wirft mit derselben Begründung, die das
 * Backend nennen würde – so steht der Fehler direkt im Formular und nicht erst nach der Rundreise.
 * In Reiserwährung gilt immer der Kurs 1; ein abweichender Kurs wird dort nicht mitgeschickt.
 */
export function checkedActivity(form: ActivityForm, tripCurrency: string): ActivityInput {
  const title = limited(form.title, 200, 'Der Titel', 'title');
  if (!title) throw new FieldProblem('title', 'Der Titel der Aktivität fehlt.');
  const date = form.date;
  if (!date) throw new FieldProblem('date', 'Das Datum der Aktivität fehlt.');

  let amount: number | null = null;
  const typed = form.amount.trim();
  if (typed) {
    amount = parseAmount(typed);
    if (amount == null) {
      throw new FieldProblem(
        'amount',
        /^\d+([.,]\d{1,2})?$/.test(typed)
          ? 'Die Kosten müssen größer als 0 sein.'
          : 'Kosten als Betrag mit höchstens zwei Nachkommastellen eingeben, z. B. „12,50“ – leer, wenn nichts kostet.',
      );
    }
  }

  const currency = (form.currency || tripCurrency).trim().toUpperCase();
  let exchangeRate: number | null = null;
  if (typed && currency !== tripCurrency.trim().toUpperCase()) {
    exchangeRate = form.rate.trim() ? parseRate(form.rate) : null;
    if (exchangeRate == null) {
      throw new FieldProblem('rate', form.rate.trim() ? 'Kurs als Zahl eingeben, z. B. „0,085“.' : `Für Kosten in ${currency} fehlt der Kurs: 1 ${currency} = ? ${tripCurrency}.`);
    }
  }

  const link = limited(form.link, 2000, 'Der Link', 'link');
  if (link && !/^https?:\/\/\S+$/i.test(link)) throw new FieldProblem('link', 'Der Link muss mit http:// oder https:// beginnen.');
  const placeName = limited(form.placeName, 200, 'Der Ortsname', 'place');
  const notes = limited(form.notes, 2000, 'Die Notizen', 'notes');

  return {
    tour: tourFromForm(form),
    date,
    startTime: form.time || null,
    title,
    category: form.category,
    placeName,
    latitude: form.latitude,
    longitude: form.longitude,
    amount,
    currency: amount == null ? null : currency,
    exchangeRate: amount == null ? null : exchangeRate,
    bookingStatus: form.bookingStatus,
    link,
    notes,
  };
}

/** Was im Formular noch fehlt oder nicht stimmt, je Feld: erst die fehlenden Pflichtangaben, dann der Rest. */
export function activityErrors(form: ActivityForm, tripCurrency: string): FieldError[] {
  const missing: FieldError[] = [];
  if (!form.title.trim()) missing.push({ field: 'title', message: 'Trag ein, was ihr vorhabt.', missing: true });
  if (!form.date) missing.push({ field: 'date', message: 'Wähl den Reisetag.', missing: true });
  return missing.length ? missing : caught(() => checkedActivity(form, tripCurrency));
}
