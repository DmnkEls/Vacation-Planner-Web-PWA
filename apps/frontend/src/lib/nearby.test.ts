import { describe, expect, it } from 'vitest';
import { distanceText, rankByDistance } from './nearby';
import { parsePortHits, portSearchUrl } from './portSearch';

const spot = (name: string, latitude: number, longitude: number) => ({ name, latitude, longitude });
const near = { latitude: 28.1, longitude: -15.4 }; // Gran Canaria

describe('Vorschläge nach Entfernung', () => {
  it('sortiert den nächsten Treffer nach vorn', () => {
    const r = rankByDistance([spot('fern', 28.5, -15.9), spot('nah', 28.11, -15.41)], near);
    expect(r.map((x) => x.name)).toEqual(['nah', 'fern']);
  });

  it('wirft weit entfernte Orte (Washington bei Spanien) weg, solange es nähere gibt', () => {
    const r = rankByDistance([spot('Washington', 38.9, -77.0), spot('Teide', 28.27, -16.64)], near);
    expect(r.map((x) => x.name)).toEqual(['Teide']);
  });

  it('behält Treffer, wenn alle weit weg sind', () => {
    const r = rankByDistance([spot('Washington', 38.9, -77.0)], near);
    expect(r).toHaveLength(1);
  });

  it('lässt die Reihenfolge ohne Bezugspunkt', () => {
    expect(rankByDistance([spot('b', 0, 0), spot('a', 1, 1)], null).map((x) => x.name)).toEqual(['b', 'a']);
  });

  it('formatiert Entfernungen', () => {
    expect(distanceText(350)).toBe('350 m');
    expect(distanceText(12400)).toBe('12,4 km');
  });
});

describe('Hafensuche', () => {
  it('sucht nur Hafen-Arten', () => {
    const url = new URL(portSearchUrl('Las Palmas', near));
    expect(url.searchParams.getAll('osm_tag')).toContain('amenity:ferry_terminal');
    expect(url.searchParams.getAll('osm_tag')).not.toContain('place:city');
  });

  it('übernimmt nur Häfen und Terminals, keine Städte', () => {
    const data = { features: [
      { geometry: { coordinates: [-15.42, 28.14] }, properties: { name: 'Puerto de la Luz', osm_key: 'harbour', osm_value: 'yes', city: 'Las Palmas', country: 'Spanien' } },
      { geometry: { coordinates: [-15.43, 28.1] }, properties: { name: 'Las Palmas', osm_key: 'place', osm_value: 'city', country: 'Spanien' } },
    ] };
    const hits = parsePortHits(data);
    expect(hits.map((h) => h.label)).toEqual(['Puerto de la Luz, Las Palmas, Spanien']);
  });
});
