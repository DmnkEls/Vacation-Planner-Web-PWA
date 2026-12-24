<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { isTopSheet, popSheet, pushSheet } from '../lib/sheetStack';

/**
 * view: reine Ansicht ohne Eingaben – schließt mit „Schließen“ und nie mit Rückfrage.
 * form: enthält ein Formular (FormBody) – „Abbrechen“ steht links, der Titel in der Mitte.
 */
const props = defineProps<{ title: string; view?: boolean; form?: boolean }>();
const emit = defineEmits<{ (e: 'close'): void }>();

// Eingaben gehen nicht versehentlich verloren: Escape, Tippen daneben, Zurück-Taste und „Abbrechen“ fragen nach, sobald
// im Formular etwas geändert wurde. Datumsfelder melden ihre Auswahl als „change“ (DateField, DateRangeField).
const dirty = ref(false);
const asking = ref(false);
function markDirty() {
  if (!props.view && panel.value?.querySelector('form')) dirty.value = true;
}
function onPanelClick(e: MouseEvent) {
  // Umschalter im Formular (Kategorie, Wochentage, Personen) sind Knöpfe und melden keine Eingabe
  if (e.target instanceof Element && e.target.closest('form [aria-pressed]')) markDirty();
}
function requestClose() {
  if (dirty.value) asking.value = true;
  else emit('close');
}
function discard() {
  asking.value = false;
  emit('close');
}

const panel = ref<HTMLElement | null>(null);
let opener: HTMLElement | null = null;

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

// Escape schließt; Tab bleibt im Dialog (aria-modal allein hält den Fokus nicht darin).
const me = Symbol('sheet');

function onKey(e: KeyboardEvent) {
  if (!isTopSheet(me)) return; // gestapelte Dialoge: nur der oberste reagiert
  if (e.key === 'Escape') {
    e.stopPropagation();
    requestClose();
    return;
  }
  if (e.key !== 'Tab' || !panel.value) return;
  const items = [...panel.value.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((el) => el.offsetParent !== null);
  if (!items.length) return;
  const first = items[0];
  const last = items[items.length - 1];
  const active = document.activeElement;
  if (!panel.value.contains(active)) {
    e.preventDefault();
    first.focus();
  } else if (e.shiftKey && active === first) {
    e.preventDefault();
    last.focus();
  } else if (!e.shiftKey && active === last) {
    e.preventDefault();
    first.focus();
  }
}
onMounted(() => {
  pushSheet(me, requestClose);
  opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  window.addEventListener('keydown', onKey);
  // Fokus in den Dialog; die Tastatur öffnet sich nur, wenn ein Feld mit data-autofocus (das erste zu füllende) da ist
  void nextTick(() => {
    const first = panel.value?.querySelector<HTMLElement>('[data-autofocus]');
    (first ?? panel.value)?.focus({ preventScroll: true });
  });
});
onBeforeUnmount(() => {
  popSheet(me);
  window.removeEventListener('keydown', onKey);
  opener?.focus?.({ preventScroll: true });
});
</script>

<template>
  <Teleport to="body">
    <div class="fixed inset-0 z-50 flex items-end justify-center sm:items-center" role="dialog" aria-modal="true" :aria-label="title">
      <div class="absolute inset-0 bg-black/40" @click="requestClose"></div>
      <div ref="panel" tabindex="-1" @input="markDirty" @change="markDirty" @click="onPanelClick" class="sheet relative outline-none max-h-[92%] w-full overflow-y-auto rounded-t-[20px] bg-canvas px-4 pt-3 sm:max-w-md sm:rounded-[20px]">
        <!-- Die rechte Spalte hält den Titel in der Mitte; auf schmalen Geräten gibt sie ihren Platz ab. -->
        <div v-if="form" class="mb-3 grid grid-cols-[minmax(max-content,1fr)_auto_minmax(0,1fr)] items-center gap-x-2">
          <button class="btn-plain -ml-2 justify-self-start" type="button" @click="requestClose">Abbrechen</button>
          <h2 class="text-center text-[1.0625rem] font-semibold">{{ title }}</h2>
        </div>
        <div v-else class="mb-2 flex items-center justify-between">
          <h2 class="min-w-0 text-[1.25rem] font-bold tracking-tight [overflow-wrap:anywhere]">{{ title }}</h2>
          <button class="btn-plain shrink-0" type="button" @click="requestClose">{{ view ? 'Schließen' : 'Abbrechen' }}</button>
        </div>
        <div class="sheet-body"><slot /></div>
      </div>
    </div>
    <!-- Der Baustein ruft sich hier selbst auf; ohne Formular darin fragt die Rückfrage nicht noch einmal nach. -->
    <Sheet v-if="asking" title="Eingaben verwerfen?" @close="asking = false">
      <p class="mt-1 text-[0.9375rem] text-muted">Was du hier geändert hast, ist noch nicht gespeichert.</p>
      <div class="mt-5 grid gap-2">
        <button type="button" class="btn btn-primary btn-block" @click="asking = false">Weiter bearbeiten</button>
        <button type="button" class="btn btn-danger btn-block" @click="discard">Verwerfen</button>
      </div>
    </Sheet>
  </Teleport>
</template>

<style scoped>
.sheet {
  animation: sheet-in 0.28s cubic-bezier(0.22, 1, 0.36, 1);
}
@keyframes sheet-in {
  from { transform: translateY(24px); opacity: 0; }
  to { transform: none; opacity: 1; }
}
</style>
