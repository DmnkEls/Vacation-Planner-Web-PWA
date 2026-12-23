<script setup lang="ts">
// Plan eines Reisetags: oben, was eine Uhrzeit hat, darunter die Ideen. Ideen sortiert man durch Ziehen am Griff.
import { computed, ref } from 'vue';
import type { ActivityDto } from '../api/client';
import { useDragSort } from '../lib/dragSort';
import ActivityRow from './ActivityRow.vue';

const props = defineProps<{ activities: ActivityDto[]; canEdit: boolean; tripEmpty: boolean }>();
const emit = defineEmits<{ open: [activityId: string]; move: [activity: ActivityDto, to: number]; add: [] }>();

const fixed = computed(() => props.activities.filter((a) => a.startTime != null));
const ideas = computed(() => props.activities.filter((a) => a.startTime == null));
const sortable = computed(() => props.canEdit && ideas.value.length > 1);

const list = ref<HTMLElement | null>(null);
const drag = useDragSort({
  rows: () => [...(list.value?.children ?? [])] as HTMLElement[],
  drop: (from, to) => emit('move', ideas.value[from], to),
  tap: (i) => emit('open', ideas.value[i].id),
});
</script>

<template>
  <template v-if="fixed.length">
    <h2 class="section-label">Fester Plan</h2>
    <ul class="group">
      <li v-for="a in fixed" :key="a.id" class="flex"><ActivityRow :activity="a" @click="emit('open', a.id)" /></li>
    </ul>
  </template>

  <template v-if="ideas.length">
    <h2 class="section-label">Ideen für diesen Tag</h2>
    <ul ref="list" class="group">
      <li
        v-for="(a, i) in ideas" :key="a.id" class="flex bg-surface" :style="drag.style(i)"
        :class="{ 'relative z-10 shadow-lg': drag.from.value === i, 'transition-transform duration-200': drag.from.value !== null && drag.from.value !== i }"
      >
        <ActivityRow :activity="a" @click="emit('open', a.id)" />
        <!-- Nur für Finger und Maus; mit der Tastatur geht es über „Nach oben“ und „Nach unten“ im Eintrag -->
        <span
          v-if="sortable" class="drag-handle" aria-hidden="true"
          @pointerdown.prevent="drag.start($event, i)" @pointermove="drag.move" @pointerup="drag.end" @pointercancel="drag.cancel"
        ><svg width="18" height="12" viewBox="0 0 18 12" fill="none"><path d="M1 1h16M1 6h16M1 11h16" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" /></svg></span>
      </li>
    </ul>
    <p v-if="sortable" class="row-sub mt-2 px-4">Zum Sortieren am Griff ziehen oder die Idee antippen und „Nach oben“ wählen.</p>
  </template>

  <div v-if="!activities.length" class="card mt-4 p-4">
    <p class="font-semibold">{{ tripEmpty ? 'Noch nichts geplant' : 'An diesem Tag ist noch nichts geplant' }}</p>
    <p v-if="tripEmpty" class="mt-1 text-[0.9375rem] text-muted">
      Hier steht je Reisetag, was ihr vorhabt, zum Beispiel Ausflüge, Museen oder Restaurants. Alle Mitreisenden sehen den Plan.
      <template v-if="canEdit">Gebuchte Tickets lädst du in der Übersicht über „+“ hoch.</template>
    </p>
    <button v-if="canEdit" type="button" class="btn btn-primary btn-block mt-4" @click="emit('add')">Aktivität hinzufügen</button>
  </div>
</template>
