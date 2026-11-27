// Kalender über alle Reisen (#17): Monatsraster und die Zeiträume, die eine Reise belegt.
// Rein rechnerisch (kein Vue) – gut testbar; die Ansicht zeichnet nur noch.
import { parseIsoDate } from './format';
import type { TripDto } from '../api/client';

export type SpanKind = 'idea' | 'idea-preferred' | 'reserved' | 'fixed' | 'booked';

/** Ein Zeitraum, den eine Reise im Kalender zeigt (Möglichkeit einer Idee oder festes Datum). */
export interface Span {
  tripId: string;
  title: string;
  status: TripDto['status'];
  start: string;
  end: string;
  kind: SpanKind;
}

export interface CalDay {
  /** ISO-Datum YYYY-MM-DD */
  date: string;
  day: number;
  /** 0 = Sonntag … 6 = Samstag */
  weekday: number;
  /** gehört zum Vormonat oder Folgemonat (füllt die erste/letzte Woche auf) */
  outside: boolean;
}

export const WEEKDAYS_SHORT = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So'];

const pad = (n: number) => String(n).padStart(2, '0');

export function toIso(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function addDays(iso: string, n: number): string {
  const d = parseIsoDate(iso);
  d.setDate(d.getDate() + n);
  return toIso(d);
}

export function isWeekend(day: CalDay): boolean {
  return day.weekday === 0 || day.weekday === 6;
}

/** Erster und letzter Tag des Monats (month 0-basiert). */
export function monthRange(year: number, month: number): { from: string; to: string } {
  return { from: `${year}-${pad(month + 1)}-01`, to: toIso(new Date(year, month + 1, 0)) };
}

/** Monatsraster in Wochen (Montag zuerst); angefüllt mit Tagen der Nachbarmonate. */
export function monthGrid(year: number, month: number): CalDay[][] {
  const first = new Date(year, month, 1);
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const leading = (first.getDay() + 6) % 7; // Montag = 0
  const total = Math.ceil((leading + daysInMonth) / 7) * 7;
  const start = new Date(year, month, 1 - leading);
  const weeks: CalDay[][] = [];
  for (let i = 0; i < total; i++) {
    const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i);
    if (i % 7 === 0) weeks.push([]);
    weeks[weeks.length - 1].push({
      date: toIso(d),
      day: d.getDate(),
      weekday: d.getDay(),
      outside: d.getMonth() !== month,
    });
  }
  return weeks;
}

/** Monatstitel, z. B. „Mai 2027“. */
export function monthLabel(year: number, month: number): string {
  return new Date(year, month, 1).toLocaleDateString('de-DE', { month: 'long', year: 'numeric' });
}

function covers(span: { start: string; end: string }, day: string): boolean {
  return span.start <= day && day <= span.end;
}

/**
 * Zeiträume, die eine Reise im Kalender zeigt. Ideen: jede Möglichkeit gestrichelt, der bevorzugte
 * hervorgehoben. Reserviert: der reservierte Zeitraum hell, die übrigen Möglichkeiten bleiben
 * gestrichelt. Festgelegt und gebucht: voll. Archivierte und bereits vergangene Zeiträume entfallen.
 */
export function spansOf(trip: TripDto, today: string): Span[] {
  if (trip.status === 'ARCHIVED') return [];
  const base = { tripId: trip.id, title: trip.title, status: trip.status };
  const options = trip.periods ?? [];
  const hasPeriod = !!(trip.startDate && trip.endDate);
  const periodIsOption = hasPeriod && options.some((p) => p.startDate === trip.startDate && p.endDate === trip.endDate);
  const spans: Span[] = [];

  if (trip.status === 'IDEA') {
    for (const p of options) {
      spans.push({ ...base, start: p.startDate, end: p.endDate, kind: p.preferred ? 'idea-preferred' : 'idea' });
    }
    // Zeitraum ohne passende Möglichkeit (vor #17 angelegt): zählt als bevorzugt
    if (hasPeriod && !periodIsOption) spans.push({ ...base, start: trip.startDate!, end: trip.endDate!, kind: 'idea-preferred' });
  } else {
    const kind: SpanKind = trip.status === 'RESERVED' ? 'reserved' : trip.status === 'BOOKED' ? 'booked' : 'fixed';
    if (hasPeriod) spans.push({ ...base, start: trip.startDate!, end: trip.endDate!, kind });
    for (const p of options) {
      if (hasPeriod && p.startDate === trip.startDate && p.endDate === trip.endDate) continue;
      spans.push({ ...base, start: p.startDate, end: p.endDate, kind: 'idea' });
    }
  }
  return spans.filter((s) => s.end >= today);
}

