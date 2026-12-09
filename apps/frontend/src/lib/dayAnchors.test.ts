import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto } from '../api/client';
import { anchorsOn } from './dayAnchors';

function stay(id: string, lat: number | null, lon: number | null, from: string | null, to: string | null, status = 'BOOKED') {
  return {
    id, name: `Haus ${id}`, latitude: lat, longitude: lon, status,
    stay: { checkInDate: from, checkOutDate: to, checkInTime: null, checkOutTime: null },
  } as unknown as AccommodationOptionDto;
}

describe('anchorsOn', () => {
  const stays = [
    stay('a', 37.1, -8.4, '2027-06-01', '2027-06-04'),
    stay('b', 38.7, -9.1, '2027-06-04', '2027-06-07'),
    stay('c', null, null, '2027-06-01', '2027-06-04'),
    stay('d', 37.2, -8.5, '2027-06-01', '2027-06-04', 'DISCARDED'),
  ];

  it('nimmt an einem Tag nur die Unterkunft, in der man übernachtet', () => {
    expect(anchorsOn(stays, '2027-06-02').map((a) => a.id)).toEqual(['a']);
    expect(anchorsOn(stays, '2027-06-04').map((a) => a.id)).toEqual(['b']);
  });

  it('gibt an einem Tag ohne Übernachtung nichts zurück', () => {
    expect(anchorsOn(stays, '2027-06-10')).toEqual([]);
  });

  it('ohne Tag alle nutzbaren Unterkünfte, ohne verworfene und ohne Koordinaten', () => {
    expect(anchorsOn(stays, null).map((a) => a.id)).toEqual(['a', 'b']);
  });

  it('zeigt gleiche Orte nur einmal', () => {
    const twice = [stay('x', 37.1, -8.4, null, null), stay('y', 37.1001, -8.4001, null, null)];
    expect(anchorsOn(twice, null).map((a) => a.id)).toEqual(['x']);
  });
});
