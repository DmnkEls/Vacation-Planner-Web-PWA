import { defineStore } from 'pinia';
import { ref } from 'vue';
import { api, type MeDto } from '../api/client';

/** Der angemeldete Nutzer (Backend spiegelt dabei seinen Anzeigenamen für Teilnehmerlisten). */
export const useMeStore = defineStore('me', () => {
  const me = ref<MeDto | null>(null);

  async function load() {
    try {
      me.value = await api.me();
    } catch {
      me.value = null;
    }
  }

  return { me, load };
});
