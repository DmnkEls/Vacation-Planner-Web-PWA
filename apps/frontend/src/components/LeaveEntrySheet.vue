<script setup lang="ts">
import DateField from './DateField.vue';
// Eigener Eintrag der Urlaubstage (#33): ein Urlaubstag oder ein Sperrtag, mit optionalem Hinweis.
import { reactive, computed } from 'vue';
import { api, type LeaveEntryDto, type LeaveKind } from '../api/client';
import { useAction } from '../lib/useAction';
import Sheet from './Sheet.vue';
import FormBody from './FormBody.vue';
import FormField from './FormField.vue';
import InfoTip from './InfoTip.vue';

const props = defineProps<{ year: number }>();
// Liegt heute im Jahr, öffnet der Kalender dort, sonst im Januar des Jahres
const anchor = computed(() => (new Date().getFullYear() === props.year ? undefined : `${props.year}-01-01`));
const emit = defineEmits<{ close: []; saved: [entry: LeaveEntryDto] }>();

const form = reactive<{ date: string; kind: LeaveKind; note: string }>({ date: '', kind: 'LEAVE', note: '' });
const act = useAction();

const save = () => act.run(async () => {
  const entry = await api.addLeaveEntry({ date: form.date, kind: form.kind, note: form.note.trim() || null });
  emit('saved', entry);
  emit('close');
});
</script>

<template>
  <Sheet form title="Neuer Eintrag" @close="emit('close')">
    <FormBody submit-label="Hinzufügen" :error="act.error.value" :pending="act.pending.value" :disabled="!form.date" @submit="save">
      <FormField v-slot="{ attrs }" name="date" label="Tag">
        <DateField v-bind="attrs" v-model="form.date" title="Tag" variant="field" :min="`${year}-01-01`" :max="`${year}-12-31`" :anchor="anchor" />
      </FormField>
      <FormField group name="kind" label="Art" tip="leaveBlocked" hint="Ein Sperrtag ist ein Tag, an dem du keinen Urlaub nehmen kannst – er kostet kein Kontingent.">
        <div class="grid grid-cols-2 gap-2">
          <button type="button" class="pick-btn" :aria-pressed="form.kind === 'LEAVE'" @click="form.kind = 'LEAVE'">Urlaubstag</button>
          <button type="button" class="pick-btn" :aria-pressed="form.kind === 'BLOCKED'" @click="form.kind = 'BLOCKED'">Sperrtag</button>
        </div>
      </FormField>
      <FormField v-slot="{ attrs }" name="note" label="Hinweis" optional>
        <input v-bind="attrs" v-model="form.note" placeholder="z. B. Brückentag, Projektabschluss" maxlength="500" class="field" autocomplete="off" />
      </FormField>
    </FormBody>
  </Sheet>
</template>
