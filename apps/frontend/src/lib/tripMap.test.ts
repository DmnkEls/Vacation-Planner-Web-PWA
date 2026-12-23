import { describe, expect, it } from 'vitest';
import type { AccommodationOptionDto, ActivityDto, RouteDto, SightItemDto } from '../api/client';
import {
  carLines,
  arrivalLabel, arrivalOn, cruiseRoutes, distanceM, googleMapsUrl, ideaPoints, legLabel, movedActivity, shorterOrder, totalM, tripPoints, walkMinutes,
  routeWithPortStart, stopLabel, type MapPoint,
} from './tripMap';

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

  it('beschriftet Ideen mit dem lesbaren Namen und erkennt übernommene', () => {
    const sight = (id: string, name: string, readableName: string | null, lat: number) =>
      ({ id, name, readableName, latitude: lat, longitude: 135.77, categoryLabel: 'Tempel' }) as unknown as SightItemDto;
    const planned = tripPoints([{ ...act('x', '2027-04-14', 34, 135), title: 'Kiyomizu-dera (清水寺)' }], [], []);
    const ideas = ideaPoints([sight('1', '清水寺', 'Kiyomizu-dera', 35.0), sight('2', '金閣寺', 'Kinkaku-ji', 35.04),
      sight('3', 'Nijo Castle', null, 35.01)], [], planned);
    expect(ideas.map((i) => [i.title, i.subtitle])).toEqual([
      ['Kinkaku-ji', '金閣寺 · Tempel'], ['Nijo Castle', 'Tempel']]);
  });

  describe('Anreise auf der Tageskarte', () => {
    const place = (code: string, lat: number | null, lon: number | null) =>
      ({ code, name: `${code} Airport`, city: null, latitude: lat, longitude: lon, resolved: true });
    const flight = (id: string, to: ReturnType<typeof place>, arrivalAt: string, arrivalDay: string): RouteDto =>
      ({ id, mode: 'FLIGHT', from: place('ZRH', 47.4, 8.5), to, departureAt: arrivalAt, arrivalAt, departureDay: arrivalDay,
        arrivalDay, number: 'LX1', bookingReference: null, seat: null, luggage: null, cost: null, link: null, notes: null,
        createdAt: '' }) as RouteDto;
    const stay = (id: string, checkIn: string, checkOut: string, status = 'BOOKED'): AccommodationOptionDto =>
      ({ id, name: `Hotel ${id}`, status, latitude: 35.7, longitude: 139.8, stay: { checkInDate: checkIn, checkOutDate: checkOut } }) as unknown as AccommodationOptionDto;

    it('stellt die erste Ankunft mit der Unterkunft des Tages an den Anfang', () => {
      const routes = [flight('out', place('NRT', 35.76, 140.39), '2027-04-13T10:50:00', '2027-04-13')];
      const stays = [stay('h', '2027-04-13', '2027-04-16')];
      const points = tripPoints([act('a', '2027-04-13', 35.71, 139.79)], stays, routes);
      const got = arrivalOn('2027-04-13', points, routes, stays);
      expect(got.arrival?.title).toBe('NRT Airport');
      expect(got.arrival?.kind).toBe('route');
      expect(got.stay?.title).toBe('Hotel h');
    });

    it('zählt nur die früheste Strecke – der Rückflug bekommt keine Anreise', () => {
      const routes = [
        flight('out', place('NRT', 35.76, 140.39), '2027-04-13T10:50:00', '2027-04-13'),
        flight('back', place('ZRH', 47.4, 8.5), '2027-04-20T18:00:00', '2027-04-20'),
      ];
      const points = tripPoints([], [], routes);
      expect(arrivalOn('2027-04-20', points, routes, []).arrival).toBeNull();
      expect(arrivalOn('2027-04-13', points, routes, []).arrival?.title).toBe('NRT Airport');
    });

    it('lässt die Unterkunft weg, wenn sie an diesem Tag nicht gilt', () => {
      const routes = [flight('out', place('NRT', 35.76, 140.39), '2027-04-13T10:50:00', '2027-04-13')];
      const stays = [stay('h', '2027-04-14', '2027-04-16')];
      const points = tripPoints([], stays, routes);
      const got = arrivalOn('2027-04-13', points, routes, stays);
      expect(got.arrival).not.toBeNull();
      expect(got.stay).toBeNull();
    });

    it('zeigt keine Anreise ohne Koordinaten am Ankunftsort oder an anderen Tagen', () => {
      const noCoords = [flight('out', place('NRT', null, null), '2027-04-13T10:50:00', '2027-04-13')];
      expect(arrivalOn('2027-04-13', tripPoints([], [], noCoords), noCoords, []).arrival).toBeNull();
      const routes = [flight('out', place('NRT', 35.76, 140.39), '2027-04-13T10:50:00', '2027-04-13')];
      expect(arrivalOn('2027-04-14', tripPoints([], [], routes), routes, []).arrival).toBeNull();
    });

    it('beschriftet die Anreise nur mit Luftlinie, ohne Gehzeit', () => {
      expect(arrivalLabel(14000)).toBe('Anreise · 14 km Luftlinie');
      expect(arrivalLabel(900)).toBe('Anreise · 900 m Luftlinie');
    });
  });
});

