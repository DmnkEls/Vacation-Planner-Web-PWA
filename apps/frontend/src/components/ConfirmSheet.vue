<script setup lang="ts">
import Sheet from './Sheet.vue';

defineProps<{ title: string; message: string; confirmLabel: string; pending?: boolean; error?: string | null }>();
const emit = defineEmits<{ (e: 'confirm'): void; (e: 'close'): void }>();
</script>

<template>
  <Sheet :title="title" @close="emit('close')">
    <p class="mt-1 text-[0.9375rem] text-muted">{{ message }}</p>
    <p v-if="error" class="error-text !mx-0">{{ error }}</p>
    <div class="mt-5 grid gap-2">
      <button class="btn btn-danger btn-block" :disabled="pending" @click="emit('confirm')">{{ confirmLabel }}</button>
      <button class="btn btn-tinted btn-block" @click="emit('close')">Abbrechen</button>
    </div>
  </Sheet>
</template>
