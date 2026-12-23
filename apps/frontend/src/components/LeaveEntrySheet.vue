<script setup lang="ts">
import DateField from './DateField.vue';
// Eigener Eintrag der Urlaubstage (#33): ein Urlaubstag oder ein Sperrtag, mit optionalem Hinweis.
import { reactive, computed } from 'vue';
import { api, type LeaveEntryDto, type LeaveKind } from '../api/client';
import { useAction } from '../lib/useAction';
import Sheet from './Sheet.vue';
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
  <Sheet title="Eintrag hinzufügen" @close="emit('close')">
    <form class="mt-2 grid gap-4" @submit.prevent="save">
      <label class="block">
        <span class="mb-1 block text-[0.8125rem] font-medium">Tag</span>
        <DateField v-model="form.date" title="Tag" variant="field" :min="`${year}-01-01`" :max="`${year}-12-31`" :anchor="anchor" />
      </label>

      <fieldset class="block">
        <legend class="mb-1 flex flex-wrap items-center gap-x-1.5 text-[0.8125rem] font-medium">Art<InfoTip term="leaveBlocked" /></legend>
        <div class="grid grid-cols-2 gap-2">
          <button type="button" class="btn btn-block" :class="form.kind === 'LEAVE' ? 'btn-primary' : 'btn-tinted'" :aria-pressed="form.kind === 'LEAVE'" @click="form.kind = 'LEAVE'">Urlaubstag</button>
          <button type="button" class="btn btn-block" :class="form.kind === 'BLOCKED' ? 'btn-primary' : 'btn-tinted'" :aria-pressed="form.kind === 'BLOCKED'" @click="form.kind = 'BLOCKED'">Sperrtag</button>
        </div>
        <p class="row-sub mt-1">Ein Sperrtag ist ein Tag, an dem du keinen Urlaub nehmen kannst – er kostet kein Kontingent.</p>
      </fieldset>

      <label class="block">
        <span class="mb-1 block text-[0.8125rem] font-medium">Hinweis <span class="row-sub">· optional</span></span>
        <input v-model="form.note" placeholder="z. B. Brückentag, Projektabschluss" maxlength="500" class="field" autocomplete="off" />
      </label>

      <p v-if="act.error.value" role="alert" class="error-text !mx-0">{{ act.error.value }}</p>

      <button type="submit" class="btn btn-primary btn-block" :disabled="act.pending.value || !form.date">Hinzufügen</button>
    </form>
  </Sheet>
</template>
