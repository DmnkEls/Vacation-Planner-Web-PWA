<script setup lang="ts">
// Auswahlfenster mit einem einzigen Textfeld – Vorlage anlegen, Vorlage oder Eintrag umbenennen (#50).
// Das Feld bekommt beim Öffnen den Fokus; leer zählt nicht als Eingabe.
import { onMounted, ref } from 'vue';
import Sheet from './Sheet.vue';

const props = defineProps<{
  title: string; label: string; confirmLabel: string; initial?: string; maxLength: number;
  placeholder?: string; pending?: boolean; error?: string | null;
}>();
const emit = defineEmits<{ save: [value: string]; close: [] }>();

const value = ref(props.initial ?? '');
const input = ref<HTMLInputElement | null>(null);
onMounted(() => input.value?.focus());
</script>

<template>
  <Sheet :title="title" @close="emit('close')">
    <form class="mt-2 grid gap-4" @submit.prevent="emit('save', value.trim())">
      <label class="block">
        <span class="mb-1 block text-[0.8125rem] font-medium">{{ label }}</span>
        <input ref="input" v-model="value" :maxlength="maxLength" :placeholder="placeholder" class="field" autocomplete="off" />
      </label>
      <p v-if="error" role="alert" class="error-text !mx-0">{{ error }}</p>
      <button type="submit" class="btn btn-primary btn-block" :disabled="pending || !value.trim()">{{ confirmLabel }}</button>
    </form>
  </Sheet>
</template>
