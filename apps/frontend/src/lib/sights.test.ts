import { describe, expect, it } from 'vitest';
import type { SightItemDto } from '../api/client';
import { defaultSightFilter, languageCount, sightActivity, sightInfoUrl, sightQuery, sightTags } from './sights';
import { mockSights } from '../mock/mockApi';

const item = (over: Partial<SightItemDto> = {}): SightItemDto => ({
  id: 'node/1', name: 'Museu do Azulejo', category: 'museum', categoryLabel: 'Museum', indoor: true, distanceM: 200,
  openingHours: 'Tu-Su 10:00-18:00', openNow: true, free: null, wheelchair: 'yes', known: true, wikidata: 'Q1471529',
  website: 'https://www.museudoazulejo.gov.pt', mapUrl: 'https://www.openstreetmap.org/node/1', latitude: 38.72,
  longitude: -9.11, address: 'Rua da Madre de Deus 4', ...over,
});

describe('sightQuery', () => {
  it('schickt nur gesetzte Filter', () => {
    expect(sightQuery(38.7, -9.1, defaultSightFilter())).toBe('/api/v1/sights?lat=38.7&lon=-9.1&radius=2000');
    const q = sightQuery(38.7, -9.1, {
      ...defaultSightFilter(), category: 'museum', setting: 'indoor', openOnly: true, freeOnly: true, wheelchairOnly: true, sort: 'known',
    });
    expect(q).toBe('/api/v1/sights?lat=38.7&lon=-9.1&radius=2000&category=museum&setting=indoor&open=true&free=true&wheelchair=true&sort=known');
  });
});

describe('sightTags und sightInfoUrl', () => {
  it('nennt Lage, Eintritt und Barrierefreiheit', () => {
    expect(sightTags(item())).toEqual(['Drinnen', 'Rollstuhlgerecht']);
    expect(sightTags(item({ indoor: false, free: true, wheelchair: 'limited' }))).toEqual(['Draußen', 'Kostenlos', 'Teilweise rollstuhlgerecht']);
    expect(sightTags(item({ indoor: null, wheelchair: null }))).toEqual([]);
  });

  it('verlinkt nur gültige Wikidata-Kennungen', () => {
    expect(sightInfoUrl(item())).toBe('https://www.wikidata.org/wiki/Q1471529');
    expect(sightInfoUrl(item({ wikidata: 'javascript:alert(1)' }))).toBeNull();
    expect(sightInfoUrl(item({ wikidata: null }))).toBeNull();
  });
});

describe('languageCount', () => {
  it('kennt die Einzahl', () => {
    expect([1, 2, 24].map(languageCount)).toEqual(['1 Sprache', '2 Sprachen', '24 Sprachen']);
  });
});

describe('sightActivity', () => {
  it('übernimmt einen Ort mit passender Kategorie und Website', () => {
    const a = sightActivity(item(), '2027-05-01', '10:00', 'EUR');
    expect(a.category).toBe('CULTURE');
    expect(a.title).toBe('Museu do Azulejo');
    expect(a.link).toBe('https://www.museudoazulejo.gov.pt');
    expect(a.notes).toContain('Öffnungszeiten (OpenStreetMap): Di–So 10–18\u00A0Uhr');
    expect(sightActivity(item({ category: 'beach', website: null }), '2027-05-01', '', 'EUR')).toMatchObject({
      category: 'NATURE', link: 'https://www.openstreetmap.org/node/1',
    });
  });
});

describe('mockSights', () => {
  it('filtert und sortiert wie das Backend', () => {
    const all = mockSights('/api/v1/sights?lat=38.7&lon=-9.1&radius=2000');
    expect(all.items.map((s) => s.name)).toEqual([
      'Museu do Azulejo', 'Miradouro da Graça', 'Sé de Lisboa', 'Castelo de São Jorge', 'Jardim da Estrela',
    ]);
    const indoor = mockSights('/api/v1/sights?lat=38.7&lon=-9.1&radius=2000&setting=indoor');
    expect(indoor.items.map((s) => s.name)).toEqual(['Museu do Azulejo', 'Sé de Lisboa']);
    const known = mockSights('/api/v1/sights?lat=38.7&lon=-9.1&radius=2000&sort=known');
    expect(known.items[0].known).toBe(true);
    expect(known.items.at(-1)?.name).toBe('Miradouro da Graça');
  });
});

describe('Regen', () => {
  it('erkennt Regentage und stellt Orte drinnen nach vorn', async () => {
    const { isRainy, indoorFirst } = await import('./sights');
    expect(isRainy({ rainChance: 70, precipitationMm: 0.5 })).toBe(true);
    expect(isRainy({ rainChance: 20, precipitationMm: 3 })).toBe(true);
    expect(isRainy({ rainChance: 30, precipitationMm: 0 })).toBe(false);
    expect(isRainy(undefined)).toBe(false);
    const list = [item({ id: 'a', indoor: false }), item({ id: 'b', indoor: null }), item({ id: 'c', indoor: true }), item({ id: 'd', indoor: true })];
    expect(indoorFirst(list).map((s) => s.id)).toEqual(['c', 'd', 'b', 'a']);
  });
});
