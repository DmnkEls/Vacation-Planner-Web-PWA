// Mock für die Urlaubstage (#33): Kontingent und Einträge im Speicher, Verplanung und Empfehlung wie das Backend
// gerechnet – mit den Feiertagen aus mockApi (gleiche Osterformel). Nur die eigenen Reisen zählen; ein
// Block kostet seine Arbeitstage abzüglich Feiertagen, Wochenenden sind frei.
import type {
  HolidayDto, LeaveEntryDto, LeaveKind, LeaveProposalDto, LeaveRecommendationDto, LeaveSettingsDto,
  LeaveSummaryDto, PeriodLeaveCostDto, TripDto, TripLeaveCostDto, YearLeaveDto,
} from '../api/client';
import { parseIsoDate, todayIso } from '../lib/format';

/** Gespeicherte Einstellungen je Jahr; fehlt das Jahr, gilt das Standardkontingent. */
export const leaveSettings: Record<number, LeaveSettingsDto> = {};
/** Eigene Einträge (Urlaubstage ohne Reise, Sperrtage) – über alle Jahre. */
export const leaveEntries: LeaveEntryDto[] = [];

export const DEFAULT_WORKING_DAYS = [1, 2, 3, 4, 5];

interface Day {
  date: string;
  /** ISO-Wochentag 1 = Montag … 7 = Sonntag */
  weekday: number;
  holiday: HolidayDto | null;
  working: boolean;
  available: boolean;
}

/** Arbeitstag im Kalender des Nutzers (Arbeitstage minus Feiertage). */
const isWorkday = (d: Day) => d.working && !d.holiday;

function dayList(from: string, to: string, settings: LeaveSettingsDto, holidays: HolidayDto[], blocked: Set<string>, taken: Set<string>): Day[] {
  const byDate = new Map(holidays.map((h) => [h.date, h] as const));
  const days: Day[] = [];
  for (let d = parseIsoDate(from), end = parseIsoDate(to); d <= end; d = new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1)) {
    const date = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    const weekday = d.getDay() === 0 ? 7 : d.getDay();
    days.push({ date, weekday, holiday: byDate.get(date) ?? null, working: settings.workingDays.includes(weekday), available: !blocked.has(date) && !taken.has(date) });
  }
  return days;
}

/** Urlaubstage eines Zeitraums (einschließlich): Arbeitstage ohne Feiertag. */
export function leaveDaysBetween(from: string, to: string, settings: LeaveSettingsDto, holidays: HolidayDto[]): number {
  return dayList(from, to, settings, holidays, new Set(), new Set()).filter(isWorkday).length;
}

function holidaysAround(year: number, settings: LeaveSettingsDto, holidays: (y: number, sub: string) => HolidayDto[]): HolidayDto[] {
  return [...holidays(year, settings.subdivision ?? ''), ...holidays(year + 1, settings.subdivision ?? '')];
}

function settingsFor(year: number): { settings: LeaveSettingsDto; configured: boolean } {
  const stored = leaveSettings[year];
  return stored ? { settings: stored, configured: true } : { settings: { year, allowanceDays: 30, workingDays: DEFAULT_WORKING_DAYS, subdivision: null }, configured: false };
}

/** Verplante Reisen des Jahres: Reisen mit festem Zeitraum, an denen der Nutzer teilnimmt und die das Jahr schneiden. */
export function leaveOverview(
  year: number, trips: TripDto[], participates: (tripId: string) => boolean, holidays: (y: number, sub: string) => HolidayDto[],
): YearLeaveDto {
  const { settings, configured } = settingsFor(year);
  const holidayList = holidaysAround(year, settings, holidays);
  const fixed = trips.filter((t) => participates(t.id) && t.startDate && t.endDate && t.status !== 'IDEA' && t.status !== 'ARCHIVED'
    && t.startDate <= `${year}-12-31` && t.endDate >= `${year}-01-01`);
  const planned = fixed.map((t) => ({
    tripId: t.id, title: t.title, startDate: t.startDate!, endDate: t.endDate!,
    leaveDays: leaveDaysBetween(t.startDate!, t.endDate!, settings, holidayList),
  }));
  const entries = leaveEntries.filter((e) => e.date.startsWith(String(year)));
  const fromTrips = planned.reduce((n, p) => n + p.leaveDays, 0);
  const ownEntries = entries.filter((e) => e.kind === 'LEAVE').length;
  const plannedTotal = fromTrips + ownEntries;
  const summary: LeaveSummaryDto = { allowanceDays: settings.allowanceDays, fromTrips, ownEntries, plannedTotal, remaining: settings.allowanceDays - plannedTotal };
  return {
    year, settings, settingsConfigured: configured, trips: planned, entries: [...entries].sort((a, b) => a.date.localeCompare(b.date)),
    summary, holidaysAvailable: true, note: configured ? null : 'Noch keine Einstellungen – gerechnet wird mit 30 Urlaubstagen, Montag bis Freitag und bundesweiten Feiertagen.',
  };
}

