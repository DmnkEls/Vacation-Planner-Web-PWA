// Feste Ortsvorschläge für den Mock-Modus (Entwicklung, Screenshots) – kein Netzzugriff nötig.
// Das Wetter je Tag kommt im Mock-Modus über das Mock-Backend (mockApi.ts), nicht über diesen Umweg.
import type { FetchJson } from '../lib/weather';

export const mockFetchJson: FetchJson = async (url) => {
  const q = decodeURIComponent(new URL(url).searchParams.get('name') ?? '');
  return {
    results: [
      { name: q, latitude: 38.7167, longitude: -9.1333, country: 'Portugal', admin1: 'Lissabon' },
      { name: `${q} Nord`, latitude: 41.15, longitude: -8.61, country: 'Portugal', admin1: 'Porto' },
    ],
  };
};
