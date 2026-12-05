import { describe, expect, it } from 'vitest';
import type { MenuInfoDto } from '../api/client';
import { menuRequest, menuStatusText, menuSummary, priceLevelLabel, withinPriceLevel } from './menus';

const info = (over: Partial<MenuInfoDto> = {}): MenuInfoDto => ({
  id: 'node/1', status: 'OK', menuUrl: 'https://x.example/menu', currency: 'JPY', priceTypical: 1280, priceLevel: 1,
  priceCount: 9, checkedAt: '2026-12-05T02:00:00Z', ...over,
});

describe('menus', () => {
  it('fasst Preise in Ortswährung mit Kategorie zusammen', () => {
    expect(priceLevelLabel(3)).toBe('€€€');
    expect(menuSummary(info())).toMatch(/^Hauptgerichte um 1\.280\s?¥ · €$/);
    expect(menuSummary(info({ priceLevel: null }))).toMatch(/^Hauptgerichte um 1\.280\s?¥$/);
    expect(menuSummary(info({ status: 'NO_PRICES' }))).toBeNull();
  });

  it('nennt den Stand ehrlich', () => {
    expect(menuStatusText(info({ status: 'QUEUED' }), true)).toContain('heute Nacht');
    expect(menuStatusText(info({ status: 'BLOCKED' }), true)).toContain('erlaubt');
    expect(menuStatusText(undefined, true)).toBeNull();
  });

  it('filtert nach Preiskategorie und baut Anfragen nur mit Website', () => {
    expect(withinPriceLevel(info({ priceLevel: 2 }), 2)).toBe(true);
    expect(withinPriceLevel(info({ priceLevel: 3 }), 2)).toBe(false);
    expect(withinPriceLevel(undefined, 2)).toBe(false);
    expect(withinPriceLevel(undefined, null)).toBe(true);
    const base = { id: 'node/1', latitude: 1, longitude: 2 } as never;
    expect(menuRequest({ ...(base as object), website: 'https://a.example' } as never)).toMatchObject({ website: 'https://a.example' });
    expect(menuRequest({ ...(base as object), website: null } as never)).toBeNull();
  });
});

describe('groupMenu (#111)', () => {
  it('ordnet nach fester Rubrik-Reihenfolge und lässt leere weg', async () => {
    const { groupMenu } = await import('./menus');
    const g = groupMenu([
      { original: 'Bier', german: 'Bier', section: 'Getraenk', price: 4, currency: 'EUR' },
      { original: 'Pasta', german: 'Pasta', section: 'Hauptgericht', price: 12, currency: 'EUR' },
    ]);
    expect(g.map((x) => x.label)).toEqual(['Hauptgerichte', 'Getränke']);
    expect(groupMenu(undefined)).toEqual([]);
  });
});
