import { describe, expect, it } from 'vitest';
import type { LeaveEntryDto, LeaveProposalDto, LeaveSummaryDto, PeriodLeaveCostDto } from '../api/client';
import { formatDate } from './format';
import {
  DEFAULT_ALLOWANCE_DAYS, MAX_BLOCKS, entriesSorted, formatRatio, holidayList, leaveDaysLabel, leaveEntryLabel,
  leaveSettingsFormOf, plannedBreakdown, periodLeaveLabel, proposalDetails, proposalHeadline, proposalRange,
  recommendationHeadline, remainingHeadline, toLeaveSettingsInput, toRecommendationQuery,
} from './leave';

// Datumformate stammen aus formatDate – hier nur zusammensetzen, damit die Tests nicht an der Locale hängen
const fd = (iso: string, withYear = false) => formatDate(iso, withYear);
const nbsp = (s: string) => s.replace(/\u00a0/g, ' ');

const summary = (over: Partial<LeaveSummaryDto>): LeaveSummaryDto => ({
  allowanceDays: 30, fromTrips: 0, ownEntries: 0, plannedTotal: 0, remaining: 30, ...over,
});

const h = (date: string, name: string) => ({ date, name });

/** Das Beispiel aus dem Issue: Sa 25.12.2027 bis Sa 2.1.2028 – 5 Urlaubstage, 9 freie Tage, kein Feiertag auf einem Arbeitstag. */
const weihnachten = (over: Partial<LeaveProposalDto> = {}): LeaveProposalDto => ({
  startDate: '2027-12-25', endDate: '2028-01-02', leaveDays: 5, freeDays: 9, freeDaysPerLeaveDay: 1.8, holidaysUsed: 0,
  holidays: [h('2027-12-25', '1. Weihnachtstag'), h('2027-12-26', '2. Weihnachtstag'), h('2028-01-01', 'Neujahr')],
  bridgeDays: [], leaveDaysByYear: { '2027': 5 }, ...over,
});

