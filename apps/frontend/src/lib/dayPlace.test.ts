import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto, PortCallDto } from '../api/client';
import { checkPortCalls, normalizePortCalls, normalizeStay } from './accommodation';
import { anchorsOn } from './dayAnchors';
import { berthLabel, cruiseDay, portCoords, seaPosition, shipDayLabel } from './dayPlace';
import { weatherSegments } from './weather';

// Gemischte Reise: Hotel in Las Palmas, dann Kreuzfahrt (Las Palmas – See – Funchal – Santa Cruz – Las Palmas), dann Hotel.
const port = (date: string, placeName: string | null, lat: number | null = null, lon: number | null = null,
  arrivalTime: string | null = null, departureTime: string | null = null): PortCallDto =>
  ({ date, placeName, latitude: lat, longitude: lon, arrivalTime, departureTime });

function option(id: string, name: string, status: AccommodationOptionDto['status'], lat: number, lon: number,
  checkInDate: string, checkOutDate: string, portCalls: PortCallDto[] = []) {
  return {
    id, name, status, latitude: lat, longitude: lon, placeName: name,
    stay: { checkInDate, checkOutDate, checkInTime: null, checkOutTime: null, portCalls },
  } as unknown as AccommodationOptionDto;
}

const hotelA = option('h1', 'Hotel Playa', 'BOOKED', 28.14, -15.43, '2026-12-08', '2026-12-11');
const ship = option('s1', 'Mein Schiff', 'BOOKED', 28.14, -15.43, '2026-12-11', '2026-12-15', [
  port('2026-12-11', 'Las Palmas', 28.14, -15.43, null, '20:00'),
  port('2026-12-12', null),
  port('2026-12-13', 'Funchal', 32.65, -16.91, '08:00', '17:00'),
  port('2026-12-14', 'Santa Cruz', 28.47, -16.25, '09:00', '18:00'),
  port('2026-12-15', 'Las Palmas', 28.14, -15.43, '06:00', null),
]);
const hotelB = option('h2', 'Hotel Sol', 'BOOKED', 27.76, -15.57, '2026-12-15', '2026-12-18');
const all = [hotelA, ship, hotelB];

describe('cruiseDay', () => {
  it('kennt Hafen und Seetag nur an Bord', () => {
    expect(cruiseDay(all, '2026-12-10')).toBeNull(); // Hotel davor
    expect(cruiseDay(all, '2026-12-13')).toMatchObject({ kind: 'port', ship: 'Mein Schiff', call: { placeName: 'Funchal' } });
    expect(cruiseDay(all, '2026-12-12')).toMatchObject({ kind: 'sea' });
  });

  it('lässt am Ausschiffungstag die nächste gebuchte Unterkunft gelten', () => {
    expect(cruiseDay(all, '2026-12-15')).toBeNull();
    expect(cruiseDay([hotelA, ship], '2026-12-15')).toMatchObject({ kind: 'port', call: { placeName: 'Las Palmas' } });
  });

  it('übergeht verworfene Kreuzfahrten', () => {
    const dropped = { ...ship, status: 'DISCARDED' } as AccommodationOptionDto;
    expect(cruiseDay([dropped], '2026-12-13')).toBeNull();
  });
});

describe('Ort je Tag', () => {
  it('Wetter folgt Hotel, Häfen, See und wieder Hotel', () => {
    const trip = { latitude: 28.1, longitude: -15.4 };
    const segments = weatherSegments(trip, all, { from: '2026-12-10', to: '2026-12-16' });
    expect(segments.map((s) => [s.place, s.from, s.to])).toEqual([
      ['Hotel Playa', '2026-12-10', '2026-12-10'],
      ['Las Palmas', '2026-12-11', '2026-12-11'],
      ['Auf See', '2026-12-12', '2026-12-12'],
      ['Funchal', '2026-12-13', '2026-12-13'],
      ['Santa Cruz', '2026-12-14', '2026-12-14'],
      ['Hotel Sol', '2026-12-15', '2026-12-16'],
    ]);
    const sea = segments[2];
    expect(sea.lat).toBeCloseTo((28.14 + 32.65) / 2);
    expect(sea.lon).toBeCloseTo((-15.43 + -16.91) / 2);
  });

  it('Ideen rund um den Hafen, auf See keine', () => {
    expect(anchorsOn(all, '2026-12-13')).toEqual([{ id: 's1:2026-12-13', name: 'Funchal', lat: 32.65, lon: -16.91 }]);
    expect(anchorsOn(all, '2026-12-12')).toEqual([]);
    expect(anchorsOn(all, '2026-12-16').map((a) => a.name)).toEqual(['Hotel Sol']);
  });

  it('Hafen ohne Koordinaten: keine Ideen, Wetter bleibt beim Schiff', () => {
    const noCoords = option('s2', 'Schiff', 'BOOKED', 28.14, -15.43, '2026-12-11', '2026-12-13', [port('2026-12-12', 'Funchal')]);
    expect(anchorsOn([noCoords], '2026-12-12')).toEqual([]);
    const seg = weatherSegments({ latitude: 0, longitude: 0 }, [noCoords], { from: '2026-12-12', to: '2026-12-12' });
    expect(seg[0]).toMatchObject({ lat: 28.14, lon: -15.43 });
  });

  it('Position auf See ohne zweiten Hafen: der eine bekannte', () => {
    const tail = option('s3', 'Schiff', 'BOOKED', 0, 0, '2026-12-11', '2026-12-13', [port('2026-12-11', 'A', 10, 20), port('2026-12-12', null)]);
    expect(seaPosition(tail, '2026-12-12')).toEqual({ lat: 10, lon: 20 });
  });
});

