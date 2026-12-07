import { describe, expect, it } from 'vitest';
import type { ActivityDto } from '../api/client';
import { distanceM, googleMapsUrl, legLabel, movedActivity, shorterOrder, totalM, tripPoints, walkMinutes } from './tripMap';

const act = (id: string, date: string, lat: number | null, lon: number | null, category = 'SIGHTSEEING'): ActivityDto => ({
  id, tripId: 't', date, startTime: null, title: id, category: category as ActivityDto['category'], placeName: null,
  latitude: lat, longitude: lon, amount: null, currency: null, exchangeRate: null, tripCurrency: 'EUR',
  amountInTripCurrency: null, bookingStatus: 'NONE' as ActivityDto['bookingStatus'], link: null, notes: null, position: 0,
  createdAt: '',
});

describe('Reisekarte (#137)', () => {
  it('nummeriert je Tag und lässt Einträge ohne Ort weg', () => {
    const p = tripPoints([act('a', '2027-04-13', 35.7, 139.8), act('b', '2027-04-13', null, null),
      act('c', '2027-04-13', 35.71, 139.79, 'FOOD'), act('d', '2027-04-14', 35, 135.7)], [], []);
    expect(p.map((x) => [x.title, x.order, x.group])).toEqual([['a', 1, 'see'], ['c', 2, 'food'], ['d', 1, 'see']]);
  });

  it('misst Luftlinie und schätzt Gehzeit', () => {
    const m = distanceM({ lat: 35.6895, lon: 139.6917 }, { lat: 35.7148, lon: 139.7967 });
    expect(m).toBeGreaterThan(9000);
    expect(m).toBeLessThan(10500);
    expect(walkMinutes(750)).toBe(13);
    expect(legLabel(1200)).toMatch(/1,2 km · ca\. \d+ Min\. zu Fuß/);
    expect(legLabel(5000)).toBe('5 km Luftlinie');
  });

  it('findet eine kürzere Reihenfolge', () => {
    const line = [{ lat: 0, lon: 0.03 }, { lat: 0, lon: 0.01 }, { lat: 0, lon: 0.04 }, { lat: 0, lon: 0.02 }];
    const better = shorterOrder({ lat: 0, lon: 0 }, line);
    expect(better.map((p) => p.lon)).toEqual([0.01, 0.02, 0.03, 0.04]);
    expect(totalM(better)).toBeLessThan(totalM(line));
  });

  it('baut den Google-Maps-Link zu Fuß', () => {
    const url = googleMapsUrl([{ lat: 1, lon: 2 }, { lat: 3, lon: 4 }, { lat: 5, lon: 6 }])!;
    expect(url).toContain('travelmode=walking');
    expect(decodeURIComponent(url)).toContain('waypoints=3.000000,4.000000');
    expect(googleMapsUrl([{ lat: 1, lon: 2 }])).toBeNull();
  });

  it('verschiebt eine Aktivität auf einen anderen Tag und behält alles andere', () => {
    expect(movedActivity(act('a', '2027-04-13', 1, 2), '2027-04-14')).toMatchObject({ date: '2027-04-14', title: 'a', latitude: 1 });
  });
});
