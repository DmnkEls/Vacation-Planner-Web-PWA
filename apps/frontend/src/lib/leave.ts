// Urlaubstage (#33): Texte und Formularprüfung für Kontingent, Einträge und Empfehlung. Rein rechnerisch
// (kein Vue) – gut testbar; die Ansicht zeichnet nur noch. Die Fachregeln (Kontingent 0–366, mindestens ein
// Arbeitstag, höchstens vier Blöcke) spiegeln das Backend (LeaveSettings, LeaveService).
import type {
  LeaveEntryDto, LeaveProposalDto, LeaveSettingsDto, LeaveSettingsInput, LeaveSummaryDto, PeriodLeaveCostDto,
} from '../api/client';
import { formatDate, formatRange } from './format';

/** Arbeitstage der Woche in ISO-Reihenfolge (1 = Montag … 7 = Sonntag), wie das Backend sie erwartet. */
export const WORKING_DAYS: readonly { iso: number; label: string }[] = [
  { iso: 1, label: 'Montag' },
  { iso: 2, label: 'Dienstag' },
  { iso: 3, label: 'Mittwoch' },
  { iso: 4, label: 'Donnerstag' },
  { iso: 5, label: 'Freitag' },
  { iso: 6, label: 'Samstag' },
  { iso: 7, label: 'Sonntag' },
];

/** Standardkontingent, solange nichts gespeichert ist – wie im Backend. */
export const DEFAULT_ALLOWANCE_DAYS = 30;
/** Mehr Blöcke als das verteilt das Backend nicht. */
export const MAX_BLOCKS = 4;

/** „1 Urlaubstag“, „5 Urlaubstage“. */
export function leaveDaysLabel(n: number): string {
  return `${n} ${n === 1 ? 'Urlaubstag' : 'Urlaubstage'}`;
}

/** „1 freier Tag“, „9 freie Tage“. */
export function freeDaysLabel(n: number): string {
  return `${n} ${n === 1 ? 'freier Tag' : 'freie Tage'}`;
}

