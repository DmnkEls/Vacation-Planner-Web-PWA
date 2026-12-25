import { describe, expect, it } from 'vitest';
import type { RestaurantDto, RestaurantItemDto } from '../api/client';
import { checkedActivity } from './activities';
import { mockRequest } from '../mock/mockApi';
import {
  adoptedLabel, cuisineOptions, formatDistance, openLabel, openState, restaurantActivity, restaurantErrorMessage,
  restaurantQuery, restaurantStand, restaurantStatusText,
} from './restaurants';

const item = (over: Partial<RestaurantItemDto>): RestaurantItemDto => ({
  id: 'node/1', name: 'Tasca do Kiko', kind: 'RESTAURANT', kindLabel: 'Restaurant', cuisines: ['portuguese'],
  cuisineLabel: 'portugiesisch', distanceM: 120, openingHours: 'Mo-Su 12:00-22:00', openNow: true, mapUrl:
  'https://www.openstreetmap.org/node/1', latitude: 38.7, longitude: -9.1, address: null, ...over,
});

describe('restaurants: Darstellung', () => {
  it('misst die Entfernung als Gehweg', () => {
    expect(formatDistance(72)).toBe('70 m');
    expect(formatDistance(240)).toBe('240 m');
    expect(formatDistance(987)).toBe('990 m');
    expect(formatDistance(1000)).toBe('1 km');
    expect(formatDistance(1240)).toBe('1,2 km');
    expect(formatDistance(5000)).toBe('5 km');
  });

  it('nennt den Öffnungszustand ehrlich, auch wenn er unbekannt ist', () => {
    expect(openLabel(item({ openNow: true }))).toBe('Jetzt geöffnet');
    expect(openLabel(item({ openNow: false }))).toBe('Jetzt geschlossen');
    expect(openLabel(item({ openNow: null, openingHours: 'Mo-Fr 12:00+"nach Bedarf"' }))).toBe('Öffnungszeiten auf der Karte prüfen');
    expect(openLabel(item({ openNow: null, openingHours: null }))).toBe('Keine Öffnungszeiten erfasst');
    expect(openState(item({ openNow: null }))).toBe('unknown');
  });

  it('baut den Abruf mit Umkreis, Küche und Offen-Filter', () => {
    expect(restaurantQuery(38.7167, -9.1333, { radius: 1000, cuisine: null, openOnly: false }))
      .toBe('/api/v1/restaurants?lat=38.7167&lon=-9.1333&radius=1000');
    expect(restaurantQuery(38.7167, -9.1333, { radius: 2000, cuisine: 'italian', openOnly: true }))
      .toBe('/api/v1/restaurants?lat=38.7167&lon=-9.1333&radius=2000&cuisine=italian&open=true');
  });

  it('bietet nur Küchen an, die es in der Liste gibt, alphabetisch', () => {
    const options = cuisineOptions([
      item({ id: 'a', cuisines: ['portuguese', 'seafood'], cuisineLabel: 'portugiesisch, Meeresfrüchte' }),
      item({ id: 'b', cuisines: ['pizza', 'italian'], cuisineLabel: 'Pizza, italienisch' }),
      item({ id: 'c', cuisines: ['portuguese'], cuisineLabel: 'portugiesisch' }),
      item({ id: 'd', cuisines: ['vegan'], cuisineLabel: null }),
    ]);
    // wie im Wörterbuch, unabhängig von Groß- und Kleinschreibung
    expect(options).toEqual([
      { code: 'italian', label: 'italienisch' },
      { code: 'seafood', label: 'Meeresfrüchte' },
      { code: 'pizza', label: 'Pizza' },
      { code: 'portuguese', label: 'portugiesisch' },
      { code: 'vegan', label: 'vegan' },
    ]);
  });

  it('beschreibt Laden, alten Stand und Fehler in einem Satz', () => {
    const base: RestaurantDto = {
      status: 'ready', stale: false, refreshing: false, latitude: 1, longitude: 1, radiusM: 1000, fetchedAt: null,
      zone: null, localTime: null, total: 0, items: [], source: { id: 'openstreetmap', name: 'OpenStreetMap',
        attribution: '© OpenStreetMap-Mitwirkende', license: 'ODbL', url: 'https://www.openstreetmap.org/copyright' },
      retryAfterSeconds: null, hint: null,
    };
    expect(restaurantStatusText(null)).toBeNull();
    expect(restaurantStatusText(base)).toBeNull();
    expect(restaurantStatusText({ ...base, status: 'loading', retryAfterSeconds: 3, hint: 'Lädt …' })).toBe('Lädt …');
    expect(restaurantStatusText({ ...base, status: 'loading', hint: null })).toBe('Liste wird geladen …');
    expect(restaurantStatusText({ ...base, stale: true, refreshing: true, hint: 'Letzter Stand, lade neu' })).toBe('Letzter Stand, lade neu');
    expect(restaurantStatusText({ ...base, stale: true, hint: null })).toContain('antwortet gerade nicht');
  });

  it('zeigt den Abrufzeitpunkt mit Ortszeit', () => {
    const dto = restaurantStand({
      status: 'ready', stale: false, refreshing: false, latitude: 1, longitude: 1, radiusM: 1000,
      fetchedAt: '2026-11-27T12:30:00Z', zone: 'Europe/Lisbon', localTime: '12:30', total: 0, items: [],
      source: { id: 'openstreetmap', name: 'OpenStreetMap', attribution: '© OpenStreetMap-Mitwirkende', license: 'ODbL', url: '' },
      retryAfterSeconds: null, hint: null,
    });
    expect(dto).toBe('Stand 27.11. 12:30 Uhr Ortszeit')
    // Mitternacht in Lissabon ist in Auckland schon der nächste Tag – der Stand rechnet in der Zeitzone am Ort
    expect(restaurantStand({ ...(null as unknown as RestaurantDto), fetchedAt: '2026-11-27T23:30:00Z', zone: 'Pacific/Auckland', localTime: null })).toBe('Stand 28.11. 12:30 Uhr Ortszeit')
    expect(restaurantStand({ ...(null as unknown as RestaurantDto), fetchedAt: '2026-11-27T23:30:00Z', zone: 'Europe/Lisbon', localTime: null })).toBe('Stand 27.11. 23:30 Uhr Ortszeit');
    expect(restaurantStand({ ...(null as unknown as RestaurantDto) })).toBeNull();
  });

  it('übersetzt den Fehler des Backends, ohne die Reise schlechtzureden', () => {
    expect(restaurantErrorMessage({ detail: 'OpenStreetMap antwortet gerade nicht. Alles andere in der Reise funktioniert weiter.' }))
      .toBe('OpenStreetMap antwortet gerade nicht. Alles andere in der Reise funktioniert weiter.');
    expect(restaurantErrorMessage({ message: 'Netzwerk' })).toBe('Netzwerk');
    expect(restaurantErrorMessage({})).toContain('Alles andere in der Reise funktioniert weiter');
  });
});

