<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue';

defineProps<{ title: string }>();
const emit = defineEmits<{ (e: 'close'): void }>();

function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape') emit('close');
}
onMounted(() => window.addEventListener('keydown', onKey));
onBeforeUnmount(() => window.removeEventListener('keydown', onKey));
</script>

<template>
  <Teleport to="body">
    <div class="fixed inset-0 z-50 flex items-end justify-center sm:items-center" role="dialog" aria-modal="true" :aria-label="title">
      <div class="absolute inset-0 bg-black/40" @click="emit('close')"></div>
      <div class="sheet relative max-h-[92dvh] w-full overflow-y-auto rounded-t-[20px] bg-canvas px-4 pb-[calc(1.5rem+var(--safe-bottom))] pt-3 sm:max-w-md sm:rounded-[20px]">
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
