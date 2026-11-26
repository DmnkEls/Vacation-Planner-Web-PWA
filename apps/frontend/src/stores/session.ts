import { defineStore } from 'pinia';
import { ref } from 'vue';

/** Merkt, ob die Sitzung abgelaufen ist; App.vue zeigt dann ein Sheet „Erneut anmelden". */
export const useSessionStore = defineStore('session', () => {
  const expired = ref(false);
  return { expired };
});
