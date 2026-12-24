<script setup lang="ts">
// „Als Nächstes“ auf der Reise-Übersicht: höchstens drei Schritte, der Rest auf Tipp. Was gerade gelesen wird oder nicht
// lesbar war, steht immer darüber.
import { computed, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { importTitle } from '../lib/bookingImports';
import type { NextStep } from '../lib/nextSteps';
import type { BookingImports } from '../lib/useBookingImports';
import RouteLoader from './RouteLoader.vue';
import RowChevron from './RowChevron.vue';

/** `shown`: so viele Schritte ohne „Alle anzeigen“. */
const props = withDefaults(defineProps<{ steps: NextStep[]; imports: BookingImports; canEdit: boolean; paying: boolean; shown?: number }>(), { shown: 3 });
const emit = defineEmits<{ pay: [paymentId: string] }>();

const all = ref(false);
const visible = computed(() => (all.value ? props.steps : props.steps.slice(0, props.shown)));
/** Zeilen mit eigenem Knopf; alle anderen sind als Ganzes antippbar. */
const hasButton = (s: NextStep) => props.canEdit && (s.kind === 'pay' || s.kind === 'confirm');
</script>

<template>
  <section v-if="steps.length || imports.reading.length || imports.failed.length" aria-label="Als Nächstes">
    <div class="flex items-baseline justify-between gap-3">
      <h2 class="section-label">Als Nächstes</h2>
      <button v-if="steps.length > shown" type="button" class="btn-plain -mb-1 mr-2 shrink-0 !text-[0.9375rem] font-semibold" :aria-expanded="all" @click="all = !all">
        {{ all ? 'Weniger anzeigen' : 'Alle anzeigen' }}
      </button>
    </div>
    <ul class="group" aria-live="polite">
      <li v-for="i in imports.reading" :key="i.id" class="row">
        <RouteLoader size="sm" :label="`${importTitle(i)} wird ausgewertet. Das kann einige Minuten dauern. Du bekommst eine Nachricht, sobald es fertig ist.`" />
      </li>
      <li v-for="i in imports.failed" :key="i.id" class="row">
        <div class="min-w-0 flex-1">
          <p class="break-words">{{ importTitle(i) }}</p>
          <p class="row-sub">{{ i.message || 'Daraus ließ sich nichts eintragen.' }} Bitte von Hand ergänzen.</p>
        </div>
        <button type="button" class="btn-plain shrink-0" @click="imports.dismiss(i.id)">Ausblenden</button>
      </li>
      <li v-for="s in visible" :key="s.key" class="flex items-center">
        <RouterLink :to="s.to" class="row min-w-0 flex-1 active:bg-fill">
          <span class="min-w-0 flex-1">
            <span class="block break-words">{{ s.title }}</span>
            <span class="row-sub block" :class="{ '!text-danger': s.late }">{{ s.sub }}</span>
          </span>
          <span v-if="s.kind === 'check'" class="shrink-0 font-semibold text-accent">Prüfen</span>
          <RowChevron v-else-if="!hasButton(s)" />
        </RouterLink>
        <button v-if="canEdit && s.kind === 'pay'" type="button" class="btn-plain mr-2 shrink-0 font-semibold" :disabled="paying" @click="emit('pay', s.payment.paymentId)">
          Bezahlt<span class="sr-only">: {{ s.title }}</span>
        </button>
        <button v-else-if="canEdit && s.kind === 'confirm'" type="button" class="btn-plain mr-2 shrink-0 font-semibold" :disabled="imports.confirming" @click="imports.confirm(s.review)">
          Bestätigen<span class="sr-only">: {{ s.title }}</span>
        </button>
      </li>
    </ul>
    <p v-if="imports.confirmError" role="alert" class="error-text">{{ imports.confirmError }}</p>
  </section>
</template>
