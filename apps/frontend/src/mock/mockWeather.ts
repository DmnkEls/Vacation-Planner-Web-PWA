// Feste Wetterdaten für den Mock-Modus (Entwicklung, Screenshots) – kein Netzzugriff nötig.
import type { FetchJson } from '../lib/weather';

export const mockFetchJson: FetchJson = async (url) => {
  if (url.includes('geocoding-api')) {
    const q = decodeURIComponent(new URL(url).searchParams.get('name') ?? '');
    return {
      results: [
        { name: q, latitude: 38.7167, longitude: -9.1333, country: 'Portugal', admin1: 'Lissabon' },
        { name: `${q} Nord`, latitude: 41.15, longitude: -8.61, country: 'Portugal', admin1: 'Porto' },
      ],
    };
  }
  const u = new URL(url);
  const start = new Date(`${u.searchParams.get('start_date')}T12:00:00`);
  const end = new Date(`${u.searchParams.get('end_date')}T12:00:00`);
  const n = Math.max(1, Math.round((end.getTime() - start.getTime()) / 86_400_000) + 1);
  const time = Array.from({ length: n }, (_, i) => {
    const d = new Date(start);
    d.setDate(d.getDate() + i);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  });
  const wave = (base: number) => time.map((_, i) => base + ((i * 3) % 5) - 2);
  return {
    daily: {
      time,
      weather_code: time.map((_, i) => [0, 1, 3, 61, 2, 0, 95][i % 7]),
      temperature_2m_max: wave(24),
      temperature_2m_min: wave(15),
      precipitation_probability_max: time.map((_, i) => [0, 5, 20, 80, 10, 0, 60][i % 7]),
      precipitation_sum: time.map((_, i) => (i % 6 === 3 ? 4 : 0)),
    },
  };
};
