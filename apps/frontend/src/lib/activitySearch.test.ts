import { describe, expect, it } from 'vitest';
import { activitySearchUrl, parseActivityHits, searchActivities } from './activitySearch';

const feature = (key: string, value: string, name: string, extra: Record<string, unknown> = {}) => ({
  geometry: { coordinates: [-9.1393, 38.7223] },
  properties: { osm_type: 'N', osm_id: 7, osm_key: key, osm_value: value, name, street: 'Rua X', housenumber: '5',
    postcode: '1100-001', city: 'Lissabon', country: 'Portugal', ...extra },
});

describe('activitySearchUrl', () => {
  it('sucht Sehenswürdigkeiten, Restaurants und Parks, bevorzugt in der Nähe', () => {
    const url = new URL(activitySearchUrl('Museu', { latitude: 38.7, longitude: -9.1 }));
    expect(url.host).toBe('photon.komoot.io');
    expect(url.searchParams.getAll('osm_tag')).toEqual(expect.arrayContaining(['tourism:museum', 'amenity:restaurant', 'leisure:park']));
    expect(url.searchParams.get('lat')).toBe('38.7');
    expect(url.searchParams.get('lon')).toBe('-9.1');
  });
});

describe('parseActivityHits', () => {
  it('übernimmt Name, Art, Kategorie, Adresse und Koordinaten', () => {
    const [hit] = parseActivityHits({ features: [feature('tourism', 'museum', 'Museu do Azulejo')] });
    expect(hit).toEqual({
      id: 'N7',
      name: 'Museu do Azulejo',
      kind: 'Museum',
      category: 'CULTURE',
      address: 'Rua X 5, 1100-001 Lissabon, Portugal',
      place: 'Lissabon, Portugal',
      latitude: 38.7223,
      longitude: -9.1393,
    });
  });

  it('ordnet Restaurants der Kategorie Essen zu', () => {
    const [hit] = parseActivityHits({ features: [feature('amenity', 'restaurant', 'Tasca')] });
    expect(hit.category).toBe('FOOD');
  });

  it('wirft Einträge ohne Name, Koordinaten oder bekannte Art weg', () => {
    const data = {
      features: [
        feature('tourism', 'museum', ''),
        feature('shop', 'bakery', 'Bäckerei'),
        { properties: { osm_key: 'tourism', osm_value: 'museum', name: 'Ohne Koordinaten' } },
      ],
    };
    expect(parseActivityHits(data)).toEqual([]);
  });

  it('entfernt doppelte Treffer', () => {
    const f = feature('tourism', 'museum', 'Museu');
    expect(parseActivityHits({ features: [f, f] })).toHaveLength(1);
  });
});

describe('searchActivities', () => {
  it('fragt erst ab drei Zeichen', async () => {
    let called = false;
    const r = await searchActivities('ab', async () => { called = true; return {}; });
    expect(r).toEqual([]);
    expect(called).toBe(false);
  });
});
