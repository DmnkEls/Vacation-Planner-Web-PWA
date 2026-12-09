import { describe, expect, it } from 'vitest';
import { currencyForCountry } from './countryCurrency';

describe('currencyForCountry', () => {
  it('kennt Euro-Länder und andere', () => {
    expect(currencyForCountry('PT')).toBe('EUR');
    expect(currencyForCountry('ch')).toBe('CHF');
    expect(currencyForCountry(' tr ')).toBe('TRY');
  });
  it('gibt null zurück, wenn unbekannt oder leer', () => {
    expect(currencyForCountry('ZZ')).toBeNull();
    expect(currencyForCountry(undefined)).toBeNull();
    expect(currencyForCountry('')).toBeNull();
  });
});
