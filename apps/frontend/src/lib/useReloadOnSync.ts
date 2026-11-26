import { onBeforeUnmount, onMounted } from 'vue';

/** Ruft `fn` auf, wenn die Synchronisation Änderungen übernommen hat (Platzhalter → echte Daten). */
export function useReloadOnSync(fn: () => void) {
  onMounted(() => window.addEventListener('vp-synced', fn));
  onBeforeUnmount(() => window.removeEventListener('vp-synced', fn));
}
