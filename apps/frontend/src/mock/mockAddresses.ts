// Feste Adressen für den Mock-Modus (Entwicklung, Tests, Screenshots) im Format von Photon – kein Netzzugriff nötig.
import type { FetchJson } from '../lib/weather';

const DE = { country: 'Deutschland', countrycode: 'DE' };
const FEATURES = [
  { at: [6.7625, 51.4344], p: { type: 'city', name: 'Duisburg', state: 'Nordrhein-Westfalen', ...DE } },
  { at: [4.55, 50.8167], p: { type: 'district', name: 'Duisburg', city: 'Tervuren', state: 'Flämisch-Brabant', country: 'Belgien', countrycode: 'BE' } },
  // Unter einer Hausnummer liegen oft mehrere Einträge (Gebäude, Denkmal davor)
  { at: [6.7623, 51.4352], p: { type: 'house', name: 'Denkmal', street: 'Burgplatz', housenumber: '19', postcode: '47051', district: 'Altstadt', city: 'Duisburg', ...DE } },
  { at: [6.7618, 51.4353], p: { type: 'house', name: 'Rathaus', street: 'Burgplatz', housenumber: '19', postcode: '47051', district: 'Altstadt', city: 'Duisburg', ...DE } },
  { at: [6.7721, 51.2276], p: { type: 'house', street: 'Burgplatz', housenumber: '19', postcode: '40213', district: 'Altstadt', city: 'Düsseldorf', ...DE } },
  { at: [6.762, 51.435], p: { type: 'street', name: 'Burgplatz', postcode: '47051', district: 'Altstadt', city: 'Duisburg', ...DE } },
  { at: [6.7716, 51.2272], p: { type: 'street', name: 'Burgplatz', postcode: '40213', district: 'Altstadt', city: 'Düsseldorf', ...DE } },
];

export const mockAddressJson: FetchJson = async (url) => {
  const params = new URL(url).searchParams;
  const words = (params.get('q') ?? '').toLowerCase().split(/[\s,]+/).filter(Boolean);
  const layers = params.getAll('layer');
  return {
    features: FEATURES
      .filter(({ p }) => layers.includes(p.type) && words.every((w) => Object.values(p).some((v) => v.toLowerCase().startsWith(w))))
      .map(({ at, p }) => ({ geometry: { coordinates: at }, properties: p })),
  };
};
