<script setup lang="ts">
import { computed, inject, onBeforeUnmount, useId, watchEffect } from 'vue';
import InfoTip from './InfoTip.vue';
import { FORM_ERRORS } from '../lib/useFormErrors';
import type { HelpKey } from '../lib/helpTexts';

/**
 * Ein Feld mit Beschriftung, Hinweis und Fehlermeldung. Das Eingabefeld bekommt `v-bind="attrs"` und ist damit mit
 * beidem verbunden. `group` fasst mehrere Knöpfe zusammen (fieldset); dann braucht der Inhalt keine `attrs`.
 */
const props = defineProps<{
  name: string;
  label: string;
  /** Eindeutiger Name, wenn die Beschriftung allein nicht reicht („Uhrzeit“ → „Uhrzeit der Abfahrt“) */
  fullLabel?: string;
  optional?: boolean;
  hint?: string;
  tip?: HelpKey;
  group?: boolean;
}>();

const form = inject(FORM_ERRORS, null);
const own = useId();
const id = computed(() => `${form?.prefix ?? own}-${props.name}`);
const error = computed(() => form?.messageOf(props.name) ?? null);
const describedBy = computed(() =>
  [error.value && `${id.value}-error`, props.hint && `${id.value}-hint`].filter(Boolean).join(' ') || undefined);
const attrs = computed(() => ({
  id: id.value,
  'aria-label': props.fullLabel,
  'aria-invalid': error.value ? true : undefined,
  'aria-describedby': describedBy.value,
}));
watchEffect(() => { form?.labels.set(props.name, props.fullLabel ?? props.label); });
onBeforeUnmount(() => form?.labels.delete(props.name));
</script>

<template>
  <component
    :is="group ? 'fieldset' : 'div'" class="min-w-0" :id="group ? id : undefined" :tabindex="group ? -1 : undefined"
    :aria-describedby="group ? describedBy : undefined"
  >
    <component :is="group ? 'legend' : 'div'" class="mb-1.5 flex flex-wrap items-center gap-x-1.5">
      <component :is="group ? 'span' : 'label'" class="form-label" :for="group ? undefined : id">{{ label }}<span v-if="optional" class="font-normal text-muted"> · optional</span></component>
      <InfoTip v-if="tip" :term="tip" />
    </component>
    <slot :attrs="attrs" />
    <p v-if="error" :id="`${id}-error`" class="error-text !mx-0 !mt-1.5">{{ error }}</p>
    <p v-if="hint" :id="`${id}-hint`" class="row-sub mt-1.5">{{ hint }}</p>
  </component>
</template>
