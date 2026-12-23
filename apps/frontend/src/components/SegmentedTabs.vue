<script setup lang="ts" generic="T extends string">
import { ref } from 'vue';

/**
 * Reiter für gleichrangige Ansichten einer Seite. Der Inhalt darunter trägt `role="tabpanel"`, die Id `<prefix>-panel` und
 * `aria-labelledby="<prefix>-tab-<id>"`. Pfeiltasten, Pos1 und Ende wechseln, Tab springt weiter in den Inhalt.
 */
const props = defineProps<{ tabs: readonly { id: T; label: string }[]; label: string; prefix: string }>();
const model = defineModel<T>({ required: true });
const list = ref<HTMLElement | null>(null);

function onKey(e: KeyboardEvent) {
  const at = props.tabs.findIndex((t) => t.id === model.value);
  const last = props.tabs.length - 1;
  const to = { ArrowRight: at === last ? 0 : at + 1, ArrowLeft: at === 0 ? last : at - 1, Home: 0, End: last }[e.key];
  if (to === undefined) return;
  e.preventDefault();
  model.value = props.tabs[to].id;
  list.value?.querySelectorAll('button')[to].focus();
}
</script>

<template>
  <div ref="list" class="seg" role="tablist" :aria-label="label" @keydown="onKey">
    <button
      v-for="t in tabs" :id="`${prefix}-tab-${t.id}`" :key="t.id" type="button" role="tab"
      :aria-selected="t.id === model" :aria-controls="`${prefix}-panel`" :tabindex="t.id === model ? 0 : -1" @click="model = t.id"
    >{{ t.label }}</button>
  </div>
</template>
