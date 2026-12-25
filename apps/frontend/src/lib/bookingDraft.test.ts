import { describe, expect, it } from 'vitest';
import type { BookingDraftDto } from '../api/client';
import { addable, amountOf, changedCount, emptyEntry, markText, patternOf, ROWS, rowHints, rowText, SHARED_ROWS, summaryOf, toDraft, toEntries, toShared } from './bookingDraft';

const flight = { number: 'HB 4410', from: 'DUS', to: 'PMI', departureDate: '2027-05-14', departureTime: '06:15:00', arrivalDate: '2027-05-14', arrivalTime: '08:35:00' };
const draft: BookingDraftDto = { flights: [flight], journeys: [], tickets: [], stay: null, car: null, reference: 'H8LB3C', totalAmount: 129.9, totalCurrency: 'EUR' };
const found = (type: Parameters<typeof patternOf>[0], value: string, text: string, place?: string) => {
  const re = patternOf(type, value, text, place);
  return re ? [...text.matchAll(re)].map((m) => m[0]) : null;
};

describe('Prüfansicht: Angaben', () => {
  it('kommt unverändert wieder heraus, Zeiten ohne Sekunden', () => {
    const out = toDraft(toEntries(draft), toShared(draft));
    expect(out).toEqual({ ...draft, flights: [{ ...flight, departureTime: '06:15', arrivalTime: '08:35' }] });
  });

  it('zeigt Preise mit zwei Nachkommastellen', () => {
    expect(toShared(draft).totalAmount).toBe('129,90');
    expect(toShared({ ...draft, totalAmount: 5000 }).totalAmount).toBe('5000');
    expect(rowText(SHARED_ROWS[1], { totalAmount: '1.234,5', totalCurrency: 'eur' })).toMatch(/^1\.234,50\s€$/);
    expect(rowText(SHARED_ROWS[1], { totalAmount: 'viel', totalCurrency: 'EUR' })).toBe('viel EUR');
    expect(rowText(SHARED_ROWS[1], { totalAmount: '', totalCurrency: '' })).toBe('');
  });

  it('liest Preise und verlangt eine Währung', () => {
    expect([amountOf('1.234,50'), amountOf('129.9'), amountOf(''), amountOf('viel')]).toEqual([1234.5, 129.9, null, undefined]);
    expect(() => toDraft([], { totalAmount: 'viel' })).toThrow(/Preis/);
    expect(() => toDraft([], { totalAmount: '12', totalCurrency: '' })).toThrow(/Währung/);
  });

  it('zählt korrigierte Zeilen und nimmt ihren Hinweis weg', () => {
    const [e] = toEntries(draft);
    const arrival = ROWS.FLIGHT[3];
    const hints = [{ field: 'flights.0.arrivalDate', message: 'Bitte ansehen' }];
    const changed = (k: string) => e.values[k] !== e.read[k];
    expect(rowHints(arrival, e.path, hints, changed)).toEqual(['Bitte ansehen']);
    e.values.arrivalTime = '08:40';
    e.values.arrivalDate = '2027-05-15';
    expect(changedCount(e)).toBe(1);
    expect(rowHints(arrival, e.path, hints, changed)).toEqual([]);
  });

  it('zeigt Orte, Tage und Zusammenfassung', () => {
    const [e] = toEntries(draft);
    expect(rowText(ROWS.FLIGHT[0], e.values, { DUS: 'Düsseldorf' })).toBe('Düsseldorf (DUS)');
    expect(rowText(ROWS.FLIGHT[2], e.values)).toMatch(/^14\. Mai 2027, 06:15$/);
    expect(summaryOf(e)).toEqual({ title: 'DUS → PMI', line: '14. Mai, 06:15 – 08:35 · HB 4410' });
  });

  it('bietet Unterkunft und Mietwagen nur einmal an', () => {
    expect(addable([emptyEntry('STAY')])).toEqual(['FLIGHT', 'JOURNEY', 'TICKET', 'CAR']);
  });
});

