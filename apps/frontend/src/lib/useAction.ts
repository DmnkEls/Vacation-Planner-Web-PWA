import { ref } from 'vue';

/** Einheitliches Muster für Aktionen: Ladezustand, Fehlertext, Doppelklick-Schutz. */
export function useAction() {
  const pending = ref(false);
  const error = ref<string | null>(null);

  async function run<T>(fn: () => Promise<T>): Promise<T | undefined> {
    if (pending.value) return undefined;
    pending.value = true;
    error.value = null;
    try {
      return await fn();
    } catch (e) {
      error.value = (e as Error).message;
      return undefined;
    } finally {
      pending.value = false;
    }
  }

  return { pending, error, run };
}
