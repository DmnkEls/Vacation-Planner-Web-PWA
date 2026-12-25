import { describe, expect, it } from 'vitest';
import { describeRestaurant } from './placeText';

describe('Kurzbeschreibung Restaurant', () => {
  it('nennt Art, Küche, Entfernung und Öffnungsstand', () => {
    expect(describeRestaurant({ kindLabel: 'Restaurant', cuisineLabel: 'italienisch', distanceM: 350, openNow: true }))
      .toBe('Restaurant mit italienischer Küche, 350 m von der Unterkunft. Jetzt geöffnet.');
  });
  it('beugt mehrere Küchen und lässt Gerichte weg, die schon darüber stehen', () => {
    const text = (cuisineLabel: string) => describeRestaurant({ kindLabel: 'Restaurant', cuisineLabel, distanceM: 350, openNow: false });
    expect(text('portugiesisch, Fisch und Meeresfrüchte')).toBe('Restaurant mit portugiesischer Küche, 350 m von der Unterkunft. Jetzt geschlossen.');
    expect(text('regional, vegan, asiatisch')).toContain('mit regionaler, veganer und asiatischer Küche,');
    expect(text('Steakhaus')).toBe('Restaurant, 350 m von der Unterkunft. Jetzt geschlossen.');
  });
  it('lässt Küche und Öffnungsstand weg, wenn sie fehlen', () => {
    expect(describeRestaurant({ kindLabel: 'Café', cuisineLabel: null, distanceM: 1200, openNow: null }))
      .toBe('Café, 1,2 km von der Unterkunft.');
  });
});
