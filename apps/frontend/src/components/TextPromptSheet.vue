<script setup lang="ts">
// Auswahlfenster mit einem einzigen Textfeld – Vorlage anlegen, Vorlage oder Eintrag umbenennen (#50).
// Das Feld bekommt beim Öffnen den Fokus; leer zählt nicht als Eingabe.
import { onMounted, ref } from 'vue';
import Sheet from './Sheet.vue';
import FormBody from './FormBody.vue';
import FormField from './FormField.vue';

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
  <Sheet form :title="title" @close="emit('close')">
    <FormBody :submit-label="confirmLabel" :error="error" :pending="pending" :disabled="!value.trim()" @submit="emit('save', value.trim())">
      <FormField v-slot="{ attrs }" name="text" :label="label">
        <input v-bind="attrs" ref="input" v-model="value" :maxlength="maxLength" :placeholder="placeholder" class="field" autocomplete="off" />
      </FormField>
    </FormBody>
  </Sheet>
</template>
