import { describe, expect, it } from 'vitest';
import { TRIP_SECTIONS, sectionTitle } from './tripSections';

describe('tripSections', () => {
  it('liefert den Titel einer Unterseite und null für die Übersicht', () => {
    expect(sectionTitle('trip-costs')).toBe('Kosten');
    expect(sectionTitle('trip-people')).toBe('Personen');
    expect(sectionTitle('trip')).toBeNull();
    expect(sectionTitle(undefined)).toBeNull();
  });

  it('führt alle sieben Bereiche genau einmal', () => {
    expect(new Set(TRIP_SECTIONS.map((s) => s.name)).size).toBe(7);
  });
});
