<script setup lang="ts">
import { computed, provide } from 'vue';
import { FORM_ERRORS, type FormErrors } from '../lib/useFormErrors';

/** Formular in einem Sheet: Felder untereinander, darunter fest am Rand der Knopf und darüber, was noch fehlt. */
const props = defineProps<{
  submitLabel: string;
  /** Fehler je Feld (useFormErrors) */
  errors?: FormErrors;
  /** Meldung ohne Feld, etwa vom Server */
  error?: string | null;
  pending?: boolean;
  disabled?: boolean;
}>();
const emit = defineEmits<{ submit: [] }>();
if (props.errors) provide(FORM_ERRORS, props.errors);
const message = computed(() => props.errors?.summary.value ?? props.error);
</script>

<template>
  <form novalidate @submit.prevent="emit('submit')">
    <div class="grid grid-cols-1 gap-4"><slot /></div>
    <div class="form-foot">
      <p v-if="message" role="alert" class="error-text !m-0 !mb-2">{{ message }}</p>
      <button type="submit" class="btn btn-primary btn-block" :disabled="pending || disabled">{{ submitLabel }}</button>
    </div>
  </form>
</template>
