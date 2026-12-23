// Aktivitäten je Reisetag (#23): Labels, Reisetage und die Folgeberechnung fürs Umsortieren. Keine Abhängigkeit
// zu Vue – gut testbar. Die Tagesplan-Reihenfolge liefert das Backend: mit Uhrzeit nach der Uhrzeit, Ideen
// (ohne Uhrzeit) danach in der gespeicherten Folge.
import type { ActivityCategory, ActivityDto, ActivityInput, BookingStatus, TourDto } from '../api/client';
import { WEEKDAYS_SHORT, addDays } from './calendar';
import { formatDate, formatMoney, parseAmount, parseIsoDate } from './format';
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
  OPEN: 'Offen',
  BOOKED: 'Gebucht',
  PAID: 'Bezahlt',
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

/** „Fr, 26. Feb.“ oder „Fr, 26. Feb. 2027“ */
export function dayLabel(iso: string, withYear = false): string {
  const d = parseIsoDate(iso);
  const date = d.toLocaleDateString('de-DE', { day: 'numeric', month: 'short', ...(withYear ? { year: 'numeric' } : {}) });
  return `${weekday(d)}, ${date}`;
}
const weekday = (d: Date) => WEEKDAYS_SHORT[(d.getDay() + 6) % 7];

/** Ein Reisetag in der Tagesleiste. `hint` wird nur vorgelesen, `marked` zeigt einen Punkt für Tage mit Programm. */
export interface DayTab { id: string; label: string; hint: string; marked: boolean }

/** „Fr 26.“, am Monatsersten „Mo 1. März“, heute „Heute“; vorgelesen immer mit Monat und Zahl der Einträge. */
export function dayTabs(days: readonly string[], activities: readonly ActivityDto[], today: string): DayTab[] {
  const count = new Map<string, number>();
  for (const a of activities) count.set(a.date, (count.get(a.date) ?? 0) + 1);
  return days.map((id) => {
    const d = parseIsoDate(id);
    const n = count.get(id) ?? 0;
    const month = d.toLocaleDateString('de-DE', { month: 'long' });
    const short = `${weekday(d)} ${d.getDate()}.`;
    const entries = n ? `, ${n} ${n === 1 ? 'Eintrag' : 'Einträge'}` : '';
    if (id === today) return { id, label: 'Heute', hint: `, ${short} ${month}${entries}`, marked: n > 0 };
    if (d.getDate() !== 1) return { id, label: short, hint: ` ${month}${entries}`, marked: n > 0 };
    // Tag und Monat zusammen, sonst kürzt die Sprache „März“ zu „Mär“
    return { id, label: `${weekday(d)} ${d.toLocaleDateString('de-DE', { day: 'numeric', month: 'short' })}`, hint: entries, marked: n > 0 };
  });
}

/** Zusatzzeile im Tagesplan: bei festen Terminen der Ort, bei Ideen die Art, dazu Stopps und Kosten. */
export function planLine(a: ActivityDto): string {
  const stops = a.tour?.stops.length ?? 0;
  return [
    (a.startTime && a.placeName) || CATEGORY_LABELS[a.category],
    stops ? `${stops} ${stops === 1 ? 'Stopp' : 'Stopps'}` : null,
    costLabel(a),
  ].filter(Boolean).join(' · ');
}

/** „Gebucht“ oder „Bezahlt“; leer, solange nichts gebucht ist. */
export const bookedLabel = (a: Pick<ActivityDto, 'bookingStatus'>): string =>
  (a.bookingStatus === 'OPEN' ? '' : BOOKING_STATUS_LABELS[a.bookingStatus]);

/** Kosten in der erfassten Währung; Fremdwährung zusätzlich umgerechnet in die Reiserwährung. */
export function costLabel(a: Pick<ActivityDto, 'amount' | 'currency' | 'tripCurrency' | 'amountInTripCurrency'>): string {
  if (a.amount == null || !a.currency) return '';
  if (a.currency === a.tripCurrency) return formatMoney(a.amount, a.currency);
  return `${formatMoney(a.amount, a.currency)} ≈ ${formatMoney(a.amountInTripCurrency ?? a.amount, a.tripCurrency)}`;
}

/**
 * Neue Reihenfolge eines Tages, wenn eine Idee (ohne Uhrzeit) auf den Platz `to` unter den Ideen wandert (ab 0).
 * Das Backend stellt Einträge mit Uhrzeit vor die Ideen – darum nennt die Folge alle Einträge des Tages: die mit
 * Uhrzeit in bisheriger Folge, danach die Ideen in der neuen. `null`, wenn nichts zu tun ist (keine Idee, derselbe
 * oder kein gültiger Platz, nicht auf diesem Tag).
 */
export function movedOrder(day: readonly ActivityDto[], activityId: string, to: number): string[] | null {
  const timed = day.filter((a) => a.startTime != null);
  const ideas = day.filter((a) => a.startTime == null);
  const from = ideas.findIndex((a) => a.id === activityId);
  if (from < 0 || to === from || to < 0 || to >= ideas.length) return null;
  const next = [...ideas];
  next.splice(to, 0, ...next.splice(from, 1));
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
