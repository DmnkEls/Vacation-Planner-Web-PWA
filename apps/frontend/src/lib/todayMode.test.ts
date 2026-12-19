import { describe, expect, it } from 'vitest';
import type { ActivityDto } from '../api/client';
import { doneKey, leaveLabel, mapPins, nextStop, nextTarget, readDone, routeToNext, todayStops, walkTo, writeDone } from './todayMode';

const a = (id: string, startTime: string | null, lat: number | null, lon: number | null, position = 0) =>
  ({ id, date: '2026-12-14', startTime, position, latitude: lat, longitude: lon, title: id }) as unknown as ActivityDto;

describe('Heute-Modus', () => {
  it('zeigt nur heutige Stopps mit Ort, erledigte markiert', () => {
    const list = [a('frueh', '09:00', 28.1, -15.4), a('ohne-ort', '10:00', null, null), a('spaet', '18:00', 28.2, -15.5)];
    const stops = todayStops(list, '2026-12-14', new Set(['frueh']));
    expect(stops.map((s) => [s.activity.id, s.done])).toEqual([['frueh', true], ['spaet', false]]);
    expect(nextStop(stops)?.activity.id).toBe('spaet');
  });

  it('liefert keinen nächsten Stopp, wenn alles erledigt ist', () => {
    expect(nextStop(todayStops([a('x', '09:00', 1, 1)], '2026-12-14', new Set(['x'])))).toBeNull();
  });

  it('rechnet die Abgehzeit aus Uhrzeit und Gehzeit', () => {
    expect(leaveLabel('18:00', 10, '17:20')).toBe('in 30 Min. losgehen');
    expect(leaveLabel('18:00', 10, '17:55')).toBe('jetzt losgehen');
    expect(leaveLabel('18:00', 10, '18:30')).toBe('schon knapp');
    expect(leaveLabel(null, 10, '17:00')).toBeNull();
  });

  it('nimmt die Stopps einer Tour als Kartenpunkte auf, ohne Koordinaten übersprungen', () => {
    const tour = { ...a('t', '09:00', 28.1, -15.4), tour: { endPlaceName: null, endLatitude: null, endLongitude: null,
      stops: [{ name: 'Pico', latitude: 28.2, longitude: -16.5, time: '10:15', note: null },
        { name: 'ohne Ort', latitude: null, longitude: null, time: null, note: null }] } } as unknown as ActivityDto;
    expect(mapPins(todayStops([tour], '2026-12-14', new Set()), null).map((p) => p.label)).toEqual(['t', 'Pico']);
  });

  it('zielt auf den ersten offenen Stopp der Tour, danach auf die Aktivität', () => {
    const tour = { ...a('t', '09:00', 28.1, -15.4), tour: { endPlaceName: null, endLatitude: null, endLongitude: null,
      stops: [{ name: 'Pico', latitude: 28.2, longitude: -16.5, time: null, note: null },
        { name: 'Santana', latitude: 28.3, longitude: -16.6, time: null, note: null }] } } as unknown as ActivityDto;
    const [first] = todayStops([tour], '2026-12-14', new Set(['t:0']));
    expect(nextTarget(first)).toEqual({ key: 't:1', name: 'Santana', lat: 28.3, lon: -16.6, isStop: true });
    const [rest] = todayStops([tour], '2026-12-14', new Set(['t:0', 't:1']));
    expect(nextTarget(rest)?.isStop).toBe(false);
  });

  it('gibt Gehzeit für eine Entfernung', () => {
    expect(walkTo({ lat: 28.1, lon: -15.4 }, { lat: 28.1, lon: -15.4 })).toBeGreaterThanOrEqual(1);
  });

  it('speichert den Erledigt-Stand je Reise und Tag', () => {
    const store = new Map<string, string>();
    const storage = { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => void store.set(k, v) };
    writeDone(storage, 't1', '2026-12-14', new Set(['a', 'b']));
    expect([...readDone(storage, 't1', '2026-12-14')].sort()).toEqual(['a', 'b']);
    expect(readDone(storage, 't1', '2026-12-15').size).toBe(0);
    expect(store.has(doneKey('t1', '2026-12-14'))).toBe(true);
  });
});

describe('Heute-Karte', () => {
  it('markiert den nächsten offenen Stopp und erledigte Stopps getrennt', () => {
    const list = [a('frueh', '09:00', 28.1, -15.4), a('mitte', '12:00', 28.15, -15.45), a('spaet', '18:00', 28.2, -15.5)];
    const stops = todayStops(list, '2026-12-14', new Set(['frueh']));
    const pins = mapPins(stops, nextStop(stops));
    expect(pins.map((p) => [p.id, p.state])).toEqual([['frueh', 'done'], ['mitte', 'next'], ['spaet', 'open']]);
  });

  it('zeichnet die Linie vom Standort zum nächsten Stopp, sonst nichts', () => {
    const stops = todayStops([a('spaet', '18:00', 28.2, -15.5)], '2026-12-14', new Set());
    const line = routeToNext({ lat: 28.1, lon: -15.4 }, nextStop(stops));
    expect(line?.geometry.coordinates).toEqual([[-15.4, 28.1], [-15.5, 28.2]]);
    expect(routeToNext(null, nextStop(stops))).toBeNull();
    expect(routeToNext({ lat: 28.1, lon: -15.4 }, null)).toBeNull();
  });
});