describe('Reihenfolge auf der Karte', () => {
  it('nummeriert nach Uhrzeit, Einträge ohne Uhrzeit ans Ende des Tages', () => {
    const late = { ...act('spaet', '2027-04-13', 35.7, 139.8), startTime: '18:00:00' };
    const early = { ...act('frueh', '2027-04-13', 35.71, 139.79), startTime: '09:00:00' };
    const loose = act('ohne', '2027-04-13', 35.72, 139.78);
    const p = tripPoints([late, loose, early], [], []);
    expect(p.map((x) => [x.title, x.order])).toEqual([['frueh', 1], ['spaet', 2], ['ohne', 3]]);
  });
});

describe('Schiffsroute', () => {
  it('verbindet die Häfen in Reihenfolge der Tage, Seetage ausgelassen', () => {
    const ship = { id: 's', status: 'BOOKED', stay: { portCalls: [
      { date: '2026-12-15', placeName: 'Santa Cruz', latitude: 28.46, longitude: -16.25 },
      { date: '2026-12-13', placeName: 'Las Palmas', latitude: 28.14, longitude: -15.42 },
      { date: '2026-12-14', placeName: null, latitude: null, longitude: null },
    ] } } as unknown as AccommodationOptionDto;
    expect(cruiseRoutes([ship])).toEqual([[{ lat: 28.14, lon: -15.42 }, { lat: 28.46, lon: -16.25 }]]);
  });
});

describe('Häfen auf der Karte', () => {
  it('zeigt jeden Hafen des Hafenplans, Seetage nicht', () => {
    const ship = { id: 's', name: 'Schiff', status: 'BOOKED', latitude: 28.1, longitude: -15.4, stay: { portCalls: [
      { date: '2026-12-13', placeName: 'Las Palmas', latitude: 28.14, longitude: -15.42, arrivalTime: '08:00:00', departureTime: null },
      { date: '2026-12-14', placeName: null, latitude: null, longitude: null, arrivalTime: null, departureTime: null },
      { date: '2026-12-15', placeName: 'Santa Cruz', latitude: 28.46, longitude: -16.25, arrivalTime: null, departureTime: null },
    ] } } as unknown as AccommodationOptionDto;
    const ports = tripPoints([], [ship], []).filter((p) => p.kind === 'port');
    expect(ports.map((p) => [p.title, p.day])).toEqual([['Las Palmas', '2026-12-13'], ['Santa Cruz', '2026-12-15']]);
  });
});