describe('Prüfansicht: Stelle im Beleg', () => {
  it('findet Daten und Zeiten in üblichen Schreibweisen', () => {
    expect(found('date', '2027-05-14', '14.05.2027, 14.5.27, 2027-05-14, 14. Mai 2027, May 14, 2027; nicht 15.05.2027 oder 114.05.2027'))
      .toEqual(['14.05.2027', '14.5.27', '2027-05-14', '14. Mai 2027', 'May 14, 2027']);
    expect(found('time', '18:05', '18:05 und 6:05 pm, nicht 18:055 oder 06:05')).toEqual(['18:05', '6:05 pm']);
    expect(found('time', '06:15', 'ab 6:15, 06.15 Uhr, 16:15')).toEqual(['6:15', '06.15']);
    expect(found('time', '14:00', 'ab 14 Uhr, 14h, 2 pm, 14 Uhren, 114 Uhr')).toEqual(['14 Uhr', '14h', '2 pm']);
    expect(found('time', '02:00', 'Haus 2 am See')).toBeNull();
    expect(found('time', '16:40', 'Abflug 1640, Flug LH 16401')).toEqual(['1640']);
  });

  it('kennt die Monate der Reiseländer und amerikanische Daten', () => {
    expect(found('date', '2027-06-18', 'le 18 juin 2027, 18 de junio de 2027, 18-Jun-27, 18JUN27, 06/18/2027, 18 juillet'))
      .toEqual(['18 juin 2027', '18 de junio de 2027', '18-Jun-27', '18JUN27', '06/18/2027']);
    expect(found('date', '2027-05-01', 'le 1er mai 2027')).toEqual(['1er mai 2027']);
  });

  it('findet Preise in jeder Schreibweise mit ihrer Währung', () => {
    expect(found('amount', '1234,50', 'Summe 1.234,50 €, USD 1,234.50, 1 234,50 EUR, 11.234,50 €, 1.234,505')).toEqual(['1.234,50 €', 'USD 1,234.50', '1 234,50 EUR']);
    expect(found('amount', '2481', 'Hausnummer 2481, Gesamt 2.481,00 EUR')).toEqual(['2.481,00 EUR']);
    expect(found('amount', '95', 'Preis: 95')).toEqual(['95']);
    expect(found('currency', 'EUR', '95 EUR')).toBeNull();
  });

  it('findet Nummern mit und ohne Leerzeichen, Codes nur allein stehend', () => {
    expect(found('text', 'HB 4410', 'HB4410 und HB 4410')).toEqual(['HB4410', 'HB 4410']);
    expect(found('code', 'DUS', '(DUS) INDUSTRIE')).toEqual(['DUS']);
    expect(found('code', 'FRA', 'FRAU MUSTER, ab Frankfurt', 'Frankfurt')).toEqual(['Frankfurt']);
    expect(found('text', 'Hotel Meer-Blick', 'Hotel\nMeer–\nBlick')).toEqual(['Hotel\nMeer–\nBlick']);
    expect(found('text', 'Zoo', 'Zoohandlung am Zoo')).toEqual(['Zoo']);
    expect(found('text', '', 'x')).toBeNull();
  });

  it('hebt die gewählte Angabe hervor, ohne Text zu verlieren', () => {
    const text = 'ab 06:15 an 08:35';
    const pieces = markText(text, [patternOf('time', '06:15', text)!, patternOf('time', '08:35', text)!], [patternOf('time', '08:35', text)!]);
    expect(pieces.map((p) => p.text).join('')).toBe(text);
    expect(pieces.filter((p) => p.mark !== 'none').map((p) => [p.text, p.mark])).toEqual([['06:15', 'known'], ['08:35', 'active']]);
  });

  it('unterscheidet Angaben des Eintrags von denen der ganzen Buchung', () => {
    const text = 'Buchung H8LB3C, HB 4410';
    const pieces = markText(text, [patternOf('text', 'HB 4410', text)!], [], [patternOf('text', 'H8LB3C', text)!]);
    expect(pieces.filter((p) => p.mark !== 'none').map((p) => [p.text, p.mark])).toEqual([['H8LB3C', 'shared'], ['HB 4410', 'known']]);
  });
});
