import { describe, expect, it } from 'vitest';
import type { DeadlineDto } from '../api/client';
import {
  dayDiff, groupDeadlines, kindLabel, nextDeadline, normalizeReminderDays, relativeDayLabel,
  reminderChoiceError, reminderLabel, targetTab,
} from './deadlines';

const d = (over: Partial<DeadlineDto>): DeadlineDto => ({
  tripId: 't1', kind: 'BUDGET_PAYMENT', referenceId: 'r', title: 'Flüge Porto', dueOn: '2027-01-10',
  amountInTripCurrency: 476, status: 'OPEN', doneOn: null, doneBySource: false, ...over,
});

describe('Fristenliste', () => {
  it('benennt Arten und Status und findet den Bereich der Quelle', () => {
    expect(kindLabel('ACCOMMODATION_CANCELLATION')).toBe('Kostenlos stornieren bis');
    expect(kindLabel('ROUTE_BOARDING')).toBe('Boarding');
    expect(kindLabel('ETWAS_NEUES')).toBe('ETWAS_NEUES');
    expect(targetTab('BUDGET_PAYMENT')).toBe('trip-costs');
    expect(targetTab('ROUTE_BOARDING')).toBe('trip-routes');
    expect(targetTab('ACCOMMODATION_CHECKIN')).toBe('trip-accommodation');
  });

  it('rechnet Zeitangaben bezogen auf den Bezugstag der Liste, nicht auf die Geräteuhr', () => {
    expect(dayDiff('2027-03-01', '2027-03-01')).toBe(0);
    expect(dayDiff('2027-03-01', '2027-03-02')).toBe(1);
    expect(dayDiff('2026-12-31', '2027-01-01')).toBe(1); // Jahreswechsel ohne UTC-Verschiebung
    expect(relativeDayLabel('2027-03-01', '2027-03-01')).toBe('heute');
    expect(relativeDayLabel('2027-03-02', '2027-03-01')).toBe('morgen');
    expect(relativeDayLabel('2027-03-03', '2027-03-01')).toBe('übermorgen');
    expect(relativeDayLabel('2027-03-04', '2027-03-01')).toBe('in 3 Tagen');
    expect(relativeDayLabel('2027-02-28', '2027-03-01')).toBe('gestern');
    expect(relativeDayLabel('2027-02-26', '2027-03-01')).toBe('vor 3 Tagen');
  });

  it('teilt die Liste in anstehend, verpasst und erledigt – jeden Block nach Datum', () => {
    const groups = groupDeadlines([
      d({ referenceId: 'b', dueOn: '2027-01-12' }),
      d({ referenceId: 'a', dueOn: '2027-01-10', status: 'MISSED' }),
      d({ referenceId: 'c', dueOn: '2027-01-11', status: 'DONE', doneOn: '2027-01-05', doneBySource: true }),
      d({ referenceId: 'd', dueOn: '2027-01-11', kind: 'ACCOMMODATION_CANCELLATION', title: 'Hotel' }),
    ]);
    expect(groups.upcoming.map((x) => x.referenceId)).toEqual(['d', 'b']);
    expect(groups.missed.map((x) => x.referenceId)).toEqual(['a']);
    expect(groups.done.map((x) => x.referenceId)).toEqual(['c']);
    expect(nextDeadline(groups, '2027-01-10')?.referenceId).toBe('d');
    expect(nextDeadline(groupDeadlines([d({ status: 'DONE' })]), '2027-01-10')).toBeNull();
  });

  it('formuliert die Erinnerungs-Abstände und prüft eine Auswahl wie das Backend', () => {
    expect(reminderLabel([7, 2])).toBe('7 und 2 Tage vorher');
    expect(reminderLabel([14, 7, 3])).toBe('14, 7 und 3 Tage vorher');
    expect(reminderLabel([1])).toBe('1 Tag vorher');
    expect(reminderLabel([5])).toBe('5 Tage vorher');
    expect(reminderLabel([])).toBe('ohne Vorlauf');
    expect(reminderChoiceError([])).toBe('Mindestens ein Abstand ist nötig.');
    expect(reminderChoiceError([1, 2, 3, 4, 5, 6])).toBe('Höchstens 5 Abstände sind möglich.');
    expect(reminderChoiceError([7, 2])).toBeNull();
    expect(normalizeReminderDays([2, 14, 7, 2])).toEqual([14, 7, 2]);
  });
});
