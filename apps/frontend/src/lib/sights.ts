// Orte für Aktivitäten im Umkreis (#109): Abruf-Parameter, Darstellung und Übernehmen in den Tagesplan.
// Die Liste kommt vom Backend (OpenStreetMap über Overpass); hier passiert nur Formatierung und Filter-Aufbau.

import type { ActivityCategory, ForecastDayDto, SightItemDto } from '../api/client';
import type { ActivityForm } from './activities';

export const SIGHT_RADII = [1000, 2000, 5000] as const;
export const DEFAULT_SIGHT_RADIUS = 2000;

export type SightSetting = 'indoor' | 'outdoor' | null;
export type SightSort = 'distance' | 'known';

export interface SightFilter {
  radius: number;
  /** Kategorie-Code (z. B. „museum“) oder null für alle */
  category: string | null;
  setting: SightSetting;
  openOnly: boolean;
  freeOnly: boolean;
  wheelchairOnly: boolean;
  sort: SightSort;
}

export function defaultSightFilter(): SightFilter {
  return {
    radius: DEFAULT_SIGHT_RADIUS, category: null, setting: null, openOnly: false, freeOnly: false,
    wheelchairOnly: false, sort: 'distance',
  };
}

export function sightQuery(lat: number, lon: number, filter: SightFilter): string {
  const q = new URLSearchParams({ lat: String(lat), lon: String(lon), radius: String(filter.radius) });
  if (filter.category) q.set('category', filter.category);
  if (filter.setting) q.set('setting', filter.setting);
  if (filter.openOnly) q.set('open', 'true');
  if (filter.freeOnly) q.set('free', 'true');
  if (filter.wheelchairOnly) q.set('wheelchair', 'true');
  if (filter.sort !== 'distance') q.set('sort', filter.sort);
  return `/api/v1/sights?${q}`;
}

/** Kurze Merkmale eines Orts für die Chips unter dem Namen. */
export function sightTags(item: SightItemDto): string[] {
  const tags: string[] = [];
  if (item.indoor === true) tags.push('Drinnen');
  if (item.indoor === false) tags.push('Draußen');
  if (item.free === true) tags.push('Kostenlos');
  if (item.wheelchair === 'yes') tags.push('Rollstuhlgerecht');
  if (item.wheelchair === 'limited') tags.push('Teilweise rollstuhlgerecht');
  return tags;
}

/** Wikidata-Seite des Orts (Bilder, Beschreibung, Wikipedia-Links in allen Sprachen) – nur mit gültiger Kennung. */
export function sightInfoUrl(item: SightItemDto): string | null {
  return item.wikidata && /^Q\d+$/.test(item.wikidata) ? `https://www.wikidata.org/wiki/${item.wikidata}` : null;
}

const CATEGORY_FOR: Record<string, ActivityCategory> = {
  museum: 'CULTURE', gallery: 'CULTURE', theatre: 'CULTURE',
  park: 'NATURE', nature: 'NATURE', beach: 'NATURE', viewpoint: 'SIGHTSEEING',
  worship: 'SIGHTSEEING', historic: 'SIGHTSEEING', attraction: 'SIGHTSEEING',
  zoo: 'EXCURSION', aquarium: 'EXCURSION', theme_park: 'EXCURSION',
};

/**
 * Übernimmt einen Ort für einen Reisetag (#23): mit Uhrzeit als fester Programmpunkt, ohne als Idee. Eintritt
 * bleibt leer, die Notizen halten Adresse, Öffnungszeiten und Website fest.
 */
export function sightActivity(item: SightItemDto, date: string, time: string, currency: string): ActivityForm {
  return {
    date,
    time,
    title: item.name,
    category: CATEGORY_FOR[item.category] ?? 'SIGHTSEEING',
    placeName: item.name,
    latitude: item.latitude,
    longitude: item.longitude,
    amount: '',
    currency,
    rate: '',
    bookingStatus: 'OPEN',
    link: item.website ?? item.mapUrl,
    notes: [
      item.address,
      item.openingHours ? `Öffnungszeiten (OpenStreetMap): ${item.openingHours}` : null,
      item.website ? `Karte: ${item.mapUrl}` : null,
    ].filter((part): part is string => Boolean(part)).join('\n'),
  };
}

/** Regentag: Regenwahrscheinlichkeit ab 60 % oder ab 2 mm Niederschlag. */
export function isRainy(day: Pick<ForecastDayDto, 'rainChance' | 'precipitationMm'> | undefined): boolean {
  if (!day) return false;
  return (day.rainChance ?? 0) >= 60 || (day.precipitationMm ?? 0) >= 2;
}

/** Orte drinnen zuerst, sonst unverändert (stabil – innerhalb der Gruppen bleibt die Entfernung). */
export function indoorFirst(items: SightItemDto[]): SightItemDto[] {
  const rank = (s: SightItemDto) => (s.indoor === true ? 0 : s.indoor === null ? 1 : 2);
  return items.map((s, i) => ({ s, i })).sort((a, b) => rank(a.s) - rank(b.s) || a.i - b.i).map((x) => x.s);
}
