import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto, StayDetailsDto } from '../api/client';
import {
  byPosition, checkedPrice, checkedStay, computePrices, movedOrder, normalizeStay, parseRate, sortOptions,
  stayCoversDay, stayLabel, staySegments, staysOverlap, timeText, toCents,
} from './accommodation';

// Dieselben Zahlen wie TripsFlowIT (accommodationOptionsAreCollectedComparedAndBooked): Frontend und
// Backend müssen je Nacht, gesamt und in Reiserwährung dasselbe zeigen.

const option = (over: Partial<AccommodationOptionDto>): AccommodationOptionDto => ({
  id: 'a1', tripId: 't1', name: 'Alt', placeName: null, latitude: null, longitude: null, link: null, amount: null,
  priceUnit: null, nights: null, currency: null, exchangeRate: null, tripCurrency: 'EUR', pricePerNight: null,
  priceTotal: null, pricePerNightInTripCurrency: null, priceTotalInTripCurrency: null, freeCancellationUntil: null,
  cancellationTerms: null, board: null, notes: null, stay: STAY_NONE, position: 1,
  status: 'WATCHING', createdAt: '2026-11-27T12:00:00.000Z',
  ...over,
});

const STAY_NONE: StayDetailsDto = {
  checkInDate: null, checkInTime: null, checkOutDate: null, checkOutTime: null, address: null, bookingReference: null,
  contactName: null, contactPhone: null, contactEmail: null,
};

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

