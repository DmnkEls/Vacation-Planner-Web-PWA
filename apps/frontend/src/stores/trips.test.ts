// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { api, type TripDto } from '../api/client';
import { useTripsStore } from './trips';

const trip = (id: string): TripDto => ({ id, title: `Reise ${id}`, status: 'IDEA', currency: 'EUR', organizerId: 'u1' });

describe('Reiseliste-Store', () => {
  beforeEach(() => setActivePinia(createPinia()));
  afterEach(() => vi.restoreAllMocks());

  it('lädt die Reisen und setzt den Ladezustand zurück', async () => {
    vi.spyOn(api, 'listTrips').mockResolvedValue([trip('a'), trip('b')]);
    const store = useTripsStore();
    const pending = store.load();
    expect(store.loading).toBe(true);
    await pending;
    expect(store.trips.map((t) => t.id)).toEqual(['a', 'b']);
    expect(store.loading).toBe(false);
    expect(store.error).toBeNull();
  });

  it('zeigt den Fehler und behält die bisherige Liste', async () => {
    vi.spyOn(api, 'listTrips').mockResolvedValueOnce([trip('a')]).mockRejectedValueOnce(new Error('Server nicht erreichbar'));
    const store = useTripsStore();
    await store.load();
    await store.load();
    expect(store.error).toBe('Server nicht erreichbar');
    expect(store.trips.map((t) => t.id)).toEqual(['a']);
    expect(store.loading).toBe(false);
  });

  it('eine neue Reise steht oben', async () => {
    vi.spyOn(api, 'listTrips').mockResolvedValue([trip('a')]);
    vi.spyOn(api, 'createTrip').mockResolvedValue(trip('neu'));
    const store = useTripsStore();
    await store.load();
    const created = await store.create({ title: 'Neu' } as Parameters<typeof api.createTrip>[0]);
    expect(created.id).toBe('neu');
    expect(store.trips.map((t) => t.id)).toEqual(['neu', 'a']);
  });

  it('löschen entfernt die Reise erst nach Erfolg', async () => {
    vi.spyOn(api, 'listTrips').mockResolvedValue([trip('a'), trip('b')]);
    const del = vi.spyOn(api, 'deleteTrip').mockRejectedValueOnce(new Error('Keine Berechtigung')).mockResolvedValue(undefined);
    const store = useTripsStore();
    await store.load();

    await expect(store.remove('a')).rejects.toThrow('Keine Berechtigung');
    expect(store.trips.map((t) => t.id)).toEqual(['a', 'b']);

    await store.remove('a');
    expect(del).toHaveBeenCalledWith('a');
    expect(store.trips.map((t) => t.id)).toEqual(['b']);
  });
});
