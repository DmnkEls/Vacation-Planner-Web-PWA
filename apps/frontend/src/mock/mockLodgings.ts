// Feste Unterkunfts-Treffer für den Mock-Modus (Entwicklung, Screenshots) – kein Netzzugriff nötig.
import type { FetchJson } from '../lib/weather';

export const mockLodgingFetch: FetchJson = async (url) => {
  const q = new URL(url).searchParams.get('q') ?? '';
  const hit = (id: number, name: string, value: string, street: string, nr: string, city: string, lat: number, lon: number) => ({
    geometry: { coordinates: [lon, lat] },
    properties: { osm_type: 'N', osm_id: id, osm_key: 'tourism', osm_value: value, name, street, housenumber: nr,
      postcode: '8400-505', city, country: 'Portugal', countrycode: 'PT' },
  });
  return {
    features: [
      hit(1, `${q} Carvoeiro`, 'hotel', 'Rua do Farol', '12', 'Carvoeiro', 37.0956, -8.4677),
      hit(2, `${q} Mar`, 'guest_house', 'Rua da Praia', '3', 'Ferragudo', 37.1236, -8.5196),
    ],
  };
};
