<script setup lang="ts">
import Sheet from './Sheet.vue';

/** variant: 'danger' (Voreinstellung) für unwiderrufliche Schritte, 'primary' für gewöhnliche Rückfragen. */
defineProps<{
  title: string; message: string; confirmLabel: string; pending?: boolean; error?: string | null;
  variant?: 'danger' | 'primary';
}>();
const emit = defineEmits<{ (e: 'confirm'): void; (e: 'close'): void }>();
</script>

<template>
  <Sheet :title="title" @close="emit('close')">
    <p class="mt-1 text-[0.9375rem] text-muted">{{ message }}</p>
    <p v-if="error" role="alert" class="error-text !mx-0">{{ error }}</p>
    <div class="mt-5 grid gap-2">
      <button class="btn btn-block" :class="variant === 'primary' ? 'btn-primary' : 'btn-danger'" :disabled="pending" @click="emit('confirm')">{{ confirmLabel }}</button>
      <button class="btn btn-tinted btn-block" @click="emit('close')">Abbrechen</button>
    </div>
  </Sheet>
</template>
