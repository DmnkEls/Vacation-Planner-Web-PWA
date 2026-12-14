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

  async function load(id: string) {
    if (trip.value?.id !== id) {
      trip.value = null;
      participants.value = [];
    }
    loading.value = true;
    error.value = null;
    try {
      const [t, p] = await Promise.all([api.getTrip(id), api.listParticipants(id)]);
      trip.value = t;
      participants.value = sortParticipants(p);
    } catch (e) {
      error.value = (e as Error).message;
    } finally {
      loading.value = false;
    }
  }

  async function reloadParticipants() {
    if (trip.value) participants.value = sortParticipants(await api.listParticipants(trip.value.id));
  }

  return { trip, participants, loading, error, myRole, isOwner, canEdit, nameOf, load, reloadParticipants };
});
