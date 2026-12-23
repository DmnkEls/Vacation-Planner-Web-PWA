import { describe, expect, it } from 'vitest';
import { comparedText, defaultMoment, minutesBetween, momentFor, rideLabel, shiftLocal, spanLabel } from './transfers';

const ride = {
  mode: 'BUS' as const, line: '25', headsign: 'Strand', leaveAt: '', boardStop: '', boardAt: '', alightStop: '', alightAt: '', arriveAt: '', walkMinutes: 6,
};

describe('Transferzeiten', () => {
  it('rechnet mit Ortszeiten über Mitternacht', () => {
    expect(shiftLocal('2027-05-14T23:50', 45)).toBe('2027-05-15T00:35');
    expect(minutesBetween('2027-05-14T23:50:00', '2027-05-15T00:35')).toBe(45);
  });
  it('schlägt Ausgang und Ankunft am Flughafen vor', () => {
    expect(defaultMoment('2027-05-14T08:35', false, true)).toBe('2027-05-14T09:20');
    expect(defaultMoment('2027-05-21T20:10', true, true)).toBe('2027-05-21T18:10');
    expect(defaultMoment('2027-05-21T20:10', true, false)).toBe('2027-05-21T19:55');
  });
  it('legt die eingegebene Uhrzeit auf den passenden Tag', () => {
    expect(momentFor('2027-05-14T23:40', '00:30', false)).toBe('2027-05-15T00:30');
    expect(momentFor('2027-05-14T08:35', '09:00', false)).toBe('2027-05-14T09:00');
    expect(momentFor('2027-05-14T00:40', '23:00', true)).toBe('2027-05-13T23:00');
  });
  it('benennt Dauer und Linie', () => {
    expect(['45', '120', '130'].map((m) => spanLabel(Number(m)))).toEqual(['45 Min.', '2 Std.', '2 Std. 10 Min.']);
    expect(rideLabel(ride)).toBe('Bus 25 Richtung Strand');
    expect(rideLabel({ ...ride, line: 'Aerobus', headsign: '' })).toBe('Aerobus');
  });
  it('nennt den Vergleichstag', () => {
    const found = { status: 'OK' as const, windowStart: '2027-05-14T09:20:00', windowEnd: '', comparedDay: '2027-04-23', fetchedAt: '', rides: [] };
    expect(comparedText(found)?.title).toMatch(/^Fahrplan für den 14\. Mai noch nicht da$/);
    expect(comparedText(found)?.note).toContain('Freitag');
  });
});
