// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, type AccommodationOptionDto, type ClimateDto } from '../api/client';
import { packingClimate } from './packingPrefetch';

const trip = { id: 't1', startDate: '2027-02-01', endDate: '2027-02-08', latitude: 27.96, longitude: -15.6 };
const coast = {
  id: 'a1', status: 'BOOKED', placeName: 'Küstenort', latitude: 27.76, longitude: -15.59,
  stay: { checkInDate: '2027-02-01', checkOutDate: '2027-02-08' },
} as unknown as AccommodationOptionDto;
const climate = { avgMaxC: 21, avgMinC: 14 } as ClimateDto;

afterEach(() => vi.restoreAllMocks());

describe('packingClimate', () => {
  it('fragt das Klima an der Unterkunft ab, nicht in der Inselmitte', async () => {
    vi.spyOn(api, 'listAccommodation').mockResolvedValue([coast]);
    const ask = vi.spyOn(api, 'climate').mockResolvedValue(climate);
    expect(await packingClimate(trip)).toEqual(climate);
    expect(ask).toHaveBeenCalledWith(27.76, -15.59, '2027-02-01', '2027-02-08');
  });

  it('nimmt ohne Unterkunft das Reiseziel und kommt mit Ausfällen zurecht', async () => {
    vi.spyOn(api, 'listAccommodation').mockRejectedValue(new Error('offline'));
    const ask = vi.spyOn(api, 'climate').mockRejectedValue(new Error('offline'));
    expect(await packingClimate(trip)).toBeNull();
    expect(ask).toHaveBeenCalledWith(27.96, -15.6, '2027-02-01', '2027-02-08');
    expect(await packingClimate({ ...trip, startDate: null as unknown as string })).toBeNull();
  });
});
