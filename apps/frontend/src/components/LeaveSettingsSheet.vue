<script setup lang="ts">
// Einstellungen der Urlaubstage (#33): Kontingent, Arbeitstage und Feiertagsregion eines Jahres – in einem Sheet.
import { reactive, ref } from 'vue';
import { api, type LeaveSettingsDto } from '../api/client';
import { SUBDIVISIONS } from '../lib/calendar';
import { leaveSettingsFormOf, toLeaveSettingsInput, WORKING_DAYS, type LeaveSettingsForm } from '../lib/leave';
import { useAction } from '../lib/useAction';
import Sheet from './Sheet.vue';
import InfoTip from './InfoTip.vue';

const props = defineProps<{ year: number; settings: LeaveSettingsDto }>();
const emit = defineEmits<{ close: []; saved: [settings: LeaveSettingsDto] }>();

const form = reactive<LeaveSettingsForm>(leaveSettingsFormOf(props.settings));
const act = useAction();
const submitted = ref(false);

/** Formular geprüft – der Fehler steht erst nach dem ersten Versuch am Formular. */
const validation = () => (submitted.value ? toLeaveSettingsInput(form).error : null);

function toggleDay(iso: number) {
  const on = form.workingDays.includes(iso);
  // Der letzte Arbeitstag bleibt gesetzt – sonst wäre jede Woche komplett frei.
  if (on && form.workingDays.length === 1) return;
  form.workingDays = on ? form.workingDays.filter((d) => d !== iso) : [...form.workingDays, iso].sort((a, b) => a - b);
}

const save = () => act.run(async () => {
  submitted.value = true;
  const result = toLeaveSettingsInput(form);
  if (result.input === null) return;
  const saved = await api.saveLeaveSettings(props.year, result.input);
  emit('saved', saved);
  emit('close');
});
</script>

<template>
  <Sheet :title="`Urlaubstage ${year}`" @close="emit('close')">
    <form class="mt-2 grid gap-4" @submit.prevent="save">
      <div class="block">
        <div class="mb-1 flex flex-wrap items-center gap-x-1.5">
          <label for="leave-allowance" class="text-[0.8125rem] font-medium">Urlaubstage im Jahr</label>
          <InfoTip term="leaveQuota" />
        </div>
        <input id="leave-allowance" v-model="form.allowanceDays" inputmode="numeric" placeholder="z. B. 30" class="field num" autocomplete="off" />
      </div>

      <fieldset class="block">
        <legend class="mb-1 text-[0.8125rem] font-medium">Arbeitstage</legend>
        <div class="grid grid-cols-4 gap-2">
          <button
            v-for="d in WORKING_DAYS"
            :key="d.iso"
            type="button"
            class="btn btn-block"
            :class="form.workingDays.includes(d.iso) ? 'btn-primary' : 'btn-tinted'"
            :aria-pressed="form.workingDays.includes(d.iso)"
            @click="toggleDay(d.iso)"
          >{{ d.label.slice(0, 2) }}</button>
        </div>
        <p class="row-sub mt-1">Für Teilzeit oder feste freie Wochentage – ein Tag bleibt immer gesetzt.</p>
      </fieldset>

      <label class="block">
        <span class="mb-1 block text-[0.8125rem] font-medium">Feiertage für</span>
        <select v-model="form.subdivision" class="field">
          <option value="">Ganz Deutschland (bundesweit)</option>
          <option v-for="s in SUBDIVISIONS" :key="s.code" :value="s.code">{{ s.label }}</option>
        </select>
      </label>

      <p v-if="validation()" role="alert" class="error-text !mx-0">{{ validation() }}</p>
      <p v-if="act.error.value" role="alert" class="error-text !mx-0">{{ act.error.value }}</p>

      <button type="submit" class="btn btn-primary btn-block" :disabled="act.pending.value">Speichern</button>
    </form>
  </Sheet>
</template>
