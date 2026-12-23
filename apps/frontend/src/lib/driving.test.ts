import { describe, expect, it } from 'vitest';
import type { DrivingRouteDto, RouteDto } from '../api/client';
import { carEnds, kmText, longerThanPlanned, minutesText, suggestedArrival } from './driving';

const place = (latitude: number | null, longitude: number | null) => ({ code: null, name: 'x', city: null, latitude, longitude, resolved: false });
const route = (over: Partial<RouteDto>) => ({
  mode: 'CAR', from: place(50.9, 7), to: place(54.5, 9),
  departureAt: '2027-07-04T08:00:00+02:00', arrivalAt: '2027-07-04T13:00:00+02:00', ...over,
}) as RouteDto;
const drive = (minutes: number | null): DrivingRouteDto => ({ meters: 540_000, minutes, source: minutes == null ? 'LINE' : 'OSRM', line: [] });

describe('Straßenroute (#78)', () => {
  it('schreibt Kilometer und Fahrzeit', () => {
    expect(kmText(540_321)).toBe('540 km');
    expect(kmText(8_450)).toMatch(/^8,[45] km$/);
    expect(minutesText(320)).toBe('5 h 20 min');
    expect(minutesText(25)).toBe('25 min');
    expect(minutesText(1500)).toBe('25 h');
  });

  it('kennt nur Autofahrten mit Koordinaten an beiden Enden', () => {
    expect(carEnds(route({}))).toEqual({ from: { lat: 50.9, lon: 7 }, to: { lat: 54.5, lon: 9 } });
    expect(carEnds(route({ mode: 'TRAIN' }))).toBeNull();
    expect(carEnds(route({ to: place(54.5, null) }))).toBeNull();
  });

  it('meldet eine zu knapp geplante Dauer', () => {
    expect(longerThanPlanned(route({}), drive(320))).toBe(true);
    expect(longerThanPlanned(route({}), drive(300))).toBe(false);
    expect(longerThanPlanned(route({}), drive(null))).toBe(false);
  });

  it('schlägt die Ankunft vor: aufgerundet, über Mitternacht und mit Zeitversatz', () => {
    expect(suggestedArrival('2027-07-04T08:00', 318, 0)).toBe('2027-07-04T13:20');
    expect(suggestedArrival('2027-07-04T22:00', 180, 0)).toBe('2027-07-05T01:00');
    expect(suggestedArrival('2027-07-04T08:00', 60, -1)).toBe('2027-07-04T08:00');
    expect(suggestedArrival('', 60, 0)).toBeNull();
  });
});
