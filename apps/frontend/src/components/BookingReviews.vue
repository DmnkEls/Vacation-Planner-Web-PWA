<script setup lang="ts">
// Einträge aus „Buchung importieren“ (#114), die noch „zu prüfen“ sind: kurz ansehen, dann „Passt“. Korrigiert wird
// im jeweiligen Eintrag (Strecken, Unterkunft bzw. Aktivitäten). Ohne offene Einträge zeigt die Komponente nichts.
import { computed, onMounted, ref } from 'vue';
import { api, type BookingReviewDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { SOURCE_HINTS } from '../lib/bookingImports';

const props = defineProps<{ tripId: string; kind?: 'ROUTE' | 'STAY' | 'ACTIVITY'; canEdit: boolean }>();
const all = ref<BookingReviewDto[]>([]);
const act = useAction();

const shown = computed(() => all.value.filter((r) => !props.kind || r.kind === props.kind));
const PAGES: Record<string, string> = { ROUTE: 'routes', STAY: 'accommodation', ACTIVITY: 'activities' };
const target = (r: BookingReviewDto) => `/trips/${props.tripId}/${PAGES[r.kind] ?? ''}`;

async function load() {
  try {
    all.value = await api.bookingReviews(props.tripId);
  } catch {
    all.value = [];
  }
}
onMounted(load);

const confirm = (r: BookingReviewDto) => act.run(async () => {
  await api.confirmBookingReview(props.tripId, r.kind, r.itemId);
  all.value = all.value.filter((x) => x.itemId !== r.itemId);
});
</script>

<template>
  <div v-if="shown.length" class="mb-4">
    <p class="section-label mb-2">{{ shown.length === 1 ? '1 Eintrag zu prüfen' : `${shown.length} Einträge zu prüfen` }}</p>
    <ul class="group" aria-label="Importierte Einträge zu prüfen">
      <li v-for="r in shown" :key="r.itemId" class="row">
        <div class="min-w-0 flex-1">
          <RouterLink v-if="!kind" :to="target(r)" class="font-medium text-accent">{{ r.summary }}</RouterLink>
          <p v-else class="font-medium">{{ r.summary }}</p>
          <p class="row-sub">Importiert. {{ SOURCE_HINTS[r.source] }}</p>
        </div>
        <button v-if="canEdit" type="button" class="btn-plain shrink-0 font-semibold" :disabled="act.pending.value"
                :aria-label="`${r.summary} passt`" @click="confirm(r)">Passt</button>
      </li>
    </ul>
    <p v-if="act.error.value" class="error-text mt-2">{{ act.error.value }}</p>
  </div>
</template>
