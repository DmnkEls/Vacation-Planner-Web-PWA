import { describe, expect, it } from 'vitest';
import { formatRate, formatRateDate } from './exchangeRate';

describe('formatRate', () => {
  it('kürzt auf fünf gültige Stellen mit Komma', () => {
    expect(formatRate(0.00625)).toBe('0,00625');
    expect(formatRate(152.3809524)).toBe('152,38');
    expect(formatRate(0.919617)).toBe('0,91962');
    expect(formatRate(1)).toBe('1');
  });

  it('schreibt sehr kleine Kurse ohne Exponent', () => {
    expect(formatRate(0.00000005791)).toBe('0,00000005791');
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