describe('Tagesroute mit Hafen als Start', () => {
  const stop = (key: string, kind: MapPoint['kind']): MapPoint => ({
    key, kind, lat: 38.7, lon: -9.1, title: key, subtitle: null, day: '2026-12-15', order: null, group: 'other',
  } as MapPoint);

  it('setzt den Hafen des Tages vorn an, wenn keine Ankunft da ist', () => {
    const port = stop('p:x:2026-12-15', 'port');
    const route = routeWithPortStart([stop('a:1', 'activity'), stop('a:2', 'activity')], port);
    expect(route.map((p) => p.key)).toEqual(['p:x:2026-12-15', 'a:1', 'a:2']);
  });

  it('lässt den Hafen weg, wenn der Tag mit einer Ankunft beginnt', () => {
    const port = stop('p:x', 'port');
    const route = routeWithPortStart([stop('r:airport', 'route'), stop('s:1', 'stay')], port);
    expect(route.map((p) => p.key)).toEqual(['r:airport', 's:1']);
  });

  it('auf einem Seetag ohne Hafen gibt es keinen Start', () => {
    expect(routeWithPortStart([stop('a:1', 'activity')], null).map((p) => p.key)).toEqual(['a:1']);
  });

  it('zählt den Hafen nicht als Stopp', () => {
    const route = routeWithPortStart([stop('a:1', 'activity'), stop('a:2', 'activity')], stop('p:x', 'port'));
    expect(route.map((_, i) => stopLabel(route, i))).toEqual(['Start', '1', '2']);
    const plain = [stop('a:1', 'activity'), stop('a:2', 'activity')];
    expect(plain.map((_, i) => stopLabel(plain, i))).toEqual(['1', '2']);
  });
});

describe('carLines', () => {
  const place = (lat: number | null, lon: number | null) => ({ code: null, name: 'x', latitude: lat, longitude: lon }) as never;
  const route = (mode: string, from: unknown, to: unknown, departureDay: string) =>
    ({ id: `${mode}-${departureDay}`, mode, from, to, departureDay }) as never;

  it('zeichnet nur Autofahrten mit Koordinaten an beiden Enden', () => {
    const routes = [
      route('CAR', place(38.7, -9.1), place(37.1, -8.4), '2026-12-14'),
      route('CAR', place(38.7, null), place(37.1, -8.4), '2026-12-14'),
      route('FLIGHT', place(38.7, -9.1), place(37.1, -8.4), '2026-12-14'),
    ];
    expect(carLines(routes, null)).toEqual([{ road: false, line: [{ lat: 38.7, lon: -9.1 }, { lat: 37.1, lon: -8.4 }] }]);
  });

  it('nimmt den Straßenverlauf, wenn es einen gibt, sonst die Luftlinie', () => {
    const routes = [route('CAR', place(38.7, -9.1), place(37.1, -8.4), '2026-12-14')];
    const line = [{ lat: 38.7, lon: -9.1 }, { lat: 38, lon: -8.9 }, { lat: 37.1, lon: -8.4 }];
    const with_ = (source: 'OSRM' | 'LINE') => new Map([['CAR-2026-12-14', { meters: 1, minutes: 1, source, line }]]);
    expect(carLines(routes, null, with_('OSRM'))).toEqual([{ road: true, line }]);
    expect(carLines(routes, null, with_('LINE'))[0].road).toBe(false);
  });

  it('filtert auf den gewählten Tag', () => {
    const routes = [route('CAR', place(38.7, -9.1), place(37.1, -8.4), '2026-12-14'), route('CAR', place(38.7, -9.1), place(37.1, -8.4), '2026-12-15')];
    expect(carLines(routes, '2026-12-15')).toHaveLength(1);
    expect(carLines(routes, '2026-12-16')).toHaveLength(0);
  });
});

describe('Tour-Stopps auf der Karte', () => {
  it('zeigt Stopps und Endpunkt als eigene Punkte am Tag der Tour', () => {
    const tour = { id: 't', date: '2031-04-12', startTime: '09:00', position: 0, title: 'Tour', category: 'TOUR',
      placeName: 'Start', latitude: 32.6, longitude: -16.9,
      tour: { endPlaceName: 'Hotel', endLatitude: 32.7, endLongitude: -16.8,
        stops: [{ name: 'Pico', latitude: 32.7, longitude: -16.5, time: '10:15:00', note: null }] } } as unknown as ActivityDto;
    const stops = tripPoints([tour], [], []).filter((p) => p.kind === 'stop');
    expect(stops.map((p) => [p.title, p.day, p.subtitle])).toEqual([
      ['Pico', '2031-04-12', 'Stopp 1 · Tour · 10:15'],
      ['Hotel', '2031-04-12', 'Ende · Tour'],
    ]);
  });
});