describe('Urlaubstage: Texte', () => {
  it('unterscheidet Singular und Plural bei Urlaubstagen und freien Tagen und formatiert den Quotienten deutsch', () => {
    expect(leaveDaysLabel(1)).toBe('1 Urlaubstag');
    expect(leaveDaysLabel(5)).toBe('5 Urlaubstage');
    expect(DEFAULT_ALLOWANCE_DAYS).toBe(30);
    expect(MAX_BLOCKS).toBe(4);
    expect(formatRatio(2.2)).toBe('2,20');
    expect(formatRatio(1.8)).toBe('1,80');
  });

  it('fasst das Restkontingent in einer Kopfzeile zusammen und rechnet auf, wo die Tage stecken', () => {
    expect(remainingHeadline(summary({}))).toBe('30 Urlaubstage verfügbar');
    expect(remainingHeadline(summary({ allowanceDays: 1 }))).toBe('1 Urlaubstag verfügbar');
    expect(remainingHeadline(summary({ fromTrips: 4, ownEntries: 2, plannedTotal: 6, remaining: 24 }))).toBe('24 Urlaubstage von 30 übrig');
    expect(remainingHeadline(summary({ fromTrips: 4, ownEntries: 2, plannedTotal: 6, allowanceDays: 6, remaining: 0 })))
      .toBe('Alle 6 Urlaubstage verplant');
    expect(plannedBreakdown(summary({ fromTrips: 4, ownEntries: 2, plannedTotal: 6, remaining: 24 })))
      .toBe('4 Urlaubstage durch Reisen · 2 eigene Einträge');
    expect(plannedBreakdown(summary({ fromTrips: 1, ownEntries: 1, plannedTotal: 2, remaining: 28 })))
      .toBe('1 Urlaubstag durch Reisen · 1 eigener Eintrag');
    expect(plannedBreakdown(summary({}))).toBe('');
  });

  it('benennt einen Vorschlag mit Preis, Ertrag und Quotient', () => {
    expect(proposalHeadline(weihnachten())).toBe('5 Urlaubstage · 9 freie Tage · 1,80 je Urlaubstag');
    expect(proposalHeadline(weihnachten({ leaveDays: 1, freeDays: 1, freeDaysPerLeaveDay: 1 })))
      .toBe('1 Urlaubstag · 1 freier Tag · 1,00 je Urlaubstag');
    expect(nbsp(holidayList(weihnachten().holidays)))
      .toBe(`1. Weihnachtstag (${fd('2027-12-25')}), 2. Weihnachtstag (${fd('2027-12-26')}), Neujahr (${fd('2028-01-01')})`);
  });

  it('erklärt, was einen Block frei macht: genutzte Feiertage, Wochenend-Feiertage, Brückentage und Jahreswechsel', () => {
    // Feiertage auf Arbeitstagen sparen Urlaubstage – sie werden zuerst genannt
    expect(nbsp(proposalDetails(weihnachten({
      startDate: '2027-03-19', endDate: '2027-03-29', freeDays: 11, freeDaysPerLeaveDay: 2.2, holidaysUsed: 2,
      holidays: [h('2027-03-26', 'Karfreitag'), h('2027-03-29', 'Ostermontag')], bridgeDays: ['2027-03-25'],
    })))).toBe(`Feiertage: Karfreitag (${fd('2027-03-26')}), Ostermontag (${fd('2027-03-29')}) · Brückentag: ${fd('2027-03-25')}`);
    // ein Brückentag über Pfingsten: Fr 14.5. genommen, Sa 15.5./So 16.5. und Mo 17.5. frei – 4 Tage für 1 Urlaubstag
    expect(nbsp(proposalDetails(weihnachten({
      startDate: '2027-05-14', endDate: '2027-05-17', leaveDays: 1, freeDays: 4, freeDaysPerLeaveDay: 4, holidaysUsed: 1,
      holidays: [h('2027-05-17', 'Pfingstmontag')], bridgeDays: ['2027-05-14'], leaveDaysByYear: {},
    })))).toBe(`Feiertage: Pfingstmontag (${fd('2027-05-17')}) · Brückentag: ${fd('2027-05-14')}`);
    // Feiertage am Wochenende sparen nichts, stehen aber dabei
    expect(nbsp(proposalDetails(weihnachten())))
      .toBe(`Feiertage am Wochenende: 1. Weihnachtstag (${fd('2027-12-25')}), 2. Weihnachtstag (${fd('2027-12-26')}), Neujahr (${fd('2028-01-01')})`);
    // Block über den Jahreswechsel: die Urlaubstage kommen aus zwei Kontingenten
    expect(proposalDetails(weihnachten({ leaveDaysByYear: { '2027': 2, '2028': 3 } }))).toContain('2 Urlaubstage aus 2027 · 3 Urlaubstage aus 2028');
    expect(nbsp(proposalDetails(weihnachten({
      startDate: '2027-09-04', endDate: '2027-09-12', holidays: [], bridgeDays: ['2027-09-06', '2027-09-10'],
    })))).toBe(`Brückentage: ${fd('2027-09-06')}, ${fd('2027-09-10')}`);
    // nur Wochenende: nur der Zeitraum, keine zweite Zeile
    expect(proposalDetails(weihnachten({ holidays: [] }))).toBe('');
  });

  it('nennt den Zeitraum eines Blocks mit Jahreszahl am Ende, über den Jahreswechsel mit beiden', () => {
    expect(nbsp(proposalRange(weihnachten()))).toBe(`${fd('2027-12-25', true)} – ${fd('2028-01-02', true)}`);
    expect(nbsp(proposalRange(weihnachten({ startDate: '2027-03-19', endDate: '2027-03-29' })))).toBe(`${fd('2027-03-19')} – ${fd('2027-03-29', true)}`);
  });

  it('benennt eigene Einträge und sortiert sie nach Datum, am selben Tag Sperrtage vor Urlaubstagen', () => {
    const e = (over: Partial<LeaveEntryDto>): LeaveEntryDto => ({ id: 'x', date: '2027-05-07', kind: 'LEAVE', note: null, ...over });
    expect(nbsp(leaveEntryLabel(e({})))).toBe(`${fd('2027-05-07', true)} · Urlaubstag`);
    expect(nbsp(leaveEntryLabel(e({ kind: 'BLOCKED', note: 'Projektabschluss' })))).toBe(`${fd('2027-05-07', true)} · Sperrtag · Projektabschluss`);
    const sorted = entriesSorted([
      e({ id: 'c', date: '2027-12-24', kind: 'BLOCKED' }),
      e({ id: 'b', date: '2027-05-07', kind: 'LEAVE' }),
      e({ id: 'a', date: '2027-05-04', kind: 'BLOCKED' }),
      e({ id: 'd', date: '2027-05-07', kind: 'BLOCKED', note: 'Vormittag' }),
    ]);
    expect(sorted.map((x) => x.id)).toEqual(['a', 'd', 'b', 'c']);
  });

  it('markiert den sparsamsten Zeitraum einer Reise', () => {
    const p = (over: Partial<PeriodLeaveCostDto>): PeriodLeaveCostDto => ({
      periodId: 'p', startDate: '2027-05-15', endDate: '2027-05-23', leaveDays: 4, preferred: false, cheapest: false, ...over,
    });
    expect(periodLeaveLabel(p({ cheapest: true }))).toBe('4 Urlaubstage · sparsamster Zeitraum');
    expect(periodLeaveLabel(p({ leaveDays: 5 }))).toBe('5 Urlaubstage');
  });
});

