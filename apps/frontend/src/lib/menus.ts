// Speisekarten (#116): Preiskategorie und Statustexte für die Restaurantliste.
import type { MenuInfoDto, MenuItemDto, MenuRequest, RestaurantItemDto } from '../api/client';
import { formatMoney } from './format';

export const PRICE_LEVELS = [1, 2, 3, 4] as const;

export function priceLevelLabel(level: number): string {
  return '€'.repeat(Math.min(4, Math.max(1, level)));
}

/** „Hauptgerichte um 1.280 ¥ · €“ – in Ortswährung, die Kategorie in Euro gerechnet. */
export function menuSummary(info: MenuInfoDto): string | null {
  if (info.status !== 'OK' || info.priceTypical == null || !info.currency) return null;
  const price = `Hauptgerichte um ${formatMoney(info.priceTypical, info.currency)}`;
  return info.priceLevel ? `${price} · ${priceLevelLabel(info.priceLevel)}` : price;
}

export function menuStatusText(info: MenuInfoDto | undefined, hasWebsite: boolean): string | null {
  if (!info) return null;
  switch (info.status) {
    case 'QUEUED': return 'Speisekarte wird heute Nacht ausgewertet.';
    case 'NO_MENU': return hasWebsite ? 'Auf der Website keine Speisekarte gefunden.' : null;
    case 'NO_PRICES': return 'Speisekarte gefunden, aber keine Preise erkannt (z. B. nur als Bild).';
    case 'BLOCKED': return 'Die Website erlaubt das automatische Auslesen nicht.';
    case 'ERROR': return 'Die Website war beim letzten Versuch nicht erreichbar.';
    default: return null;
  }
}

export function menuRequest(item: RestaurantItemDto): MenuRequest | null {
  return item.website ? { id: item.id, website: item.website, latitude: item.latitude, longitude: item.longitude } : null;
}

/** Filter „Preis bis …“: Ohne bekannte Kategorie fällt ein Lokal heraus, solange der Filter aktiv ist. */
export function withinPriceLevel(info: MenuInfoDto | undefined, max: number | null): boolean {
  return max == null || (info?.priceLevel != null && info.priceLevel <= max);
}

export const SECTION_ORDER: MenuItemDto['section'][] = ['Vorspeise', 'Hauptgericht', 'Beilage', 'Dessert', 'Getraenk'];
export const SECTION_LABELS: Record<MenuItemDto['section'], string> = {
  Vorspeise: 'Vorspeisen', Hauptgericht: 'Hauptgerichte', Beilage: 'Beilagen', Dessert: 'Desserts', Getraenk: 'Getränke',
};

/** Gerichte nach Rubrik in fester Reihenfolge; leere Rubriken fallen weg. */
export function groupMenu(items: MenuItemDto[] | undefined): { section: MenuItemDto['section']; label: string; items: MenuItemDto[] }[] {
  return SECTION_ORDER
    .map((section) => ({ section, label: SECTION_LABELS[section], items: (items ?? []).filter((i) => i.section === section) }))
    .filter((g) => g.items.length);
}