describe('Hafenplan aufräumen und prüfen', () => {
  it('sortiert, kürzt Zeiten und leert Seetage', () => {
    expect(normalizePortCalls([
      { date: '2026-12-13', placeName: ' Funchal ', latitude: 32.6, longitude: -16.9, arrivalTime: '08:00:00', departureTime: '17:00' },
      { date: '2026-12-12', placeName: '  ', latitude: 1, longitude: 2, arrivalTime: '08:00' },
    ])).toEqual([
      port('2026-12-12', null),
      port('2026-12-13', 'Funchal', 32.6, -16.9, '08:00', '17:00'),
    ]);
  });

  it('gewöhnliche Unterkunft bleibt ohne Hafenplan', () => {
    expect(normalizeStay({ checkInDate: '2026-12-11', checkOutDate: '2026-12-12', portCalls: [] })).not.toHaveProperty('portCalls');
  });

  it('prüft wie das Backend', () => {
    const stay = (calls: PortCallDto[]) => ({ ...normalizeStay({ checkInDate: '2026-12-11', checkOutDate: '2026-12-15' })!, portCalls: calls });
    expect(() => checkPortCalls(stay([port('2026-12-10', 'A')]))).toThrow('nicht im Zeitraum');
    expect(() => checkPortCalls(stay([port('2026-12-12', 'A'), port('2026-12-12', 'B')]))).toThrow('zweimal');
    expect(() => checkPortCalls(stay([port('2026-12-12', 'A', null, null, '17:00', '08:00')]))).toThrow('Abfahrt nach der Ankunft');
    expect(() => checkPortCalls(stay([port('2026-12-15', 'A')]))).not.toThrow();
  });

  it('Liegezeit', () => {
    expect(berthLabel(port('2026-12-13', 'F', null, null, '08:00:00', '17:00:00'))).toBe('08:00–17:00');
    expect(berthLabel(port('2026-12-13', 'F', null, null, null, '20:00'))).toBe('bis 20:00');
    expect(berthLabel(port('2026-12-13', 'F'))).toBeNull();
  });
});

describe('shipDayLabel', () => {
  const portDay = { kind: 'port', optionId: 's1', ship: 'Mein Schiff', call: port('2026-12-13', 'Funchal') } as const;
  it('nennt den Hafen auf einem Zwischentag und „Ankunft in“ am Ankunftstag', () => {
    expect(shipDayLabel(portDay, false)).toBe('Schiff liegt in Funchal');
    expect(shipDayLabel(portDay, true)).toBe('Ankunft in Funchal');
  });
  it('unterscheidet Seetag und fehlende Angabe', () => {
    const sea = { kind: 'sea', optionId: 's1', ship: 'Mein Schiff', call: port('2026-12-12', null) } as const;
    expect(shipDayLabel(sea, false)).toBe('Seetag auf dem Schiff');
    expect(shipDayLabel(null, false)).toMatch(/Hafenplan/);
    expect(shipDayLabel(null, true)).toBe('Ankunft an diesem Tag');
  });
});

describe('portCoords ohne Koordinaten', () => {
  it('nimmt für einen frei getippten Hafen die Mitte der Insel im Namen', () => {
    const cruise = option('s9', 'Schiff', 'BOOKED', 0, 0, '2026-12-10', '2026-12-14', [port('2026-12-13', 'Santa Cruz de La Palma')]);
    expect(portCoords(cruiseDay([cruise], '2026-12-13'))).toMatchObject({ lat: 28.67, lon: -17.86, name: 'Santa Cruz de La Palma' });
  });
});
