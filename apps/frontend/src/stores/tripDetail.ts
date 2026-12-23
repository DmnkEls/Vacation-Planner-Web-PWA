import { sortParticipants } from '../lib/listOrder';
import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, type ParticipantDto, type Role, type TripDto } from '../api/client';
import { useMeStore } from './me';

/** Der gerade geöffnete Trip samt Teilnehmern; leitet daraus Rolle und Berechtigungen ab. */
export const useTripDetailStore = defineStore('tripDetail', () => {
  const trip = ref<TripDto | null>(null);
  const participants = ref<ParticipantDto[]>([]);
  const loading = ref(false);
  const error = ref<string | null>(null);

  const myRole = computed<Role | null>(() => {
    const id = useMeStore().me?.userId;
    return participants.value.find((p) => p.userId === id)?.role ?? null;
  });
  const isOwner = computed(() => myRole.value === 'OWNER');
  const canEdit = computed(() => myRole.value === 'OWNER' || myRole.value === 'EDITOR');

  function nameOf(userId: string): string {
    if (userId === useMeStore().me?.userId) return 'Du';
    return participants.value.find((p) => p.userId === userId)?.displayName ?? 'Unbekannt';
  }
  /** Nach „von“: „von dir“, „von Ben Roth“. */
  function dativeOf(userId: string): string {
    return userId === useMeStore().me?.userId ? 'dir' : nameOf(userId);
  }

  /** Laufende Nummer der Ladeanfragen: Wer schnell von Reise A zu B wechselt, soll nicht die spätere Antwort von A sehen. */
  let latest = 0;

  async function load(id: string) {
    const ticket = ++latest;
    if (trip.value?.id !== id) {
      trip.value = null;
      participants.value = [];
    }
    loading.value = true;
    error.value = null;
    try {
      const [t, p] = await Promise.all([api.getTrip(id), api.listParticipants(id)]);
      if (ticket !== latest) return;
      trip.value = t;
      participants.value = sortParticipants(p);
    } catch (e) {
      if (ticket === latest) error.value = (e as Error).message;
    } finally {
      if (ticket === latest) loading.value = false;
    }
  }

  async function reloadParticipants() {
    const id = trip.value?.id;
    if (!id) return;
    const list = await api.listParticipants(id);
    if (trip.value?.id === id) participants.value = sortParticipants(list);
  }

  return { trip, participants, loading, error, myRole, isOwner, canEdit, nameOf, dativeOf, load, reloadParticipants };
});
