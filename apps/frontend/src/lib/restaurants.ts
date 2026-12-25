// Restaurants in der Nähe einer Unterkunft (#24): Darstellung und Abruf-Parameter. Die Liste kommt vom Backend
// (OpenStreetMap über Overpass, dort zwischengespeichert); hier passiert nur Formatierung und Filter-Aufbau.

import type { RestaurantDto, RestaurantItemDto } from '../api/client';
import type { ActivityForm } from './activities';
import { formatDate } from './format';
import { openingHoursText } from './openingHours';

/** Wählbare Umkreise in Metern; Standard 1 km laut Issue. */
export const RESTAURANT_RADII = [500, 1000, 2000, 5000] as const;
export const DEFAULT_RESTAURANT_RADIUS = 1000;

export interface RestaurantFilter {
  radius: number;
  /** OSM-Code der Küche (z. B. „italian“) oder null für alle. */
  cuisine: string | null;
  /** nur Lokals, die jetzt offen sind; unbekannte Öffnungszeiten zählen dann nicht */
  openOnly: boolean;
}

export function restaurantQuery(lat: number, lon: number, filter: RestaurantFilter): string {
  const q = new URLSearchParams({ lat: String(lat), lon: String(lon), radius: String(filter.radius) });
  if (filter.cuisine) q.set('cuisine', filter.cuisine);
  if (filter.openOnly) q.set('open', 'true');
  return `/api/v1/restaurants?${q}`;
}

/** Supermärkte und Läden für den Wocheneinkauf in der Nähe der Unterkunft (#219). */
export function shopQuery(lat: number, lon: number, radius: number, openOnly: boolean): string {
  const q = new URLSearchParams({ lat: String(lat), lon: String(lon), radius: String(radius) });
  if (openOnly) q.set('open', 'true');
  return `/api/v1/restaurants/shops?${q}`;
}

/** Entfernung als Gehweg: Meter unter einem Kilometer, sonst Kilometer mit einer Nachkommastelle. */
export function formatDistance(meters: number): string {
  if (meters < 1000) return `${Math.round(meters / 10) * 10} m`;
  return `${(meters / 1000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} km`;
}

/** Öffnungsangaben, die Restaurants und Orte im Umkreis (#109) gemeinsam haben. */
export type OpenInfo = Pick<RestaurantItemDto, 'openNow' | 'openingHours'>;
/** Stand-Angaben, die beide Listen gemeinsam haben. */
export type ListState = Pick<RestaurantDto, 'status' | 'stale' | 'refreshing' | 'hint' | 'fetchedAt' | 'zone'>;

export function openLabel(item: OpenInfo): string {
  if (item.openNow === true) return 'Jetzt geöffnet';
  if (item.openNow === false) return 'Jetzt geschlossen';
  return item.openingHours ? 'Öffnungszeiten auf der Karte prüfen' : 'Keine Öffnungszeiten erfasst';
}

export function openState(item: OpenInfo): 'open' | 'closed' | 'unknown' {
  return item.openNow === true ? 'open' : item.openNow === false ? 'closed' : 'unknown';
}

export interface CuisineOption { code: string; label: string }

/** Küchen der aktuellen Liste, alphabetisch – angeboten wird nur, was es im Umkreis wirklich gibt. */
export function cuisineOptions(items: RestaurantItemDto[]): CuisineOption[] {
  const codes = new Map<string, string>();
  for (const item of items) {
    const labels = (item.cuisineLabel ?? '').split(',').map((s) => s.trim());
    item.cuisines.forEach((code, i) => {
      if (!codes.has(code)) codes.set(code, labels[i] || code);
    });
  }
  return [...codes.entries()]
    .map(([code, label]) => ({ code, label }))
    .sort((a, b) => a.label.localeCompare(b.label, 'de'));
}

/** Eine Zeile über der Liste: was gerade los ist, oder warum nur ein alter Stand zu sehen ist. */
export function restaurantStatusText(dto: ListState | null): string | null {
  if (!dto) return null;
  if (dto.status === 'loading') return dto.hint ?? 'Liste wird geladen …';
  if (dto.stale && dto.refreshing) return dto.hint ?? 'Letzter Stand – wird gerade aktualisiert.';
  if (dto.stale) return dto.hint ?? 'Letzter Stand – der Dienst antwortet gerade nicht.';
  return null;
}

/** Abrufzeitpunkt in der Ortszeit am Reiseziel – „Stand 27.11. 12:30 Uhr Ortszeit“ – nicht in der Zeitzone des Browsers. */
export function restaurantStand(dto: ListState): string | null {
  if (!dto.fetchedAt) return null;
  const pad = (n: number) => String(n).padStart(2, '0');
  let day: string;
  let month: string;
  let clock: string;
  let ortszeit = false;
  try {
    if (!dto.zone) throw new RangeError('keine Ortszeitzone');
    const parts = new Intl.DateTimeFormat('de-DE', {
      timeZone: dto.zone, day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit',
    }).formatToParts(new Date(dto.fetchedAt));
    const get = (type: string) => parts.find((x) => x.type === type)?.value ?? '';
    day = get('day');
    month = get('month');
    clock = `${get('hour')}:${get('minute')}`;
    ortszeit = true;
  } catch {
    const at = new Date(dto.fetchedAt);
    day = pad(at.getDate());
    month = pad(at.getMonth() + 1);
    clock = `${pad(at.getHours())}:${pad(at.getMinutes())}`;
  }
  return `Stand ${day}.${month}. ${clock} Uhr${ortszeit ? ' Ortszeit' : ''}`;
}

/** Herzlich, nicht technisch: ProblemDetail einer 503-Antwort in einen Satz für die Liste übersetzen. */
export function restaurantErrorMessage(e: unknown): string {
  const detail = (e as { detail?: string; message?: string })?.detail ?? (e as { message?: string })?.message;
  if (typeof detail === 'string' && detail.trim()) return detail;
  return 'Die Liste ist gerade nicht erreichbar. Alles andere in der Reise funktioniert weiter.';
}

/**
 * Übernimmt ein Lokal für einen Reisetag in den Tagesplan (#23): mit Uhrzeit als fester Programmpunkt, ohne
 * als Idee. Kosten bleiben leer – was das Essen kostet, trägt man im Tagesplan ein. Die Notizen halten Adresse
 * und Öffnungszeiten fest, damit man sie nicht erneut suchen muss.
 */
export function restaurantActivity(item: RestaurantItemDto, date: string, time: string, currency: string): ActivityForm {
  return {
    date,
    time,
    title: item.readableName ? `${item.readableName} (${item.name})`.slice(0, 200) : item.name,
    category: 'FOOD',
    placeName: item.name,
    latitude: item.latitude,
    longitude: item.longitude,
    amount: '',
    currency,
    rate: '',
    bookingStatus: 'OPEN',
    link: item.mapUrl,
    notes: [item.address, item.openingHours ? `Öffnungszeiten (OpenStreetMap): ${openingHoursText(item.openingHours)}` : null]
      .filter((part): part is string => Boolean(part))
      .join('\n'),
  };
}

/** Bestätigung nach dem Übernehmen: „für Samstag, 1. Mai 2027, 19:30 Uhr“ oder „als Idee für Samstag, 1. Mai 2027“. */
export function adoptedLabel(date: string, time: string): string {
  return time
    ? `für ${formatDate(date, true)}, ${time} Uhr übernommen`
    : `als Idee für ${formatDate(date, true)} übernommen`;
}
