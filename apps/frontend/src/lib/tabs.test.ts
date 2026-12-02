import { describe, expect, it } from 'vitest';
import { tabFor } from './tabs';

describe('tabFor', () => {
  it('ordnet Seiten ihrem Tab zu', () => {
    expect(tabFor('/')).toBe('trips');
    expect(tabFor('/trips/t1/costs')).toBe('trips');
    expect(tabFor('/calendar')).toBe('calendar');
    expect(tabFor('/deadlines')).toBe('deadlines');
    expect(tabFor('/leave')).toBe('more');
    expect(tabFor('/packing-templates')).toBe('more');
    expect(tabFor('/more')).toBe('more');
  });

  it('zeigt auf Anmeldung und Einladung keine Leiste', () => {
    expect(tabFor('/login')).toBeNull();
    expect(tabFor('/join/abc')).toBeNull();
  });
});