describe('restaurants: Übernehmen in den Tagesplan (#23)', () => {
  it('macht aus einem Lokal eine Aktivität ohne Kosten – mit Ort, Link, Adresse und Öffnungszeiten in den Notizen', () => {
    expect(restaurantActivity(item({ address: 'Rua do Porto 12' }), '2027-05-02', '19:30', 'EUR')).toEqual({
      date: '2027-05-02', time: '19:30', title: 'Tasca do Kiko', category: 'FOOD', placeName: 'Tasca do Kiko',
      latitude: 38.7, longitude: -9.1, amount: '', currency: 'EUR', rate: '', bookingStatus: 'OPEN',
      link: 'https://www.openstreetmap.org/node/1',
      notes: 'Rua do Porto 12\nÖffnungszeiten (OpenStreetMap): täglich 12–22\u00A0Uhr',
    });
  });

  it('lässt die Notizen leer, wenn weder Adresse noch Öffnungszeiten bekannt sind', () => {
    expect(restaurantActivity(item({ address: null, openingHours: null }), '2027-05-02', '', 'NOK').notes).toBe('');
    expect(restaurantActivity(item({ address: null }), '2027-05-02', '', 'NOK').notes)
      .toBe('Öffnungszeiten (OpenStreetMap): täglich 12–22\u00A0Uhr');
  });

  it('besteht die Prüfung des Aktivitätsformulars: ohne Uhrzeit als Idee, mit Uhrzeit fest eingeplant, ohne Betrag', () => {
    const idea = checkedActivity(restaurantActivity(item({}), '2027-05-02', '', 'EUR'), 'EUR');
    expect(idea.startTime).toBeNull();
    expect(idea.amount).toBeNull();
    expect(checkedActivity(restaurantActivity(item({}), '2027-05-02', '19:30', 'EUR'), 'EUR').startTime).toBe('19:30');
  });

  it('bestätigt mit Tag und Uhrzeit oder als Idee für den Tag', () => {
    expect(adoptedLabel('2027-05-01', '')).toBe('als Idee für 1. Mai 2027 übernommen');
    expect(adoptedLabel('2027-05-01', '19:30')).toBe('für 1. Mai 2027, 19:30 Uhr übernommen');
  });
});

describe('Mock-Backend: Restaurants (#24)', () => {
  it('liefert eine sortierte Liste mit Herkunft und filtert nach Umkreis, Küche und Offen', async () => {
    const all = await mockRequest<RestaurantDto>('/api/v1/restaurants?lat=37.1187&lon=-8.5186&radius=1000');
    expect(all.status).toBe('ready');
    expect(all.total).toBe(6);
    expect(all.items.map((i) => i.name)).toEqual([
      'O Sapo Gordo', 'Pastelaria Doce Mar', 'Pizza al Forno', 'Sushi Bar Kaito', 'Churrasqueira Rio', 'Snack do Beco',
    ]);
    expect(all.items.map((i) => i.distanceM)).toEqual([...all.items.map((i) => i.distanceM)].sort((a, b) => a - b));
    expect(all.source.attribution).toBe('© OpenStreetMap-Mitwirkende');
    expect(all.localTime).toMatch(/^\d{2}:\d{2}$/);
    expect(all.items[0].mapUrl).toMatch(/^https:\/\/www\.openstreetmap\.org\/node\//);

    const near = await mockRequest<RestaurantDto>('/api/v1/restaurants?lat=37.1187&lon=-8.5186&radius=500');
    expect(near.total).toBe(5);
    const italian = await mockRequest<RestaurantDto>('/api/v1/restaurants?lat=37.1187&lon=-8.5186&radius=1000&cuisine=ITALIAN');
    expect(italian.items.map((i) => i.name)).toEqual(['Pizza al Forno']);
    const open = await mockRequest<RestaurantDto>('/api/v1/restaurants?lat=37.1187&lon=-8.5186&radius=1000&open=true');
    expect(open.items.every((i) => i.openNow === true)).toBe(true);
    expect(open.items.map((i) => i.name)).toEqual(['O Sapo Gordo', 'Pastelaria Doce Mar', 'Snack do Beco']);
    expect(open.total).toBe(6);

    await expect(mockRequest('/api/v1/restaurants?lat=95&lon=0')).rejects.toThrow('Koordinaten');
    await expect(mockRequest('/api/v1/restaurants?lat=10&lon=0&radius=50')).rejects.toThrow('Umkreis');
  });
});
