<script setup lang="ts">
// Einstellungen der Urlaubstage (#33): Kontingent, Arbeitstage und Feiertagsregion eines Jahres – in einem Sheet.
import { reactive } from 'vue';
import { api, type LeaveSettingsDto } from '../api/client';
import { SUBDIVISIONS } from '../lib/calendar';
import { leaveSettingsFormOf, toLeaveSettingsInput, WORKING_DAYS, type LeaveSettingsForm } from '../lib/leave';
import { useAction } from '../lib/useAction';
import { useFormErrors } from '../lib/useFormErrors';
import Sheet from './Sheet.vue';
import FormBody from './FormBody.vue';
import FormField from './FormField.vue';

const props = defineProps<{ year: number; settings: LeaveSettingsDto }>();
const emit = defineEmits<{ close: []; saved: [settings: LeaveSettingsDto] }>();

const form = reactive<LeaveSettingsForm>(leaveSettingsFormOf(props.settings));
const act = useAction();
const errors = useFormErrors('leave', () => {
  const { error } = toLeaveSettingsInput(form);
  return error ? [{ field: 'allowance', message: error }] : [];
});

function toggleDay(iso: number) {
  const on = form.workingDays.includes(iso);
  // Der letzte Arbeitstag bleibt gesetzt – sonst wäre jede Woche komplett frei.
  if (on && form.workingDays.length === 1) return;
  form.workingDays = on ? form.workingDays.filter((d) => d !== iso) : [...form.workingDays, iso].sort((a, b) => a - b);
}

const save = () => act.run(async () => {
  if (!(await errors.validate())) return;
  const result = toLeaveSettingsInput(form);
  if (result.input === null) return;
  const saved = await api.saveLeaveSettings(props.year, result.input);
  emit('saved', saved);
  emit('close');
});
</script>

<template>
  <Sheet form :title="`Urlaubstage ${year}`" @close="emit('close')">
    <FormBody submit-label="Änderungen sichern" :errors="errors" :error="act.error.value" :pending="act.pending.value" @submit="save">
      <FormField v-slot="{ attrs }" name="allowance" label="Urlaubstage im Jahr" tip="leaveQuota">
        <input v-bind="attrs" v-model="form.allowanceDays" inputmode="numeric" placeholder="z. B. 30" class="field num" autocomplete="off" />
      </FormField>
      <FormField group name="workingDays" label="Arbeitstage" hint="Für Teilzeit oder feste freie Wochentage – ein Tag bleibt immer gesetzt.">
        <div class="grid grid-cols-4 gap-2">
          <button
            v-for="d in WORKING_DAYS" :key="d.iso" type="button" class="pick-btn" :aria-pressed="form.workingDays.includes(d.iso)"
            @click="toggleDay(d.iso)"
          >{{ d.label.slice(0, 2) }}</button>
        </div>
      </FormField>
      <FormField v-slot="{ attrs }" name="subdivision" label="Feiertage für">
        <select v-bind="attrs" v-model="form.subdivision" class="field">
          <option value="">Ganz Deutschland (bundesweit)</option>
          <option v-for="s in SUBDIVISIONS" :key="s.code" :value="s.code">{{ s.label }}</option>
        </select>
      </FormField>
    </FormBody>
  </Sheet>
</template>
