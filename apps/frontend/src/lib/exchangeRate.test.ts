import { describe, expect, it } from 'vitest';
import { parseRate } from './accommodation';
import { formatRate, formatRateDate } from './exchangeRate';

describe('formatRate', () => {
  it('kürzt auf fünf gültige Stellen mit Komma', () => {
    expect(formatRate(0.00625)).toBe('0,00625');
    expect(formatRate(152.3809524)).toBe('152,38');
    expect(formatRate(0.919617)).toBe('0,91962');
    expect(formatRate(1)).toBe('1');
  });

  it('schreibt sehr kleine Kurse ohne Exponent und mit höchstens sechs Nachkommastellen', () => {
    expect(formatRate(0.00000005791)).toBe('0,000001');
    expect(formatRate(0.0000557)).toBe('0,000056');
  });

  it('liefert Kurse, die parseRate wieder annimmt (JPY: 0,0057369)', () => {
    for (const rate of [0.0057369, 0.0057, 0.919617, 152.3809524, 0.000055, 1]) {
      expect(parseRate(formatRate(rate))).not.toBeNull();
    }
    expect(formatRate(0.0057369)).toBe('0,005737');
  });

  it('liefert für Unsinn einen leeren Text', () => {
    expect(formatRate(0)).toBe('');
    expect(formatRate(Number.NaN)).toBe('');
  });
});

describe('formatRateDate', () => {
  it('schreibt das Datum deutsch', () => {
    expect(formatRateDate('2026-12-04')).toBe('4.12.2026');
  });
});
