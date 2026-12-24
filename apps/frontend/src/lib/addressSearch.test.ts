import { describe, expect, it, vi } from 'vitest';
import { addressSearchUrl, hitNote, parseAddressHits, searchAddresses } from './addressSearch';
import { mockAddressJson } from '../mock/mockAddresses';

const feature = (p: Record<string, string>, at: [number, number] = [6.76, 51.43]) => ({ geometry: { coordinates: at }, properties: p });
const DE = { country: 'Deutschland', countrycode: 'DE' };
const lines = (hits: { line: string; area: string }[]) => hits.map((h) => `${h.line} | ${h.area}`);

describe('Adresssuche', () => {
  it('fasst Einträge derselben Hausnummer zusammen und nennt Postleitzahl und Ort', async () => {
    const hits = await searchAddresses('Burgplatz 19', mockAddressJson);
    expect(lines(hits)).toEqual(['Burgplatz 19 | 47051 Duisburg', 'Burgplatz 19 | 40213 Düsseldorf']);
    expect(hits[0]).toMatchObject({ label: 'Burgplatz 19, 47051 Duisburg', kind: 'house', latitude: 51.4352, longitude: 6.7623 });
  });

  it('nimmt nur Gebäude mit der eingetippten Hausnummer', () => {
    const data = { features: ['19', '19a', '190', '7'].map((housenumber) => feature({ type: 'house', street: 'Burgplatz', housenumber, postcode: '47051', city: 'Duisburg', ...DE })) };
    expect(lines(parseAddressHits(data, 'Burgplatz 19, 47051 Duisburg'))).toEqual(['Burgplatz 19 | 47051 Duisburg']);
    expect(lines(parseAddressHits(data, 'Burgplatz 19 A Duisburg'))).toEqual(['Burgplatz 19 | 47051 Duisburg', 'Burgplatz 19a | 47051 Duisburg']);
    expect(lines(parseAddressHits(data, 'Burgplatz 7 Altstadt'))).toEqual(['Burgplatz 7 | 47051 Duisburg']);
  });

  it('nennt das Land im Ausland und bei Orten', () => {
    const data = { features: [
      feature({ type: 'house', street: 'Rua Augusta', housenumber: '100', postcode: '1100-050', city: 'Lissabon', country: 'Portugal', countrycode: 'PT' }),
      feature({ type: 'city', name: 'Duisburg', state: 'Nordrhein-Westfalen', ...DE }),
      feature({ type: 'city', name: 'Berlin', city: 'Berlin', ...DE }),
    ] };
    expect(lines(parseAddressHits(data, 'x 100'))).toEqual(['Rua Augusta 100 | 1100-050 Lissabon, Portugal', 'Duisburg | Nordrhein-Westfalen, Deutschland', 'Berlin | Deutschland']);
  });

  it('kennzeichnet Treffer, die ungenauer sind als eine Hausadresse', async () => {
    const [street] = await searchAddresses('Burgplatz', mockAddressJson);
    expect(street.kind).toBe('street');
    expect(hitNote(street, 'Burgplatz')).toBeNull();
    expect(hitNote(street, 'Burgplatz 999')).toBe('ohne Hausnummer');
    const [city] = await searchAddresses('Duisburg', mockAddressJson).then((h) => h.filter((x) => x.kind === 'place'));
    expect(hitNote(city, 'Duisburg')).toBe('nur Ort');
  });

  it('fragt erst ab drei Zeichen und ohne Hausnummer nicht nach Gebäuden', async () => {
    const fetchJson = vi.fn(async () => ({ features: [] }));
    expect(await searchAddresses(' Du ', fetchJson)).toEqual([]);
    expect(fetchJson).not.toHaveBeenCalled();
    const layers = (q: string) => new URL(addressSearchUrl(q)).searchParams.getAll('layer');
    expect(layers('Duisburg')).toEqual(['street', 'city', 'district']);
    expect(layers('47051 Duisburg')).toEqual(['street', 'city', 'district']); // Postleitzahl, keine Hausnummer
    expect(layers('Burgplatz 19')).toEqual(['house', 'street', 'city']);
    expect(layers('Burgplatz 19a, 47051 Duisburg')).toEqual(['house', 'street', 'city']);
  });

  it('versucht es ohne die Postleitzahl, wenn sie nichts findet', async () => {
    const asked: string[] = [];
    const fetchJson = async (url: string) => {
      asked.push(new URL(url).searchParams.get('q')!);
      return asked.length === 1 ? { features: [] } : mockAddressJson(url);
    };
    expect(lines(await searchAddresses('47051 Duisburg', fetchJson))[0]).toBe('Duisburg | Nordrhein-Westfalen, Deutschland');
    expect(asked).toEqual(['47051 Duisburg', 'Duisburg']);
    asked.length = 0;
    expect(await searchAddresses('Gibtesnicht 1', async (url) => { asked.push(url); return { features: [] }; })).toEqual([]);
    expect(asked).toHaveLength(1);
  });

  it('übersteht unvollständige Antworten', () => {
    expect(parseAddressHits(null, 'x')).toEqual([]);
    expect(parseAddressHits({ features: [{}, { properties: { type: 'street', name: 'Ohne Lage' } }, feature({ type: 'house', street: 'Ohne Nummer' })] }, 'x 1')).toEqual([]);
  });
});
