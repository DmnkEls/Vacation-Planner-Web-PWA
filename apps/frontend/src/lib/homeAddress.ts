// Meine Adresse (Mehr → Meine Adresse): nur auf diesem Gerät gespeichert, nie auf dem Server.
// Sie dient als Start des Hinflugs und als Ziel des Rückflug-Transfers, wenn sie näher liegt als die Unterkunft.
import type { AccommodationOptionDto } from '../api/client';
import { distanceM } from './tripMap';

export interface HomeAddress {
  label: string;
  latitude: number;
  longitude: number;
  /** Straße bekannt; fehlt bei Einträgen, die nur den Ort kennen */
  exact?: boolean;
}

export const HOME_ADDRESS_KEY = 'vp.homeAddress';

/** Transfers über diese Luftlinie werden nicht geschätzt – das ergäbe Stunden, die niemand fährt. */
export const MAX_TRANSFER_M = 300_000;

export function loadHomeAddress(storage: Pick<Storage, 'getItem'> = localStorage): HomeAddress | null {
  try {
    const raw = storage.getItem(HOME_ADDRESS_KEY);
    if (!raw) return null;
    const a = JSON.parse(raw) as Partial<HomeAddress>;
    if (typeof a.label !== 'string' || typeof a.latitude !== 'number' || typeof a.longitude !== 'number') return null;
    return { label: a.label, latitude: a.latitude, longitude: a.longitude, ...(a.exact === true ? { exact: true } : {}) };
  } catch {
    return null;
  }
}

/** „Burgplatz 19, 47051 Duisburg“ in zwei Zeilen: erst die Straße (oder der Ort), dann der Rest. */
export function addressLines(label: string): [string, string] {
  const comma = label.indexOf(', ');
  return comma < 0 ? [label, ''] : [label.slice(0, comma), label.slice(comma + 2)];
}

export function saveHomeAddress(a: HomeAddress, storage: Pick<Storage, 'setItem'> = localStorage): void {
  storage.setItem(HOME_ADDRESS_KEY, JSON.stringify(a));
}

export function clearHomeAddress(storage: Pick<Storage, 'removeItem'> = localStorage): void {
  storage.removeItem(HOME_ADDRESS_KEY);
}

/**
 * Unterkünfte, die an einem Tag in Frage kommen: die mit passendem Zeitraum, sonst alle ohne Zeitraum.
 * Verworfene und solche ohne Koordinaten zählen nicht.
 */
export function staysOn(stays: readonly AccommodationOptionDto[], day: string): { name: string; latitude: number; longitude: number }[] {
  const usable = stays.filter((s) => s.status !== 'DISCARDED' && s.latitude != null && s.longitude != null);
  const dated = usable.filter((s) => s.stay.checkInDate && s.stay.checkInDate <= day && (!s.stay.checkOutDate || day <= s.stay.checkOutDate));
  return (dated.length ? dated : usable.filter((s) => !s.stay.checkInDate))
    .map((s) => ({ name: s.name, latitude: s.latitude!, longitude: s.longitude! }));
}

/**
 * Ziel für den Transfer vom Ankunftsort: die Adresse zu Hause oder die nächste Unterkunft,
 * je nachdem, was näher am Ankunftsort liegt. Liegt das Ziel über MAX_TRANSFER_M, gibt es keinen Vorschlag.
 */
export function transferDestination(
  from: { lat: number; lon: number },
  stays: { name: string; latitude: number; longitude: number }[],
  home: HomeAddress | null,
): { name: string; lat: number; lon: number } | null {
  const candidates = [
    ...stays.map((s) => ({ name: s.name, lat: s.latitude, lon: s.longitude })),
    ...(home ? [{ name: 'Zu Hause', lat: home.latitude, lon: home.longitude }] : []),
  ];
  if (!candidates.length) return null;
  const nearest = candidates.reduce((best, c) =>
    distanceM(from, { lat: c.lat, lon: c.lon }) < distanceM(from, { lat: best.lat, lon: best.lon }) ? c : best);
  return distanceM(from, { lat: nearest.lat, lon: nearest.lon }) > MAX_TRANSFER_M ? null : nearest;
}
