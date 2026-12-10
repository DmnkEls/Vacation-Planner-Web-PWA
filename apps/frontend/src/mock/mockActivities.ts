// Feste Aktivitäts-Treffer für den Mock-Modus (Entwicklung, Screenshots) – kein Netzzugriff nötig.
import type { FetchJson } from '../lib/weather';

export const mockActivityFetch: FetchJson = async (url) => {
  const q = new URL(url).searchParams.get('q') ?? '';
  const hit = (id: number, name: string, key: string, value: string, street: string, nr: string, lat: number, lon: number) => ({
    geometry: { coordinates: [lon, lat] },
    properties: { osm_type: 'N', osm_id: id, osm_key: key, osm_value: value, name, street, housenumber: nr,
      postcode: '1100-001', city: 'Lissabon', country: 'Portugal', countrycode: 'PT' },
  });
  return {
    features: [
      hit(10, `${q} Museu`, 'tourism', 'museum', 'Rua do Século', '95', 38.7223, -9.1393),
      hit(11, `${q} Restaurant`, 'amenity', 'restaurant', 'Rua da Esperança', '7', 38.7108, -9.1366),
    ],
  };
};
