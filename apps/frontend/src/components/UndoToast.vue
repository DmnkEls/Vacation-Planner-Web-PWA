<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue';
import { flushPendingDelete, undoPendingDelete, undoToast } from '../lib/undoDelete';

// Beim Verlassen oder Schließen der App wartet nichts mehr: das ausstehende Löschen geht sofort raus.
const onHide = () => { if (document.visibilityState === 'hidden') void flushPendingDelete(); };
onMounted(() => {
  document.addEventListener('visibilitychange', onHide);
  window.addEventListener('pagehide', onHide);
});
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', onHide);
  window.removeEventListener('pagehide', onHide);
});
</script>

<template>
  <Transition name="toast">
    <div
      v-if="undoToast" role="status"
      class="fixed inset-x-3 z-40 mx-auto flex max-w-md items-center justify-between gap-3 rounded-xl bg-ink px-4 py-3 text-[0.9375rem] text-canvas"
      style="bottom: calc(49px + 0.75rem + var(--safe-bottom))"
    >
      <span class="line-clamp-3 min-w-0 break-words">{{ undoToast.label }}</span>
      <button v-if="!undoToast.failed" type="button" class="shrink-0 font-semibold underline" @click="undoPendingDelete">Rückgängig</button>
    </div>
  </Transition>
</template>

<style scoped>
.toast-enter-active, .toast-leave-active { transition: opacity 0.2s, transform 0.2s; }
.toast-enter-from, .toast-leave-to { opacity: 0; transform: translateY(8px); }
</style>
