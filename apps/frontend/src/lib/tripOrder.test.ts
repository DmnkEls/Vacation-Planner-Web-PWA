import { describe, expect, it } from 'vitest';
import { sortTrips } from './tripOrder';

const t = (name: string, startDate: string | null, endDate: string | null) => ({ name, startDate, endDate });

describe('Reihenfolge der Reisen', () => {
  it('zeigt anstehende Reisen vor vergangenen, vergangene neueste zuerst', () => {
    const list = [
      t('alt', '2026-03-01', '2026-03-10'),
      t('zukunft', '2027-01-05', '2027-01-12'),
      t('laufend', '2026-12-10', '2026-12-20'),
      t('juengst-vergangen', '2026-11-01', '2026-11-05'),
    ];
    expect(sortTrips(list, '2026-12-14').map((x) => x.name)).toEqual(['laufend', 'zukunft', 'juengst-vergangen', 'alt']);
  });

  it('setzt Reisen ohne Datum ans Ende', () => {
    const list = [t('ohne', null, null), t('bald', '2027-02-01', '2027-02-03')];
    expect(sortTrips(list, '2026-12-14').map((x) => x.name)).toEqual(['bald', 'ohne']);
  });
});
