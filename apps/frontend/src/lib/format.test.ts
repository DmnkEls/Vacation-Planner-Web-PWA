import { describe, expect, it } from 'vitest';
import { cleanPlace, formatDate, formatDay, formatMoney, formatNearDate, formatRange, joinPlace, parseAmount, shortPlace, todayIso } from './format';

describe('format', () => {
  it('nennt einen Tag mit Wochentag, das Jahr nur bei weit entfernten Tagen', () => {
    expect(formatDay('2027-02-25', '2026-12-23')).toBe('Do, 25. Feb.');
    expect(formatDay('2028-02-25', '2026-12-23')).toMatch(/^Fr, 25\. Feb.* 2028$/);
  });

  it('fügt Adresse und Ort zusammen, ohne den Ort zu wiederholen', () => {
    expect(joinPlace('Rua do Farol 12, 8400-505 Carvoeiro, Portugal', 'Carvoeiro, Portugal')).toBe('Rua do Farol 12, 8400-505 Carvoeiro, Portugal');
    expect(joinPlace('Hamburg Hauptbahnhof', 'Hamburg')).toBe('Hamburg Hauptbahnhof, Hamburg');
    expect(joinPlace('Ferragudo', 'Ferragudo')).toBe('Ferragudo');
    expect(joinPlace(' ', 'Lagos')).toBe('Lagos');
    expect(joinPlace('Hafen', null)).toBe('Hafen');
    expect(joinPlace()).toBe('');
  });

  it('todayIso liefert das lokale Datum als ISO-Tag', () => {
    expect(todayIso(new Date(2027, 0, 5, 23, 30))).toBe('2027-01-05');
    expect(todayIso(new Date(2027, 10, 1, 0, 5))).toBe('2027-11-01');
  });

  it('formatDate gibt ohne Datum einen Gedankenstrich aus', () => {
    expect(formatDate(null)).toBe('');
    expect(formatDate('2027-02-01')).toMatch(/^1\.\s*Feb\.$/);
    expect(formatDate('2027-02-01', true)).toMatch(/2027$/);
  });

  it('formatRange nennt einen gemeinsamen Monat nur einmal', () => {
    expect(formatRange('2027-05-22', '2027-05-30')).toBe('22. – 30. Mai 2027');
    expect(formatRange('2027-02-25', '2027-03-11')).toBe('25. Feb. – 11. März 2027');
    expect(formatRange('2026-05-22', '2027-05-30')).toBe('22. Mai – 30. Mai 2027');
    expect(formatRange('2027-05-22', '2027-05-22')).toBe('22. Mai 2027');
    expect(formatRange('2027-05-22')).toBe('ab 22. Mai 2027');
    expect(formatRange()).toBe('Zeitraum offen');
  });

  it('formatNearDate nennt das Jahr erst, wenn der Tag weit weg ist', () => {
    expect(formatNearDate('2027-02-25', '2026-12-23')).toBe('25. Feb.');
    expect(formatNearDate('2027-12-20', '2026-12-23')).toBe('20. Dez. 2027');
  });

  it('cleanPlace nennt jeden Teil nur einmal', () => {
    expect(cleanPlace('Island, Island')).toBe('Island');
    expect(cleanPlace('Singapur, Singapur, Singapur')).toBe('Singapur');
    expect(cleanPlace('Lagos, Algarve, Portugal')).toBe('Lagos, Algarve, Portugal');
    expect(cleanPlace(null)).toBe('');
  });

  it('shortPlace kürzt auf den Ort', () => {
    expect(shortPlace('Algarve, Portugal')).toBe('Algarve');
    expect(shortPlace('Wien')).toBe('Wien');
    expect(shortPlace(null)).toBe('');
  });

  it('parseAmount versteht deutsches und englisches Zahlenformat', () => {
    expect(parseAmount('1.234,50')).toBe(1234.5);
    expect(parseAmount('12.5')).toBe(12.5);
    expect(parseAmount('0')).toBeNull();
    expect(parseAmount('abc')).toBeNull();
  });

  it('formatMoney formatiert in der gewünschten Währung', () => {
    // Intl setzt ein geschütztes Leerzeichen vor dem Euro-Zeichen
    expect(formatMoney(1234.5, 'EUR').replace(/\u00a0/g, ' ')).toBe('1.234,50 €');
    expect(formatMoney(20, 'USD')).toContain('$');
  });
});
