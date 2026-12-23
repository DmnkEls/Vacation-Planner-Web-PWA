import { describe, expect, it } from 'vitest';
import { trip } from '../test/fixtures';
import { groupTrips, sortTrips } from './tripOrder';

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

describe('Gliederung der Reisenliste', () => {
  const list = [
    trip({ id: 'idee', status: 'IDEA', startDate: '2027-01-04', endDate: '2027-01-06' }),
    trip({ id: 'portugal' }),
    trip({ id: 'island', startDate: '2027-05-22', endDate: '2027-05-30' }),
    trip({ id: 'alt', status: 'ARCHIVED', startDate: '2025-01-02', endDate: '2025-01-08' }),
    trip({ id: 'vorbei', status: 'BOOKED', startDate: '2026-11-01', endDate: '2026-11-08' }),
    trip({ id: 'alte-idee', status: 'IDEA', startDate: '2026-05-01', endDate: '2026-05-08' }),
    trip({ id: 'ohne-datum', startDate: undefined, endDate: undefined }),
  ];
  const ids = (today: string, trips = list) => {
    const { main, planned, ideas, past, running } = groupTrips(trips, today);
    return { main: main?.id ?? null, running, planned: planned.map((t) => t.id), ideas: ideas.map((t) => t.id), past: past.map((t) => t.id) };
  };

  it('stellt die nächste feste Reise nach vorn und zeigt jede Reise genau einmal', () => {
    const g = ids('2026-12-23');
    expect(g).toEqual({ main: 'portugal', running: false, planned: ['island', 'ohne-datum'], ideas: ['idee', 'alte-idee'], past: ['vorbei', 'alt'] });
    expect([g.main, ...g.planned, ...g.ideas, ...g.past].sort()).toEqual(list.map((t) => t.id).sort());
  });

  it('zieht eine laufende Reise vor, auch am letzten Tag', () => {
    expect(ids('2027-03-11')).toMatchObject({ main: 'portugal', running: true });
    expect(ids('2027-03-12')).toMatchObject({ main: 'island', running: false, past: ['portugal', 'vorbei', 'alt'] });
  });

  it('kommt ohne feste Reise aus', () => {
    expect(ids('2026-12-23', [list[0]])).toEqual({ main: null, running: false, planned: [], ideas: ['idee'], past: [] });
  });
});