export function leaveEntriesOfYear(year: number): LeaveEntryDto[] {
  return leaveEntries.filter((e) => e.date.startsWith(String(year)));
}

let entrySeq = 0;

export function addLeaveEntry(date: string, kind: LeaveKind, note: string | null): LeaveEntryDto {
  if (leaveEntries.some((e) => e.date === date)) throw new Error(`Für den ${date} gibt es bereits einen Eintrag.`);
  const entry: LeaveEntryDto = { id: `le${++entrySeq}`, date, kind, note };
  leaveEntries.push(entry);
  return entry;
}

export function removeLeaveEntry(id: string): void {
  const i = leaveEntries.findIndex((e) => e.id === id);
  if (i < 0) throw new Error(`Eintrag nicht gefunden: ${id}`);
  leaveEntries.splice(i, 1);
}

interface Candidate {
  start: number;
  end: number;
  leaveDays: number;
  holidaysUsed: number;
  holidayCount: number;
  bridges: string[];
  holidays: HolidayDto[];
}

const MAX_BLOCK_DAYS = 17;

/**
 * Wie das Backend: jeder zusammenhängende Zeitraum bis 17 Tage ist ein Kandidat; gewertet wird nach freien Tagen
 * (mehr ist besser), Urlaubstagen (weniger ist besser), genutzten Feiertagen und frühestem Beginn. Bei mehreren
 * Blöcken wird gierig aufgefüllt: der beste Block, dann der beste nicht überlappende mit dem Restkontingent.
 */
