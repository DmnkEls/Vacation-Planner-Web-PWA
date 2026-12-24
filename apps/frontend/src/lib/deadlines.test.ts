import { describe, expect, it } from 'vitest';
import type { DeadlineDto } from '../api/client';
import {
  dateParts, dayDiff, deadlineNote, deadlineTitle, groupDeadlines, kindLabel, normalizeReminderDays, relativeDayLabel,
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

  it('trennt Offenes von Erledigtem; Überfälliges steht oben, vergangene Termine fehlen', () => {
    const groups = groupDeadlines([
      d({ referenceId: 'b', dueOn: '2027-01-12' }),
      d({ referenceId: 'spät', dueOn: '2027-01-08', status: 'MISSED' }),
      d({ referenceId: 'geflogen', dueOn: '2027-01-07', status: 'MISSED', kind: 'ROUTE_BOARDING' }),
      d({ referenceId: 'eingecheckt', dueOn: '2027-01-07', status: 'MISSED', kind: 'ACCOMMODATION_CHECKIN' }),
      d({ referenceId: 'storno', dueOn: '2027-01-07', status: 'MISSED', kind: 'ACCOMMODATION_CANCELLATION' }),
      d({ referenceId: 'c', dueOn: '2027-01-11', status: 'DONE', doneOn: '2027-01-05', doneBySource: true }),
      d({ referenceId: 'd', dueOn: '2027-01-12', kind: 'ACCOMMODATION_CANCELLATION', title: 'Hotel' }),
    ]);
    expect(groups.open.map((x) => x.referenceId)).toEqual(['spät', 'd', 'b']);
    expect(groups.done.map((x) => x.referenceId)).toEqual(['c']);
  });

  const today = '2027-01-10';
  const plain = (text: string) => text.replace(/\u00a0/g, ' ');

  it('sagt in der zweiten Zeile, welche Reise oder worum es geht, und den Abstand nur in den nächsten 30 Tagen', () => {
    const note = (over: Partial<DeadlineDto>, trip?: string) => plain(deadlineNote(d(over), today, trip));
    expect(note({ dueOn: '2027-01-30' }, 'Portugal 2027')).toBe('Portugal 2027, in 20 Tagen');
    expect(note({ dueOn: '2027-02-09' }, 'Portugal 2027')).toBe('Portugal 2027, in 30 Tagen');
    expect(note({ dueOn: '2027-02-10' }, 'Portugal 2027')).toBe('Portugal 2027');
    expect(note({ dueOn: '2027-01-30' })).toBe('Zahlung, in 20 Tagen');
    expect(note({ dueOn: '2027-03-01', kind: 'ROUTE_BOARDING' })).toBe('Boarding');
    expect(note({ dueOn: '2027-03-01', kind: 'ACCOMMODATION_CANCELLATION' })).toBe('Letzter Tag, kostenlos zu stornieren');
    expect(note({ dueOn: '2027-03-01', kind: 'ACCOMMODATION_CANCELLATION' }, 'Norwegen')).toBe('Stornofrist, Norwegen');
    expect(note({ dueOn: '2027-01-06', status: 'MISSED' }, 'Portugal 2027')).toBe('Vor 4 Tagen fällig, Portugal 2027');
    expect(note({ dueOn: '2027-01-09', status: 'MISSED' })).toBe('Gestern fällig');
    expect(note({ status: 'DONE', doneOn: '2027-01-04', doneBySource: true })).toMatch(/^Bezahlt am 4\. Jan/);
    expect(note({ status: 'DONE', doneOn: '2027-01-04', kind: 'ACCOMMODATION_CANCELLATION' })).toMatch(/^Erledigt am 4\. Jan/);
  });

  it('nennt den Check-in über alle Reisen beim Namen und hält die Flugnummer zusammen', () => {
    expect(deadlineTitle(d({ kind: 'ACCOMMODATION_CHECKIN', title: 'Fjordhus' }), 'Norwegen')).toBe('Check-in Fjordhus');
    expect(deadlineTitle(d({ kind: 'ACCOMMODATION_CHECKIN', title: 'Fjordhus' }))).toBe('Fjordhus');
    expect(deadlineTitle(d({ kind: 'ROUTE_BOARDING', title: 'Flug HAM → LIS (TP 573)' }))).toBe('Flug HAM → LIS (TP\u00a0573)');
  });

  it('zerlegt das Datum für die Spalte links; das Jahr steht nur dabei, wenn es weit weg ist', () => {
    expect(dateParts('2027-02-13', today)).toEqual({ day: '13', month: expect.stringMatching(/^Feb/), year: '' });
    expect(dateParts('2028-01-05', today)).toEqual({ day: '5', month: expect.stringMatching(/^Jan/), year: '2028' });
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
