import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto } from '../api/client';
import { checkedPrice, computePrices, parseRate, sortOptions, toCents } from './accommodation';

// Dieselben Zahlen wie TripsFlowIT (accommodationOptionsAreCollectedComparedAndBooked): Frontend und
// Backend müssen je Nacht, gesamt und in Reiserwährung dasselbe zeigen.

const option = (over: Partial<AccommodationOptionDto>): AccommodationOptionDto => ({
  id: 'a1', tripId: 't1', name: 'Alt', placeName: null, latitude: null, longitude: null, link: null, amount: null,
  priceUnit: null, nights: null, currency: null, exchangeRate: null, tripCurrency: 'EUR', pricePerNight: null,
  priceTotal: null, pricePerNightInTripCurrency: null, priceTotalInTripCurrency: null, freeCancellationUntil: null,
  cancellationTerms: null, board: null, notes: null, status: 'WATCHING', createdAt: '2026-11-27T12:00:00.000Z',
  ...over,
});

describe('Unterkunfts-Optionen: Preise', () => {
  it('rechnet Preis je Nacht und gesamt wie das Backend', () => {
    expect(computePrices({ amount: 120, priceUnit: 'PER_NIGHT', nights: 3, exchangeRate: 1 })).toEqual({
      pricePerNight: 120, priceTotal: 360, pricePerNightInTripCurrency: 120, priceTotalInTripCurrency: 360,
    });
    // Gesamtpreis durch Nächte: 100 / 3 = 33,33; ohne Nächte bleibt „je Nacht“ offen
    expect(computePrices({ amount: 100, priceUnit: 'TOTAL', nights: 3, exchangeRate: 1 })).toMatchObject({
      pricePerNight: 33.33, priceTotal: 100,
    });
    expect(computePrices({ amount: 100, priceUnit: 'TOTAL', nights: null, exchangeRate: 1 })).toEqual({
      pricePerNight: null, priceTotal: 100, pricePerNightInTripCurrency: null, priceTotalInTripCurrency: 100,
    });
    expect(computePrices({ amount: 120, priceUnit: 'PER_NIGHT', nights: null, exchangeRate: 1 })).toEqual({
      pricePerNight: 120, priceTotal: null, pricePerNightInTripCurrency: 120, priceTotalInTripCurrency: null,
    });
  });

  it('rundet kaufmännisch über die Dezimaldarstellung, nicht über das Binärrauschen', () => {
    expect(1.005 * 100).toBeLessThan(100.5); // der Fall, an dem Math.round(x * 100) versagt
    expect(toCents(1.005)).toBe(101);
    expect(toCents(1.115)).toBe(112);
    // 1,00 € auf 200 Nächte = 0,005 → kaufmännisch 0,01
    expect(computePrices({ amount: 1, priceUnit: 'TOTAL', nights: 200, exchangeRate: 1 }).pricePerNight).toBe(0.01);
    expect(computePrices({ amount: 89.99, priceUnit: 'PER_NIGHT', nights: 3, exchangeRate: 1 }).priceTotal).toBe(269.97);
  });

  it('rechnet Fremdwährung nur mit dem erfassten Kurs in die Reiserwährung um', () => {
    expect(computePrices({ amount: 4500, priceUnit: 'TOTAL', nights: 3, exchangeRate: 0.085 })).toEqual({
      pricePerNight: 1500, priceTotal: 4500, pricePerNightInTripCurrency: 127.5, priceTotalInTripCurrency: 382.5,
    });
    expect(computePrices({ amount: 1290, priceUnit: 'PER_NIGHT', nights: 12, exchangeRate: 0.085 })).toMatchObject({
      priceTotalInTripCurrency: 1315.8,
    });
  });

  it('prüft die Preiseingabe mit den Meldungen des Backends', () => {
    expect(checkedPrice({ amount: 100, nights: 3 }, 'EUR')).toEqual({ currency: 'EUR', exchangeRate: 1 });
    expect(checkedPrice({ amount: 100, currency: ' eur ', exchangeRate: 1 }, 'EUR')).toEqual({ currency: 'EUR', exchangeRate: 1 });
    expect(() => checkedPrice({ amount: 100, currency: 'EUR', exchangeRate: 1.1 }, 'EUR')).toThrow('Kurs 1');
    expect(() => checkedPrice({ amount: 100, currency: 'USD' }, 'EUR')).toThrow('Für einen Preis in USD fehlt der Kurs: 1 USD = ? EUR.');
    expect(() => checkedPrice({ amount: 100, currency: 'US' }, 'EUR')).toThrow('ISO-4217');
    expect(() => checkedPrice({ amount: 100, currency: 'USD', exchangeRate: 0 }, 'EUR')).toThrow('Der Kurs muss größer als 0 sein.');
    expect(() => checkedPrice({ amount: 100, nights: 0 }, 'EUR')).toThrow('zwischen 1 und 365');
    expect(() => checkedPrice({ amount: 100, nights: 2.5 }, 'EUR')).toThrow('zwischen 1 und 365');
    expect(() => checkedPrice({ amount: -1 }, 'EUR')).toThrow('Der Preis muss größer als 0 sein.');
  });

  it('liest einen Kurs aus deutscher Eingabe', () => {
    expect(parseRate('0,085')).toBe(0.085);
    expect(parseRate(' 1,1 ')).toBe(1.1);
    expect(parseRate('abc')).toBeNull();
    expect(parseRate('0')).toBeNull();
    expect(parseRate('-1')).toBeNull();
  });
});

describe('Unterkunfts-Optionen: Vergleich', () => {
  const a = option({ id: 'a', name: 'Casa', amount: 200, priceTotalInTripCurrency: 200, pricePerNightInTripCurrency: 20 });
  const b = option({ id: 'b', name: 'Almhütte', amount: 100, priceTotalInTripCurrency: 100, pricePerNightInTripCurrency: 12, status: 'DISCARDED' });
  const c = option({ id: 'c', name: 'Ohne Preis' });
  const d = option({ id: 'd', name: 'Hotel', amount: 300, priceTotalInTripCurrency: 300, pricePerNightInTripCurrency: 15 });

  it('sortiert nach Gesamtpreis, fehlende Werte ans Ende, verworfene zuletzt', () => {
    expect(sortOptions([a, b, c, d], 'priceTotal', 'asc').map((o) => o.id)).toEqual(['a', 'd', 'c', 'b']);
    expect(sortOptions([a, b, c, d], 'priceTotal', 'desc').map((o) => o.id)).toEqual(['d', 'a', 'c', 'b']);
    expect(sortOptions([a, b, c, d], 'pricePerNight', 'asc').map((o) => o.id)).toEqual(['d', 'a', 'c', 'b']);
  });

  it('sortiert nach Name in deutscher Reihenfolge und kippt die Richtung', () => {
    expect(sortOptions([d, a, c], 'name', 'asc').map((o) => o.name)).toEqual(['Casa', 'Hotel', 'Ohne Preis']);
    expect(sortOptions([d, a, c], 'name', 'desc').map((o) => o.name)).toEqual(['Ohne Preis', 'Hotel', 'Casa']);
    expect(sortOptions([d, a, c], 'freeCancellationUntil', 'asc').map((o) => o.id)).toEqual(['d', 'a', 'c']);
  });
});