describe('Urlaubstage: Formulare', () => {
  it('füllt das Einstellungsformular aus gespeicherten oder Standardwerten und prüft wie das Backend', () => {
    expect(leaveSettingsFormOf({ year: 2027, allowanceDays: 30, workingDays: [5, 1], subdivision: null }))
      .toEqual({ allowanceDays: '30', workingDays: [1, 5], subdivision: '' });
    expect(leaveSettingsFormOf({ year: 2027, allowanceDays: 28, workingDays: [1, 2, 3, 4, 5], subdivision: 'nw' }))
      .toEqual({ allowanceDays: '28', workingDays: [1, 2, 3, 4, 5], subdivision: 'nw' });

    const form = { allowanceDays: '30', workingDays: [5, 1, 2, 3, 4], subdivision: ' NW ' };
    expect(toLeaveSettingsInput(form)).toEqual({ input: { allowanceDays: 30, workingDays: [1, 2, 3, 4, 5], subdivision: 'nw' }, error: null });
    expect(toLeaveSettingsInput({ ...form, allowanceDays: ' 0 ', subdivision: '' }))
      .toEqual({ input: { allowanceDays: 0, workingDays: [1, 2, 3, 4, 5], subdivision: null }, error: null });
    // was das Backend mit 422 ablehnt, scheitert schon am Formular – mit dessen Meldung
    expect(toLeaveSettingsInput({ ...form, allowanceDays: 'abc' }).error).toBe('Das Urlaubskontingent ist eine ganze Zahl von Tagen, z. B. 30.');
    expect(toLeaveSettingsInput({ ...form, allowanceDays: '30,5' }).error).toBe('Das Urlaubskontingent ist eine ganze Zahl von Tagen, z. B. 30.');
    expect(toLeaveSettingsInput({ ...form, allowanceDays: '367' }).error).toBe('Das Urlaubskontingent muss zwischen 0 und 366 Tagen liegen.');
    expect(toLeaveSettingsInput({ ...form, workingDays: [] }).error).toBe('Mindestens ein Arbeitstag pro Woche ist nötig.');
  });

  it('übersetzt den Wunsch für die Empfehlung: leer heißt Restkontingent, Blöcke 1 bis 4', () => {
    expect(toRecommendationQuery('', '1', 26)).toEqual({ query: { days: undefined, blocks: 1 }, error: null });
    expect(toRecommendationQuery(' 5 ', '2', 26)).toEqual({ query: { days: 5, blocks: 2 }, error: null });
    expect(toRecommendationQuery('0', '4', 26)).toEqual({ query: { days: 0, blocks: 4 }, error: null });
    expect(toRecommendationQuery('5', '1', 0)).toEqual({ query: { days: 5, blocks: 1 }, error: null });
    expect(toRecommendationQuery('5,5', '1', 26).error).toBe('Die Urlaubstage sind eine ganze Zahl, z. B. 5 – oder leer für das Restkontingent.');
    expect(toRecommendationQuery('-1', '1', 26).error).toBe('Die Urlaubstage sind eine ganze Zahl, z. B. 5 – oder leer für das Restkontingent.');
    expect(toRecommendationQuery('', '1', 0).error).toBe('Kein Restkontingent mehr – gib vor, wie viele Urlaubstage du planen willst.');
    expect(toRecommendationQuery('5', '0', 26).error).toBe('Blöcke: 1 bis 4.');
    expect(toRecommendationQuery('5', '5', 26).error).toBe('Blöcke: 1 bis 4.');
    expect(toRecommendationQuery('5', '', 26).error).toBe('Blöcke: 1 bis 4.');
  });

  it('überschreibt die Empfehlung je nach Blöcken und Alternativen', () => {
    expect(recommendationHeadline({ daysRequested: 5, blocksRequested: 1 }, 1)).toBe('Vorschlag für 5 Urlaubstage');
    expect(recommendationHeadline({ daysRequested: 5, blocksRequested: 1 }, 6)).toBe('Die besten Blöcke für 5 Urlaubstage');
    expect(recommendationHeadline({ daysRequested: 10, blocksRequested: 2 }, 2)).toBe('Aufteilung für 10 Urlaubstage in 2 Blöcken');
    expect(recommendationHeadline({ daysRequested: 1, blocksRequested: 1 }, 3)).toBe('Die besten Blöcke für 1 Urlaubstag');
  });
});
