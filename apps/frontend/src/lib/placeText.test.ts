import { describe, expect, it } from 'vitest';
import { describeRestaurant } from './placeText';

describe('Kurzbeschreibung Restaurant', () => {
  it('nennt Art, Küche, Entfernung und Öffnungsstand', () => {
    expect(describeRestaurant({ kindLabel: 'Restaurant', cuisineLabel: 'Italienisch', distanceM: 350, openNow: true }))
      .toBe('Restaurant mit Italienisch, 350 m von der Unterkunft. Jetzt geöffnet.');
  });
  it('lässt Küche und Öffnungsstand weg, wenn sie fehlen', () => {
    expect(describeRestaurant({ kindLabel: 'Café', cuisineLabel: null, distanceM: 1200, openNow: null }))
      .toBe('Café, 1,2 km von der Unterkunft.');
  });
});
