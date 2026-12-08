// Auswahl im Kalender (Datumsbereich): rein rechnerisch, ohne Vue – gut testbar.
import { parseIsoDate } from './format';

export interface Range {
  start: string;
  end: string;
}

/**
 * Ein Tipp auf einen Tag. Ohne Start oder mit fertigem Bereich beginnt eine neue Auswahl; mit Start (ohne Ende) wird
 * der Tag zum Ende, liegt er davor, wird er zum neuen Start. Mit {@code allowSameDay = false} (Unterkunft: mindestens
 * eine Nacht) zählt der Tag des Starts nicht als Ende, sondern beginnt neu.
 */
export function pickDay(range: Range, day: string, allowSameDay = true): Range {
  if (!range.start || range.end) return { start: day, end: '' };
  if (day < range.start || (day === range.start && !allowSameDay)) return { start: day, end: '' };
  return { start: range.start, end: day };
}

/** Anzahl Nächte zwischen zwei Tagen (Check-out minus Check-in); {@code null} ohne beide Tage. */
export function nightsBetween(start: string, end: string): number | null {
  if (!start || !end) return null;
  const ms = parseIsoDate(end).getTime() - parseIsoDate(start).getTime();
  return Math.round(ms / 86_400_000);
}

export function inSpan(day: string, start: string, end: string): boolean {
  return !!start && !!end && day > start && day < end;
}
