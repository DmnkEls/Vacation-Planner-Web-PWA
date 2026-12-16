import { describe, expect, it } from 'vitest';
import { shopQuery } from './restaurants';

describe('shopQuery', () => {
  it('fragt die Läden-Route mit Punkt und Umkreis ab', () => {
    const q = shopQuery(38.7, -9.1, 1000, false);
    expect(q.startsWith('/api/v1/restaurants/shops?')).toBe(true);
    expect(q).toContain('radius=1000');
    expect(q).not.toContain('open=');
  });

  it('setzt open=true nur, wenn nur Geöffnete gewünscht sind', () => {
    expect(shopQuery(38.7, -9.1, 500, true)).toContain('open=true');
  });
});
