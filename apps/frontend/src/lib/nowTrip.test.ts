import { describe, expect, it } from 'vitest';
import { activeTrip, nextTrip } from './nowTrip';
import type { TripDto } from '../api/client';

const t = (id: string, startDate: string, endDate: string, status: TripDto['status'] = 'BOOKED'): TripDto =>
  ({ id, title: id, startDate, endDate, status, currency: 'EUR', organizerId: 'u' }) as TripDto;

describe('Jetzt-Tab: laufende und nächste Reise', () => {
  const trips = [t('alt', '2026-11-01', '2026-11-05'), t('kreuz', '2026-12-13', '2026-12-20'), t('spaeter', '2027-03-01', '2027-03-08'), t('idee', '2026-12-15', '2026-12-16', 'IDEA')];

  it('findet die Reise, die heute läuft', () => {
    expect(activeTrip(trips, '2026-12-17')?.id).toBe('kreuz');
  });
  it('ohne laufende Reise ist die nächste die früheste künftige', () => {
    expect(activeTrip(trips, '2026-12-21')).toBeNull();
    expect(nextTrip(trips, '2026-12-21')?.id).toBe('spaeter');
  });
  it('Archivierte und Ideen zählen nicht', () => {
    expect(activeTrip([t('x', '2026-12-15', '2026-12-16', 'ARCHIVED')], '2026-12-15')).toBeNull();
    expect(activeTrip(trips, '2026-12-15')?.id).toBe('kreuz');
    const idea = [t('idee', '2026-12-15', '2026-12-16', 'IDEA')];
    expect(activeTrip(idea, '2026-12-15')).toBeNull();
    expect(nextTrip(idea, '2026-12-01')).toBeNull();
  });
});
