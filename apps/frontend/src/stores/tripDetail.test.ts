// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { api, type ParticipantDto, type TripDto } from '../api/client';
import { useMeStore } from './me';
import { useTripDetailStore } from './tripDetail';

const trip = (id: string): TripDto => ({ id, title: `Reise ${id}`, status: 'IDEA', currency: 'EUR', organizerId: 'u1' });
const part = (tripId: string, userId: string, role: ParticipantDto['role'], displayName: string): ParticipantDto =>
  ({ tripId, userId, role, displayName });

/** Ein Versprechen, das der Test selbst auflöst – so lässt sich die Reihenfolge von Antworten steuern. */
function deferred<T>() {
  let resolve!: (v: T) => void;
  let reject!: (e: unknown) => void;
  const promise = new Promise<T>((res, rej) => { resolve = res; reject = rej; });
  return { promise, resolve, reject };
}

describe('Reise-Detail-Store', () => {
  beforeEach(() => setActivePinia(createPinia()));
  afterEach(() => vi.restoreAllMocks());

  it('lädt Reise und Teilnehmer und leitet die Rolle ab', async () => {
    vi.spyOn(api, 'getTrip').mockResolvedValue(trip('a'));
    vi.spyOn(api, 'listParticipants').mockResolvedValue([part('a', 'u2', 'EDITOR', 'Ben'), part('a', 'u1', 'OWNER', 'Ich')]);
    useMeStore().me = { userId: 'u1', displayName: 'Ich' };
    const store = useTripDetailStore();

    await store.load('a');

    expect(store.trip?.id).toBe('a');
    expect(store.myRole).toBe('OWNER');
    expect(store.isOwner).toBe(true);
    expect(store.canEdit).toBe(true);
    expect(store.nameOf('u1')).toBe('Du');
    expect(store.nameOf('u2')).toBe('Ben');
    expect(store.nameOf('fremd')).toBe('Unbekannt');
    expect(store.loading).toBe(false);
  });

  it('Betrachter dürfen nicht bearbeiten, Fremde haben keine Rolle', async () => {
    vi.spyOn(api, 'getTrip').mockResolvedValue(trip('a'));
    vi.spyOn(api, 'listParticipants').mockResolvedValue([part('a', 'u1', 'VIEWER', 'Ich')]);
    useMeStore().me = { userId: 'u1', displayName: 'Ich' };
    const store = useTripDetailStore();
    await store.load('a');
    expect(store.canEdit).toBe(false);

    useMeStore().me = { userId: 'u9', displayName: 'Fremd' };
    expect(store.myRole).toBeNull();
    expect(store.canEdit).toBe(false);
  });

  it('eine späte Antwort der vorher geöffneten Reise überschreibt die aktuelle nicht', async () => {
    const slowA = deferred<TripDto>();
    vi.spyOn(api, 'getTrip').mockImplementation((id: string) => (id === 'a' ? slowA.promise : Promise.resolve(trip('b'))));
    vi.spyOn(api, 'listParticipants').mockResolvedValue([]);
    const store = useTripDetailStore();

    const first = store.load('a');
    await store.load('b');
    expect(store.trip?.id).toBe('b');

    slowA.resolve(trip('a'));
    await first;
    expect(store.trip?.id).toBe('b');
    expect(store.loading).toBe(false);
  });

  it('ein später Fehler der vorher geöffneten Reise zeigt keine Fehlermeldung', async () => {
    const slowA = deferred<TripDto>();
    vi.spyOn(api, 'getTrip').mockImplementation((id: string) => (id === 'a' ? slowA.promise : Promise.resolve(trip('b'))));
    vi.spyOn(api, 'listParticipants').mockResolvedValue([]);
    const store = useTripDetailStore();

    const first = store.load('a');
    await store.load('b');
    slowA.reject(new Error('Netzwerkfehler'));
    await first;

    expect(store.error).toBeNull();
    expect(store.trip?.id).toBe('b');
  });

  it('meldet einen Fehler und leert die Reise beim Wechsel', async () => {
    vi.spyOn(api, 'getTrip').mockResolvedValueOnce(trip('a')).mockRejectedValueOnce(new Error('Nicht gefunden'));
    vi.spyOn(api, 'listParticipants').mockResolvedValue([]);
    const store = useTripDetailStore();
    await store.load('a');
    await store.load('b');

    expect(store.error).toBe('Nicht gefunden');
    expect(store.trip).toBeNull();
    expect(store.loading).toBe(false);
  });

  it('Teilnehmer neu laden übernimmt keine Liste einer inzwischen gewechselten Reise', async () => {
    vi.spyOn(api, 'getTrip').mockImplementation((id: string) => Promise.resolve(trip(id)));
    const slowList = deferred<ParticipantDto[]>();
    const list = vi.spyOn(api, 'listParticipants').mockResolvedValue([]);
    const store = useTripDetailStore();
    await store.load('a');

    list.mockReturnValueOnce(slowList.promise);
    const reload = store.reloadParticipants();
    list.mockResolvedValue([part('b', 'u3', 'OWNER', 'Clara')]);
    await store.load('b');
    slowList.resolve([part('a', 'u2', 'EDITOR', 'Ben')]);
    await reload;

    expect(store.participants.map((p) => p.userId)).toEqual(['u3']);
  });
});