/** Zeiträume, die den Zeitraum [from, to] mindestens berühren; nach Start sortiert. */
export function spansInRange(spans: Span[], from: string, to: string): Span[] {
  return spans.filter((s) => s.start <= to && s.end >= from).sort((a, b) => a.start.localeCompare(b.start));
}

export function spansOnDay(spans: Span[], day: string): Span[] {
  // Feste Zeiträume vor Möglichkeiten, damit sie in der Zelle nicht verdrängt werden
  return spans.filter((s) => covers(s, day)).sort((a, b) => rank(a.kind) - rank(b.kind));
}
const rank = (k: SpanKind) => (k === 'idea' || k === 'idea-preferred' ? 1 : 0);

/** Nur fest zugewiesene Zeiträume zählen als „belegt“ – Möglichkeiten einer Idee belegen noch nichts. */
export const isBusy = (kind: SpanKind) => kind !== 'idea' && kind !== 'idea-preferred';

export interface FreeBlock {
  start: string;
  end: string;
  /** Kalendertage von Start bis Ende */
  days: number;
  /** Werktage (Mo–Fr ohne Feiertag) darin – die Tage, die man für diese Lücke Urlaub nehmen müsste */
  workdays: number;
}

/**
 * Zusammenhängende freie Zeit im Zeitraum: Tage, die von keiner fest zugewiesenen Reise belegt sind;
 * Wochenenden und Feiertage liegen dazwischen und unterbrechen die Lücke nicht. Jede Lücke enthält
 * mindestens einen Werktag, der längsten (nach Werktagen) zuerst.
 */
export function freeWorkdayBlocks(
  from: string,
  to: string,
  spans: Span[],
  holidays: Set<string>,
): FreeBlock[] {
  const blocks: FreeBlock[] = [];
  let current: FreeBlock | null = null;
  for (let d = from; d <= to; d = addDays(d, 1)) {
    const weekday = parseIsoDate(d).getDay();
    const isWorkday = weekday !== 0 && weekday !== 6 && !holidays.has(d);
    if (spans.some((s) => isBusy(s.kind) && covers(s, d))) {
      current = null;
      continue;
    }
    if (!current) {
      current = { start: d, end: d, days: 0, workdays: 0 };
      blocks.push(current);
    }
    current.end = d;
    current.days++;
    if (isWorkday) current.workdays++;
  }
  return blocks
    .filter((b) => b.workdays > 0)
    .sort((a, b) => b.workdays - a.workdays || b.days - a.days);
}

/** Zahl der Tage im Zeitraum, die von einem fest zugewiesenen Zeitraum belegt sind. */
export function busyDayCount(from: string, to: string, spans: Span[]): number {
  let n = 0;
  for (let d = from; d <= to; d = addDays(d, 1)) {
    if (spans.some((s) => isBusy(s.kind) && covers(s, d))) n++;
  }
  return n;
}

/** Nächster Monat, in dem etwas los ist: der früheste bevorstehende Zeitraum, sonst der aktuelle Monat. */
export function initialMonth(spans: Span[], today: string, now = new Date()): { year: number; month: number } {
  const next = spans.filter((s) => s.end >= today).map((s) => (s.start < today ? today : s.start)).sort()[0];
  const d = next ? parseIsoDate(next) : now;
  return { year: d.getFullYear(), month: d.getMonth() };
}

/** Bundesländer für die Feiertage (ISO 3166-2:DE, wie das Backend sie erwartet). */
export const SUBDIVISIONS: ReadonlyArray<{ code: string; label: string }> = [
  { code: 'bw', label: 'Baden-Württemberg' },
  { code: 'by', label: 'Bayern' },
  { code: 'be', label: 'Berlin' },
  { code: 'bb', label: 'Brandenburg' },
  { code: 'hb', label: 'Bremen' },
  { code: 'hh', label: 'Hamburg' },
  { code: 'he', label: 'Hessen' },
  { code: 'mv', label: 'Mecklenburg-Vorpommern' },
  { code: 'ni', label: 'Niedersachsen' },
  { code: 'nw', label: 'Nordrhein-Westfalen' },
  { code: 'rp', label: 'Rheinland-Pfalz' },
  { code: 'sl', label: 'Saarland' },
  { code: 'sn', label: 'Sachsen' },
  { code: 'st', label: 'Sachsen-Anhalt' },
  { code: 'sh', label: 'Schleswig-Holstein' },
  { code: 'th', label: 'Thüringen' },
];