export function recommendLeave(
  year: number, days: number | undefined, blocks: number, trips: TripDto[], participates: (tripId: string) => boolean,
  holidays: (y: number, sub: string) => HolidayDto[],
): LeaveRecommendationDto {
  const { settings } = settingsFor(year);
  const budget = days ?? leaveOverview(year, trips, participates, holidays).summary.remaining;
  const k = Math.min(Math.max(1, blocks), 4);
  if (budget <= 0) {
    return { year, daysRequested: Math.max(0, budget), blocksRequested: k, holidaysAvailable: true, note: 'Kein Restkontingent in diesem Jahr – gib vor, wie viele Urlaubstage du planen willst.', proposals: [] };
  }
  const holidayList = holidaysAround(year, settings, holidays);
  const taken = new Set<string>();
  for (const t of trips) {
    if (participates(t.id) && t.startDate && t.endDate && t.status !== 'IDEA' && t.status !== 'ARCHIVED') {
      for (let d = parseIsoDate(t.startDate), end = parseIsoDate(t.endDate); d <= end; d = new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1)) {
        taken.add(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`);
      }
    }
  }
  const blocked = new Set(leaveEntries.filter((e) => e.kind === 'BLOCKED').map((e) => e.date));
  const today = todayIso();
  const calendar = dayList(today > `${year}-01-01` ? today : `${year}-01-01`, `${year + 1}-12-31`, settings, holidayList, blocked, taken);
  // Brückentag: Arbeitstag direkt neben einem Feiertag – der Klassiker ist der Freitag nach Himmelfahrt.
  const bridge = calendar.map((d, i) => isWorkday(d) && (calendar[i - 1]?.holiday != null || calendar[i + 1]?.holiday != null));

  const candidates: Candidate[] = [];
  for (let a = 0; a < calendar.length; a++) {
    if (!calendar[a].available) continue;
    let leaveDays = 0;
    let holidaysUsed = 0;
    let holidayCount = 0;
    const holidays: HolidayDto[] = [];
    for (let b = a; b < Math.min(calendar.length, a + MAX_BLOCK_DAYS); b++) {
      const d = calendar[b];
      if (!d.available) break;
      if (isWorkday(d)) leaveDays++;
      if (d.holiday) {
        holidayCount++;
        holidays.push(d.holiday);
        if (d.working) holidaysUsed++;
      }
      if (leaveDays > budget) break;
      if (!leaveDays) continue;
      const bridges = calendar.slice(a, b + 1).filter((_, i) => bridge[a + i]).map((x) => x.date);
      candidates.push({ start: a, end: b + 1, leaveDays, holidaysUsed, holidayCount, bridges, holidays: [...holidays] });
    }
  }
  const bestFirst = (x: Candidate, y: Candidate) =>
    (y.end - y.start) - (x.end - x.start) || x.leaveDays - y.leaveDays || y.holidaysUsed - x.holidaysUsed || y.holidayCount - x.holidayCount || x.start - y.start;
  candidates.sort(bestFirst);

  const chosen: Candidate[] = [];
  const overlaps = (c: Candidate) => chosen.some((s) => c.start < s.end && s.start < c.end);
  if (k === 1) {
    for (const c of candidates) {
      if (chosen.length === 8) break;
      if (!overlaps(c)) chosen.push(c);
    }
  } else {
    let rest = budget;
    for (const c of candidates) {
      if (chosen.length === k || rest <= 0) break;
      if (overlaps(c) || c.leaveDays > rest) continue;
      chosen.push(c);
      rest -= c.leaveDays;
    }
    chosen.sort((x, y) => x.start - y.start);
  }

  const proposals: LeaveProposalDto[] = chosen.map((c) => {
    const start = calendar[c.start].date;
    const end = calendar[c.end - 1].date;
    const byYear: Record<string, number> = {};
    for (let i = c.start; i < c.end; i++) {
      if (!isWorkday(calendar[i])) continue;
      const y = calendar[i].date.slice(0, 4);
      byYear[y] = (byYear[y] ?? 0) + 1;
    }
    const freeDays = c.end - c.start;
    return {
      startDate: start, endDate: end, leaveDays: c.leaveDays, freeDays,
      freeDaysPerLeaveDay: Math.round((freeDays / c.leaveDays) * 100) / 100, holidaysUsed: c.holidaysUsed, holidays: c.holidays,
      bridgeDays: c.bridges, leaveDaysByYear: byYear,
    };
  });
  // wie das Backend: daysRequested ist der Wunsch (ohne Angabe das Restkontingent), nicht die Summe der Blöcke –
  // bei einem Block listet proposals Alternativen
  const note = proposals.length ? null : `Für ${budget} Urlaubstage ist kein zusammenhängender Block mehr frei.`;
  return { year, daysRequested: budget, blocksRequested: k, holidaysAvailable: true, note, proposals };
}

/** Urlaubstage je möglichem Zeitraum einer Reise – gerechnet mit den (Standard-)Einstellungen des Betrachters. */
export function tripLeaveCost(trip: TripDto, holidays: (y: number, sub: string) => HolidayDto[]): TripLeaveCostDto {
  const year = trip.startDate ? Number(trip.startDate.slice(0, 4)) : new Date().getFullYear();
  const { settings } = settingsFor(year);
  const holidayList = holidaysAround(year, settings, holidays);
  const periods: PeriodLeaveCostDto[] = (trip.periods ?? []).map((p) => ({
    periodId: p.id, startDate: p.startDate, endDate: p.endDate, preferred: p.preferred,
    leaveDays: leaveDaysBetween(p.startDate, p.endDate, settings, holidayList), cheapest: false,
  }));
  const min = Math.min(...periods.map((p) => p.leaveDays));
  for (const p of periods) p.cheapest = p.leaveDays === min;
  return {
    tripId: trip.id, title: trip.title, periods,
    fixedLeaveDays: trip.startDate && trip.endDate ? leaveDaysBetween(trip.startDate, trip.endDate, settings, holidayList) : null,
    workingDays: settings.workingDays, subdivision: settings.subdivision,
  };
}
