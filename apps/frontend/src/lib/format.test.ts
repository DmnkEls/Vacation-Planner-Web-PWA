import { describe, expect, it } from 'vitest';
import { formatDate, formatMoney, parseAmount, todayIso } from './format';

describe('format', () => {
  it('todayIso liefert das lokale Datum als ISO-Tag', () => {
    expect(todayIso(new Date(2027, 0, 5, 23, 30))).toBe('2027-01-05');
    expect(todayIso(new Date(2027, 10, 1, 0, 5))).toBe('2027-11-01');
  });

  it('formatDate gibt ohne Datum einen Gedankenstrich aus', () => {
    expect(formatDate(null)).toBe('');
    expect(formatDate('2027-02-01')).toMatch(/^1\.\s*Feb\.$/);
    expect(formatDate('2027-02-01', true)).toMatch(/2027$/);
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
