// Orte für Aktivitäten im Umkreis (#109): Abruf-Parameter, Darstellung und Übernehmen in den Tagesplan.
// Die Liste kommt vom Backend (OpenStreetMap über Overpass); hier passiert nur Formatierung und Filter-Aufbau.

import type { ActivityCategory, ForecastDayDto, SightItemDto, SightProfileDto, SightProfileRequest, SightTrait } from '../api/client';
import type { ActivityForm } from './activities';
import { openingHoursText } from './openingHours';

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

/** „24 Sprachen“, „1 Sprache“ */
export function languageCount(count: number): string {
  return count === 1 ? '1 Sprache' : `${count} Sprachen`;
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
    title: item.readableName ? `${item.readableName} (${item.name})`.slice(0, 200) : item.name,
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
      item.openingHours ? `Öffnungszeiten (OpenStreetMap): ${openingHoursText(item.openingHours)}` : null,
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

// Steckbriefe (#112): weiche Merkmale aus dem Nachtlauf, als Chips und Filter
export const TRAIT_LABELS: Record<SightTrait, string> = {
  romantisch: 'Romantisch', regentag: 'Für Regentage', ruhig: 'Ruhig', lokal: 'Eher lokal', familie: 'Mit Kindern', aussicht: 'Aussicht',
};
export const PROFILES_PER_LIST = 25;

/** Die ersten Orte einer Liste für den Nachtlauf vormerken. */
export function profileRequests(items: SightItemDto[]): SightProfileRequest[] {
  return items.slice(0, PROFILES_PER_LIST).map((s) => ({ id: s.id, name: s.name, category: s.categoryLabel, wikidata: s.wikidata }));
}

/** Merkmale, die in den Steckbriefen vorkommen, in fester Reihenfolge – nur die lohnen einen Filter. */
export function presentTraits(profiles: Iterable<SightProfileDto>): SightTrait[] {
  const seen = new Set<SightTrait>();
  for (const p of profiles) p.traits.forEach((t) => seen.add(t));
  return (Object.keys(TRAIT_LABELS) as SightTrait[]).filter((t) => seen.has(t));
}

/** Nur Orte mit dem Merkmal; ohne Merkmal alle. */
export function withTrait(items: SightItemDto[], profiles: Map<string, SightProfileDto>, trait: SightTrait | null): SightItemDto[] {
  return trait ? items.filter((s) => profiles.get(s.id)?.traits.includes(trait)) : items;
}
