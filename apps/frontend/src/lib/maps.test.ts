import { describe, expect, it } from 'vitest';
import { googleMapsPlaceUrl } from './maps';

describe('Google-Maps-Link', () => {
  it('sucht nach Name und Koordinaten', () => {
    const url = googleMapsPlaceUrl('一蘭 浅草', 35.71, 139.7967);
    expect(url.startsWith('https://www.google.com/maps/search/?api=1&query=')).toBe(true);
    expect(new URL(url).searchParams.get('query')).toBe('一蘭 浅草 35.710000,139.796700');
  });
});
