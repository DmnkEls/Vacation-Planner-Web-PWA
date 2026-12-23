import { describe, expect, it } from 'vitest';
import { pageTitle } from './pageTitle';

describe('pageTitle', () => {
  it('nennt bei einer Reise zuerst den Bereich, dann die Reise', () => {
    expect(pageTitle({ name: 'trip-costs' }, 'Portugal 2027')).toBe('Kosten · Portugal 2027');
    expect(pageTitle({ name: 'trip-today' }, 'Portugal 2027')).toBe('Heute · Portugal 2027');
    expect(pageTitle({ name: 'trip' }, 'Portugal 2027')).toBe('Portugal 2027');
  });
  it('kommt ohne geladene Reise aus', () => {
    expect(pageTitle({ name: 'trip-costs' })).toBe('Kosten · Vacation Planner');
    expect(pageTitle({ name: 'trip' }, null)).toBe('Reise · Vacation Planner');
  });
  it('nimmt sonst den Titel der Route, auf der Startseite nur den Namen der App', () => {
    expect(pageTitle({ name: 'leave', meta: { title: 'Urlaubstage' } })).toBe('Urlaubstage · Vacation Planner');
    expect(pageTitle({ name: 'trips', meta: {} })).toBe('Vacation Planner');
  });
});
