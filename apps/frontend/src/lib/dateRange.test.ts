import { describe, expect, it } from 'vitest';
import { inSpan, nightsBetween, pickDay } from './dateRange';

describe('pickDay', () => {
  it('erster Tipp setzt den Start', () => {
    expect(pickDay({ start: '', end: '' }, '2027-05-10')).toEqual({ start: '2027-05-10', end: '' });
  });
  it('zweiter Tipp nach dem Start setzt das Ende', () => {
    expect(pickDay({ start: '2027-05-10', end: '' }, '2027-05-17')).toEqual({ start: '2027-05-10', end: '2027-05-17' });
  });
  it('ein Tag vor dem Start wird zum neuen Start', () => {
    expect(pickDay({ start: '2027-05-10', end: '' }, '2027-05-03')).toEqual({ start: '2027-05-03', end: '' });
  });
  it('dritter Tipp beginnt neu', () => {
    expect(pickDay({ start: '2027-05-10', end: '2027-05-17' }, '2027-06-01')).toEqual({ start: '2027-06-01', end: '' });
  });
  it('derselbe Tag ist ein Tag-Bereich, außer es muss mindestens eine Nacht sein', () => {
    expect(pickDay({ start: '2027-05-10', end: '' }, '2027-05-10')).toEqual({ start: '2027-05-10', end: '2027-05-10' });
    expect(pickDay({ start: '2027-05-10', end: '' }, '2027-05-10', false)).toEqual({ start: '2027-05-10', end: '' });
  });
});

describe('nightsBetween / inSpan', () => {
  it('zählt Nächte, auch über Monats- und Zeitumstellungsgrenzen', () => {
    expect(nightsBetween('2027-05-10', '2027-05-17')).toBe(7);
    expect(nightsBetween('2027-03-27', '2027-03-29')).toBe(2); // Zeitumstellung
    expect(nightsBetween('', '2027-05-17')).toBeNull();
  });
  it('inSpan nur zwischen den Rändern', () => {
    expect(inSpan('2027-05-12', '2027-05-10', '2027-05-17')).toBe(true);
    expect(inSpan('2027-05-10', '2027-05-10', '2027-05-17')).toBe(false);
    expect(inSpan('2027-05-12', '2027-05-10', '')).toBe(false);
  });
});