/** Freie Tage je Urlaubstag mit deutschem Komma und zwei Nachkommastellen: 2.2 → „2,20“. */
export function formatRatio(value: number): string {
  return value.toLocaleString('de-DE', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

/** Kopfzeile der Übersicht: was vom Kontingent übrig ist. */
export function remainingHeadline(summary: LeaveSummaryDto): string {
  const { allowanceDays, remaining, plannedTotal } = summary;
  if (!plannedTotal) return `${leaveDaysLabel(allowanceDays)} verfügbar`;
  if (!remaining) return `Alle ${leaveDaysLabel(allowanceDays)} verplant`;
  return `${leaveDaysLabel(remaining)} von ${allowanceDays} übrig`;
}

/** Zweite Zeile: wo die verplanten Tage herkommen – „4 durch Reisen · 2 eigene Einträge“. */
export function plannedBreakdown(summary: LeaveSummaryDto): string {
  const parts: string[] = [];
  if (summary.fromTrips) parts.push(`${leaveDaysLabel(summary.fromTrips)} durch Reisen`);
  if (summary.ownEntries) parts.push(`${summary.ownEntries} ${summary.ownEntries === 1 ? 'eigener Eintrag' : 'eigene Einträge'}`);
  return parts.join(' · ');
}

/** Erste Zeile eines Vorschlags: „5 Urlaubstage · 11 freie Tage · 2,20 je Urlaubstag“. */
export function proposalHeadline(p: LeaveProposalDto): string {
  return `${leaveDaysLabel(p.leaveDays)} · ${freeDaysLabel(p.freeDays)} · ${formatRatio(p.freeDaysPerLeaveDay)} je Urlaubstag`;
}

/** Feiertage eines Blocks als Datumliste: „Neujahr (1. Jan.), Heilige Drei Könige (6. Jan.)“. */
export function holidayList(holidays: LeaveProposalDto['holidays']): string {
  return holidays.map((h) => `${h.name} (${formatDate(h.date)})`).join(', ');
}

/**
 * Zweite Zeile eines Vorschlags – was ihn frei macht: die genutzten Feiertage, die Brückentage und, wenn der
 * Block über den Jahreswechsel reicht, wie sich die Urlaubstage auf die Jahre verteilen. Ein Block ohne
 * beides (nur Wochenende) nennt nur den Zeitraum.
 */
export function proposalDetails(p: LeaveProposalDto): string {
  const parts: string[] = [];
  if (p.holidaysUsed) parts.push(`Feiertage: ${holidayList(p.holidays)}`);
  else if (p.holidays.length) parts.push(`Feiertage am Wochenende: ${holidayList(p.holidays)}`);
  if (p.bridgeDays.length) {
    parts.push(`${p.bridgeDays.length === 1 ? 'Brückentag' : 'Brückentage'}: ${p.bridgeDays.map((d) => formatDate(d)).join(', ')}`);
  }
  const years = Object.entries(p.leaveDaysByYear);
  if (years.length > 1) parts.push(years.map(([year, days]) => `${leaveDaysLabel(days)} aus ${year}`).join(' · '));
  return parts.join(' · ');
}

/** Zeile eines eigenen Eintrags: „Fr, 7. Mai 2027 · Urlaubstag“ bzw. „Sperrtag“; mit Hinweis dahinter. */
export function leaveEntryLabel(e: LeaveEntryDto): string {
  const kind = e.kind === 'LEAVE' ? 'Urlaubstag' : 'Sperrtag';
  return `${formatDate(e.date, true)} · ${kind}${e.note ? ` · ${e.note}` : ''}`;
}

/** Einträge nach Datum, am selben Tag Sperrtage vor Urlaubstagen. */
export function entriesSorted(entries: readonly LeaveEntryDto[]): LeaveEntryDto[] {
  return [...entries].sort((a, b) => a.date.localeCompare(b.date) || a.kind.localeCompare(b.kind));
}

/** Zeile unter einem möglichen Zeitraum: was er kostet, und ob er der sparsamste ist. */
export function periodLeaveLabel(p: PeriodLeaveCostDto): string {
  return p.cheapest ? `${leaveDaysLabel(p.leaveDays)} · sparsamster Zeitraum` : leaveDaysLabel(p.leaveDays);
}

export interface LeaveSettingsForm {
  allowanceDays: string;
  workingDays: number[];
  subdivision: string;
}

/** Formular aus gespeicherten (oder Standard-)Einstellungen; ohne Region leer („bundesweit“). */
export function leaveSettingsFormOf(settings: LeaveSettingsDto): LeaveSettingsForm {
  return {
    allowanceDays: String(settings.allowanceDays),
    workingDays: [...settings.workingDays].sort((a, b) => a - b),
    subdivision: settings.subdivision ?? '',
  };
}

export type LeaveSettingsResult = { input: LeaveSettingsInput; error: null } | { input: null; error: string };

const WHOLE = /^\d+$/;

/**
 * Formular als Request. Prüft, was das Backend mit 422 ablehnen würde, mit dessen Meldungen – so steht der
 * Fehler direkt am Formular statt als Antwort des Servers.
 */
export function toLeaveSettingsInput(form: LeaveSettingsForm): LeaveSettingsResult {
  const text = form.allowanceDays.trim();
  if (!WHOLE.test(text)) return { input: null, error: 'Das Urlaubskontingent ist eine ganze Zahl von Tagen, z. B. 30.' };
  const allowanceDays = Number(text);
  if (allowanceDays > 366) return { input: null, error: 'Das Urlaubskontingent muss zwischen 0 und 366 Tagen liegen.' };
  if (!form.workingDays.length) return { input: null, error: 'Mindestens ein Arbeitstag pro Woche ist nötig.' };
  const subdivision = form.subdivision.trim().toLowerCase();
  return {
    input: { allowanceDays, workingDays: [...form.workingDays].sort((a, b) => a - b), subdivision: subdivision || null },
    error: null,
  };
}

export interface RecommendationQuery {
  /** Urlaubstage; undefined = das Restkontingent, wie das Backend es dann nimmt. */
  days?: number;
  blocks: number;
}

export type RecommendationResult = { query: RecommendationQuery; error: null } | { query: null; error: string };

/**
 * Wunsch aus den Eingaben: leere Tage = Restkontingent, sonst eine ganze Zahl ab 0; Blöcke 1 bis 4.
 * `remaining` ist das Restkontingent – mehr als das zu wünschen wäre zwar erlaubt (das Backend begrenzt),
 * aber sinnlos, deshalb wird darauf hingewiesen.
 */
export function toRecommendationQuery(daysText: string, blocksText: string, remaining: number): RecommendationResult {
  const text = daysText.trim();
  let days: number | undefined;
  if (text) {
    if (!WHOLE.test(text)) return { query: null, error: 'Die Urlaubstage sind eine ganze Zahl, z. B. 5 – oder leer für das Restkontingent.' };
    days = Number(text);
  } else if (remaining <= 0) {
    return { query: null, error: 'Kein Restkontingent mehr – gib vor, wie viele Urlaubstage du planen willst.' };
  }
  const blocks = Number(blocksText);
  if (!Number.isInteger(blocks) || blocks < 1 || blocks > MAX_BLOCKS) {
    return { query: null, error: `Blöcke: 1 bis ${MAX_BLOCKS}.` };
  }
  return { query: { days, blocks }, error: null };
}

/** Überschrift der Empfehlung: „Vorschlag für 10 Urlaubstage in 2 Blöcken“ – bei mehreren Alternativen die Rangliste. */
export function recommendationHeadline(r: { daysRequested: number; blocksRequested: number }, alternatives: number): string {
  if (r.blocksRequested === 1 && alternatives > 1) return `Die besten Blöcke für ${leaveDaysLabel(r.daysRequested)}`;
  return `${r.blocksRequested === 1 ? 'Vorschlag' : 'Aufteilung'} für ${leaveDaysLabel(r.daysRequested)}${r.blocksRequested > 1 ? ` in ${r.blocksRequested} Blöcken` : ''}`;
}

/** Zeitraum eines Blocks: „Fr, 1. Jan. – Di, 11. Jan. 2027“ – die Jahreszahl am Ende genügt, außer der Block wechselt das Jahr. */
export function proposalRange(p: LeaveProposalDto): string {
  const crossesYear = p.startDate.slice(0, 4) !== p.endDate.slice(0, 4);
  const start = formatDate(p.startDate, crossesYear);
  return `${start} – ${formatDate(p.endDate, true)}`;
}

export { formatRange };
