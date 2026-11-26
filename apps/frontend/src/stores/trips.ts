import { defineStore } from 'pinia';
import { ref } from 'vue';
import { api, type TripDto, type TripInput } from '../api/client';

export const useTripsStore = defineStore('trips', () => {
  const trips = ref<TripDto[]>([]);
  const loading = ref(false);
  const error = ref<string | null>(null);

  async function load() {
    loading.value = true;
    error.value = null;
    try {
      trips.value = await api.listTrips();
    } catch (e) {
      error.value = (e as Error).message;
    } finally {
      loading.value = false;
    }
  }

  async function create(input: TripInput) {
    const created = await api.createTrip(input);
    trips.value = [created, ...trips.value];
    return created;
  }

  async function remove(id: string) {
    await api.deleteTrip(id);
    trips.value = trips.value.filter((t) => t.id !== id);
  }

  return { trips, loading, error, load, create, remove };
});
