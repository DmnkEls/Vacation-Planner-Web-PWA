<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { isTopSheet, popSheet, pushSheet } from '../lib/sheetStack';

defineProps<{ title: string }>();
const emit = defineEmits<{ (e: 'close'): void }>();

const panel = ref<HTMLElement | null>(null);
let opener: HTMLElement | null = null;

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

// Escape schließt; Tab bleibt im Dialog (aria-modal allein hält den Fokus nicht darin).
const me = Symbol('sheet');

function onKey(e: KeyboardEvent) {
  if (!isTopSheet(me)) return; // gestapelte Dialoge: nur der oberste reagiert
  if (e.key === 'Escape') {
    e.stopPropagation();
    emit('close');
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
  pushSheet(me);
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
      <div class="absolute inset-0 bg-black/40" @click="emit('close')"></div>
      <div ref="panel" tabindex="-1" class="sheet relative outline-none max-h-[92dvh] w-full overflow-y-auto rounded-t-[20px] bg-canvas px-4 pb-[calc(1.5rem+var(--safe-bottom))] pt-3 sm:max-w-md sm:rounded-[20px]">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[1.25rem] font-bold tracking-tight">{{ title }}</h2>
          <button class="btn-plain" type="button" @click="emit('close')">Abbrechen</button>
        </div>
        <slot />
      </div>
    </div>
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
