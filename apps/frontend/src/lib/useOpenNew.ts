import { onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';

/**
 * Öffnet das leere Formular, wenn die Seite über „+“ auf der Reise-Übersicht kam (`?neu=1`). Der Zusatz verschwindet
 * vorher aus der Adresse, damit „Zurück“ und Neuladen das Formular nicht noch einmal öffnen.
 */
export function useOpenNew(open: () => void) {
  const route = useRoute();
  const router = useRouter();
  onMounted(async () => {
    if (route.query.neu === undefined) return;
    const { neu: _neu, ...query } = route.query;
    await router.replace({ query });
    open();
  });
}
