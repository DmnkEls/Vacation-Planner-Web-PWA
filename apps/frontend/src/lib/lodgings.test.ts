import { describe, expect, it } from 'vitest';
import { addressSearchUrl, lodgingSearchUrl, parseAddresses, parseLodgings, searchAddresses, searchLodgings } from './lodgings';

const feature = (props: Record<string, unknown>, coords: [number, number] = [-8.4677, 37.0956]) => ({
  geometry: { coordinates: coords },
  properties: { osm_type: 'N', osm_id: 1, osm_key: 'tourism', osm_value: 'hotel', name: 'Hotel Tivoli', ...props },
});

describe('lodgingSearchUrl', () => {
  it('sucht nur Unterkünfte und bevorzugt die Nähe des Ziels', () => {
    const url = new URL(lodgingSearchUrl(' Tivoli ', { latitude: 37.1, longitude: -8.5 }));
    expect(url.host).toBe('photon.komoot.io');
    expect(url.searchParams.get('q')).toBe('Tivoli');
    expect(url.searchParams.getAll('osm_tag')).toContain('tourism:hotel');
    expect(url.searchParams.getAll('osm_tag')).toContain('tourism:apartment');
    expect(url.searchParams.get('lat')).toBe('37.1');
    expect(url.searchParams.get('lon')).toBe('-8.5');
  });

  it('ohne Ziel ohne Ortsbezug', () => {
    expect(new URL(lodgingSearchUrl('Tivoli')).searchParams.has('lat')).toBe(false);
  });
});

describe('parseLodgings', () => {
  it('baut Adresse und Ort aus den OSM-Angaben', () => {
    const [l] = parseLodgings({ features: [feature({ street: 'Rua do Farol', housenumber: '12', postcode: '8400-505', city: 'Carvoeiro', country: 'Portugal', countrycode: 'PT' })] });
    expect(l).toEqual({
      id: 'N1', name: 'Hotel Tivoli', kind: 'Hotel', address: 'Rua do Farol 12, 8400-505 Carvoeiro, Portugal',
      place: 'Carvoeiro, Portugal', latitude: 37.0956, longitude: -8.4677, countryCode: 'PT',
    });
  });

  it('übersetzt die Art und nimmt Dorf oder Region, wenn keine Stadt da ist', () => {
    const [l] = parseLodgings({ features: [feature({ osm_value: 'guest_house', village: 'Ferragudo', country: 'Portugal' })] });
    expect(l.kind).toBe('Pension');
    expect(l.place).toBe('Ferragudo, Portugal');
    expect(l.address).toBe('Ferragudo, Portugal');
  });

  it('verwirft Einträge ohne Namen, ohne Koordinaten, Doppelte und Nicht-Unterkünfte', () => {
    const list = parseLodgings({
      features: [
        feature({ name: undefined }),
        { properties: { osm_type: 'N', osm_id: 2, osm_key: 'tourism', osm_value: 'hotel', name: 'Ohne Ort' } },
        feature({ osm_key: 'amenity', osm_value: 'restaurant', osm_id: 3 }),
        feature({ osm_id: 4 }),
        feature({ osm_id: 4 }),
      ],
    });
    expect(list.map((l) => l.id)).toEqual(['N4']);
  });

  it('übersteht leere und kaputte Antworten', () => {
    expect(parseLodgings(null)).toEqual([]);
    expect(parseLodgings({})).toEqual([]);
  });
});

describe('searchLodgings', () => {
  it('fragt erst ab drei Zeichen', async () => {
    let calls = 0;
    const fetchJson = async () => { calls++; return { features: [feature({})] }; };
    expect(await searchLodgings('Ho', fetchJson)).toEqual([]);
    expect(calls).toBe(0);
    expect(await searchLodgings('Hotel', fetchJson)).toHaveLength(1);
    expect(calls).toBe(1);
  });
});

describe('Adresssuche', () => {
  it('sucht Häuser und Straßen, bevorzugt in der Nähe', () => {
    const url = new URL(addressSearchUrl('Rua do Farol 12', { latitude: 37.1, longitude: -8.5 }));
    expect(url.searchParams.getAll('layer')).toContain('house');
    expect(url.searchParams.get('lat')).toBe('37.1');
    expect(url.searchParams.has('osm_tag')).toBe(false);
  });

  it('baut die Adresse aus Straße, Hausnummer, PLZ, Ort und Land und entfernt Doppelte', () => {
    const house = { geometry: { coordinates: [-8.4677, 37.0956] }, properties: { osm_type: 'N', osm_id: 7, osm_key: 'place', osm_value: 'house',
      street: 'Rua do Farol', housenumber: '12', postcode: '8400-505', city: 'Carvoeiro', country: 'Portugal' } };
    const street = { geometry: { coordinates: [-8.46, 37.09] }, properties: { osm_type: 'W', osm_id: 8, osm_key: 'highway', osm_value: 'residential',
      name: 'Rua da Praia', city: 'Ferragudo', country: 'Portugal' } };
    const hits = parseAddresses({ features: [house, house, street, { properties: { name: 'ohne Lage' } }] });
    expect(hits.map((h) => h.address)).toEqual(['Rua do Farol 12, 8400-505 Carvoeiro, Portugal', 'Rua da Praia, Ferragudo, Portugal']);
    expect(hits[0]).toMatchObject({ place: 'Carvoeiro, Portugal', latitude: 37.0956, longitude: -8.4677 });
  });

  it('nennt Städte, Bahnhöfe und Häfen beim Namen', () => {
    const hits = parseAddresses({
      features: [
        feature({ osm_key: 'place', osm_value: 'city', name: 'Lagos', country: 'Portugal' }),
        feature({
          osm_key: 'railway', osm_value: 'station', name: 'Hamburg Hauptbahnhof', street: 'Hachmannplatz', housenumber: '16',
          postcode: '20099', city: 'Hamburg', country: 'Deutschland',
        }),
        feature({ osm_key: 'amenity', osm_value: 'ferry_terminal', name: 'Norddeich Mole', city: 'Norden', country: 'Deutschland' }),
        feature({ osm_key: 'tourism', osm_value: 'hotel', name: 'Hotel Tivoli', street: 'Rua do Farol', housenumber: '12', city: 'Carvoeiro', country: 'Portugal' }),
      ],
    });
    expect(hits.map((h) => h.address)).toEqual([
      'Lagos, Portugal', 'Hamburg Hauptbahnhof, 20099 Hamburg, Deutschland', 'Norddeich Mole, Norden, Deutschland', 'Rua do Farol 12, Carvoeiro, Portugal',
    ]);
    expect(hits.map((h) => h.place)).toEqual(['Lagos, Portugal', 'Hamburg, Deutschland', 'Norden, Deutschland', 'Carvoeiro, Portugal']);
  });

  it('fragt erst ab vier Zeichen', async () => {
    let calls = 0;
    const fetchJson = async () => { calls++; return { features: [] }; };
    expect(await searchAddresses('Rua', fetchJson)).toEqual([]);
    expect(calls).toBe(0);
  });
});