// Dieselben Fälle wie TripsFlowIT (bookedStaysNeedDatesInTheTripPeriodWithoutOverlapsAndKeepTheirOrder)
// und StayDetailsTest: Frontend und Mock müssen dieselben Zeiträume und Meldungen haben wie das Backend.
describe('Unterkunfts-Optionen: Unterbringung (#20)', () => {
  const stay = (over: Partial<StayDetailsDto>): StayDetailsDto => ({ ...STAY_NONE, ...over });
  const fjordhus = stay({ checkInDate: '2027-05-20', checkInTime: '15:00', checkOutDate: '2027-05-23', checkOutTime: '11:00' });
  const trip = { startDate: '2027-05-20', endDate: '2027-05-27' };
  const others = [option({ id: 'b', name: 'Fjordhus', status: 'BOOKED', stay: fjordhus })];

  it('rechnet Nächte und Überlappung mit Uhrzeit – der Check-out-Tag gehört nicht mehr dazu', () => {
    expect(stayCoversDay(fjordhus, '2027-05-20')).toBe(true);
    expect(stayCoversDay(fjordhus, '2027-05-22')).toBe(true);
    expect(stayCoversDay(fjordhus, '2027-05-23')).toBe(false);
    expect(stayCoversDay(null, '2027-05-20')).toBe(false);

    // gleicher Tag: Auschecken 11 Uhr, Einchecken 15 Uhr – keine Überschneidung
    const next = stay({ checkInDate: '2027-05-23', checkInTime: '15:00', checkOutDate: '2027-05-25', checkOutTime: '10:00' });
    expect(staysOverlap(fjordhus, next)).toBe(false);
    expect(staysOverlap(next, fjordhus)).toBe(false);
    // ohne Uhrzeit gilt Tagesbeginn: derselbe Tag wäre eine Überschneidung
    expect(staysOverlap(fjordhus, { ...next, checkInTime: null })).toBe(true);
    expect(staysOverlap(fjordhus, { ...next, checkInDate: '2027-05-22' })).toBe(true);
    // ohne Zeitraum nie
    expect(staysOverlap(STAY_NONE, fjordhus)).toBe(false);
    // sekundengenaue Antwort („15:00:00“) wird wie „15:00“ behandelt
    expect(timeText('15:00:00')).toBe('15:00');
    expect(staysOverlap({ ...fjordhus, checkOutTime: '11:00:00' }, next)).toBe(false);
  });

  it('zeigt den Zeitraum als Text', () => {
    expect(stayLabel(fjordhus)).toBe('20. Mai – 23. Mai 2027 · Check-in 15:00, Check-out 11:00');
    expect(stayLabel(stay({ checkInDate: '2027-05-20', checkOutDate: '2027-05-21' }))).toBe('20. Mai – 21. Mai 2027');
    expect(stayLabel(stay({ checkInDate: '2027-05-20' }))).toBeNull();
    expect(stayLabel(STAY_NONE)).toBeNull();
  });

  it('teilt die Reise in Stationen: gebuchte Nächte und Lücken ohne Unterkunft', () => {
    const booked = option({ id: 'b', name: 'Fjordhus', status: 'BOOKED', stay: fjordhus });
    // nur im Blick: zählt nicht als Unterkunft
    const watching = option({ id: 'c', name: 'Hyttelaget', stay: stay({ checkInDate: '2027-05-25', checkOutDate: '2027-05-27' }) });
    expect(staySegments(trip, [watching, booked]).map((s) => [s.from, s.to, s.nights, s.option?.name ?? null])).toEqual([
      ['2027-05-20', '2027-05-23', 3, 'Fjordhus'], // bis Check-out
      ['2027-05-23', '2027-05-27', 4, null], // bis Rückreise
    ]);
    const second = option({ id: 'd', name: 'Hyttelaget', status: 'BOOKED', stay: watching.stay });
    expect(staySegments(trip, [booked, second]).map((s) => [s.from, s.to, s.nights, s.option?.name ?? null])).toEqual([
      ['2027-05-20', '2027-05-23', 3, 'Fjordhus'],
      ['2027-05-23', '2027-05-25', 2, null],
      ['2027-05-25', '2027-05-27', 2, 'Hyttelaget'],
    ]);
    // ohne Reisezeitraum gibt es keine Stationen; eine eintägige Reise hat keine Nacht
    expect(staySegments(null, [booked])).toEqual([]);
    expect(staySegments({ startDate: '2027-05-20', endDate: '2027-05-20' }, [booked])).toEqual([]);
  });

  it('prüft die Angaben wie das Backend – mit seinen Meldungen', () => {
    const ctx = { trip, bookedOthers: others, booked: false };
    // Check-in und Check-out gehören zusammen, Reihenfolge
    expect(() => checkedStay({ checkInDate: '2027-05-20' }, ctx)).toThrow('Check-in und Check-out gehören zusammen');
    expect(() => checkedStay({ checkOutDate: '2027-05-23' }, ctx)).toThrow('Check-in und Check-out gehören zusammen');
    expect(() => checkedStay({ checkInDate: '2027-05-23', checkOutDate: '2027-05-20' }, ctx)).toThrow('Check-out muss nach dem Check-in');

    // nicht gebucht: Zeitraum darf offen bleiben und außerhalb liegen
    expect(checkedStay(null, ctx)).toBeNull();
    expect(checkedStay({ address: '  ' }, ctx)).toBeNull();
    expect(checkedStay({ checkInDate: '2028-01-01', checkOutDate: '2028-01-05' }, ctx)).toMatchObject({ checkInDate: '2028-01-01' });

    // gebucht: Zeitraum Pflicht, im Reisezeitraum, ohne Überschneidung mit anderer gebuchter Unterkunft
    const booked = { trip, bookedOthers: others, booked: true };
    expect(() => checkedStay(null, booked)).toThrow('Gebuchte Unterkünfte brauchen Check-in und Check-out');
    expect(() => checkedStay({ checkInDate: '2027-05-19', checkOutDate: '2027-05-20' }, booked))
      .toThrow('Der Zeitraum liegt nicht im Reisezeitraum (20.05.2027 bis 27.05.2027).');
    expect(() => checkedStay({ checkInDate: '2027-05-27', checkOutDate: '2027-05-28' }, booked)).toThrow('nicht im Reisezeitraum');
    expect(() => checkedStay({ checkInDate: '2027-05-22', checkOutDate: '2027-05-24' }, booked))
      .toThrow('überschneidet sich mit der gebuchten Unterkunft „Fjordhus“');
    // hat die Reise keinen Zeitraum, zählt nur die Überschneidung
    expect(() => checkedStay({ checkInDate: '2027-05-19', checkOutDate: '2027-05-20' }, { ...booked, trip: null })).not.toThrow();

    // gültig: gleicher Wechseltag mit Uhrzeit, Angaben werden aufgeräumt
    expect(checkedStay(
      { checkInDate: '2027-05-23', checkInTime: '15:00:00', checkOutDate: '2027-05-25', checkOutTime: '10:00', address: ' Hafen 1 ' },
      booked,
    )).toEqual(stay({
      checkInDate: '2027-05-23', checkInTime: '15:00', checkOutDate: '2027-05-25', checkOutTime: '10:00', address: 'Hafen 1',
    }));
  });

  it('räumt die Eingabe auf: Leeres als null, ganz leer als gar keine Angabe', () => {
    expect(normalizeStay({ address: '', bookingReference: '  ', contactPhone: '+49 170 1234567' })).toEqual(
      stay({ contactPhone: '+49 170 1234567' }),
    );
    expect(normalizeStay(undefined)).toBeNull();
  });

  it('hält die gespeicherte Reihenfolge und tauscht nur mit dem Nachbarn', () => {
    const a = option({ id: 'a', name: 'Casa', position: 2, createdAt: '2026-11-27T10:00:00.000Z' });
    const b = option({ id: 'b', name: 'Fjordhus', position: 1, createdAt: '2026-11-27T12:00:00.000Z' });
    const c = option({ id: 'c', name: 'Hotel', position: 3, createdAt: '2026-11-27T09:00:00.000Z', status: 'DISCARDED' });
    expect(byPosition([a, b, c]).map((o) => o.id)).toEqual(['b', 'a', 'c']);
    expect(sortOptions([a, b, c], 'position', 'asc').map((o) => o.id)).toEqual(['b', 'a', 'c']);
    expect(sortOptions([a, b, c], 'position', 'desc').map((o) => o.id)).toEqual(['c', 'a', 'b']);
    // verworfen bleibt in der Reihenfolge, wo es gespeichert ist
    expect(sortOptions([a, b, c], 'priceTotal', 'asc').map((o) => o.id)).toEqual(['a', 'b', 'c']);

    expect(movedOrder([a, b, c], 'a', -1)).toEqual(['a', 'b', 'c']);
    expect(movedOrder([a, b, c], 'a', 1)).toEqual(['b', 'c', 'a']);
    expect(movedOrder([a, b, c], 'b', -1)).toBeNull();
    expect(movedOrder([a, b, c], 'c', 1)).toBeNull();
    expect(movedOrder([a, b, c], 'x', 1)).toBeNull();
  });
});
