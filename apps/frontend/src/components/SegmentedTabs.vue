<script setup lang="ts" generic="T extends string">
import { onMounted, ref, watch } from 'vue';

/**
 * Reiter für gleichrangige Ansichten einer Seite. Der Inhalt darunter trägt `role="tabpanel"`, die Id `<prefix>-panel` und
 * `aria-labelledby="<prefix>-tab-<id>"`. Pfeiltasten, Pos1 und Ende wechseln, Tab springt weiter in den Inhalt.
 * `scroll` ist für viele Reiter (Tagesleiste): Der Streifen lässt sich seitlich wischen, der gewählte Reiter steht in der Mitte.
 * `hint` ergänzt die Beschriftung nur für Vorleseprogramme, `marked` setzt einen Punkt darunter.
 */
const props = defineProps<{
  tabs: readonly { id: T; label: string; hint?: string; marked?: boolean }[]; label: string; prefix: string; scroll?: boolean;
}>();
const model = defineModel<T>({ required: true });
const list = ref<HTMLElement | null>(null);

function center(behavior: ScrollBehavior) {
  const tab = list.value?.querySelector<HTMLElement>('[aria-selected="true"]');
  if (!props.scroll || !list.value || !tab) return;
  list.value.scrollTo?.({ left: tab.offsetLeft - (list.value.clientWidth - tab.offsetWidth) / 2, behavior });
}
onMounted(() => center('instant'));
watch(model, () => center(matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth'), { flush: 'post' });

function onKey(e: KeyboardEvent) {
  const at = props.tabs.findIndex((t) => t.id === model.value);
  const last = props.tabs.length - 1;
  const to = { ArrowRight: at === last ? 0 : at + 1, ArrowLeft: at === 0 ? last : at - 1, Home: 0, End: last }[e.key];
  if (to === undefined) return;
  e.preventDefault();
  model.value = props.tabs[to].id;
  list.value?.querySelectorAll('button')[to].focus({ preventScroll: props.scroll });
}
</script>

<template>
  <div ref="list" class="seg" :class="{ 'seg-scroll': scroll }" role="tablist" :aria-label="label" @keydown="onKey">
    <button
      v-for="t in tabs" :id="`${prefix}-tab-${t.id}`" :key="t.id" type="button" role="tab" :class="{ 'seg-marked': t.marked }"
      :aria-selected="t.id === model" :aria-controls="`${prefix}-panel`" :tabindex="t.id === model ? 0 : -1" @click="model = t.id"
    >{{ t.label }}<span v-if="t.hint" class="sr-only">{{ t.hint }}</span></button>
  </div>
</template>
