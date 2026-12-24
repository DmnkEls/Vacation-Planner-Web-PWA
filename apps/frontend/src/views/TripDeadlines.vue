<script setup lang="ts">
// Fristen einer Reise (#22): Zahlungen, Stornofristen, Check-in und Boarding kommen aus den Fachmodulen; hier wird
// bezahlt, erledigt und die Erinnerung eingestellt. Bezugstag ist der der Liste (`today` vom Server).
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { api, type DeadlineDto, type DeadlinesDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { deleteEpoch } from '../lib/undoDelete';
import { formatNearDate } from '../lib/format';
import {
  DEFAULT_REMINDER_DAYS, MAX_REMINDER_DAYS, REMINDER_CHOICES, groupDeadlines, isOverdue, kindLabel,
  normalizeReminderDays, reminderChoiceError, reminderLabel, relativeDayLabel,
} from '../lib/deadlines';
import DeadlineList, { type DeadlineRow } from '../components/DeadlineList.vue';
import RouteLoader from '../components/RouteLoader.vue';
import InfoTip from '../components/InfoTip.vue';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import RowChevron from '../components/RowChevron.vue';
import PushSettings from '../components/PushSettings.vue';

const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const data = ref<DeadlinesDto | null>(null);
const loadError = ref<string | null>(null);

async function load() {
  try {
    data.value = await api.listDeadlines(tripId);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);
watch(deleteEpoch, load); // nach „Bezahlt“, „Erledigt“ und „Rückgängig“

const today = computed(() => data.value?.today ?? '');
const groups = computed(() => groupDeadlines(data.value?.deadlines ?? []));
const rowsOf = (list: DeadlineDto[]): DeadlineRow[] =>
  list.map((deadline) => ({ deadline, currency: detail.trip?.currency ?? 'EUR', editable: detail.canEdit }));
/** Erledigtes ist zugeklappt, außer es gibt nichts anderes zu zeigen. */
const unfolded = ref<boolean | null>(null);
const doneOpen = computed(() => unfolded.value ?? !groups.value.open.length);

/** Überblick am Computer: Überfälliges vor der nächsten Frist, sonst der Stand. */
const overview = computed(() => {
  const { open, done } = groups.value;
  const late = open.filter(isOverdue);
  if (late.length) {
    const what = late.length === 1 ? 'Zahlung ist' : 'Zahlungen sind';
    return { title: `${late.length} ${what} überfällig`, text: `${late[0].title} war ${relativeDayLabel(late[0].dueOn, today.value)} fällig.`, late: true };
  }
  if (open.length) {
    const next = open[0];
    const day = `${formatNearDate(next.dueOn, today.value)}, ${relativeDayLabel(next.dueOn, today.value)}`.replace(/ /g, '\u00a0');
    return { title: next.title, text: `${kindLabel(next.kind)}${next.kind === 'ACCOMMODATION_CANCELLATION' ? '' : ' am'} ${day.replace(',\u00a0', ', ')}`, late: false };
  }
  if (done.length) return { title: 'Alles erledigt', text: `${done.length} ${done.length === 1 ? 'Frist' : 'Fristen'} erledigt, nichts steht mehr an.`, late: false };
  return data.value?.deadlines.length ? { title: 'Keine offenen Fristen', text: 'Alle Termine dieser Reise sind vorbei.', late: false } : null;
});

/** Am Handy steht das Wichtigste schon oben in der Liste; der Überblick kommt nur am Computer dazu. */
const wide = useWide();
const pushOpen = ref(false);

// Erinnerungs-Abstände: Auswahl aus festen Abständen, mindestens einer; die Prüfung läuft wie im Backend.
const editingReminder = ref(false);
const choice = ref<number[]>([]);
const reminder = useAction();
const choiceError = computed(() => reminderChoiceError(choice.value));

function openReminder() {
  choice.value = [...(data.value?.reminderDays ?? DEFAULT_REMINDER_DAYS)];
  reminder.error.value = null;
  editingReminder.value = true;
}
function toggleDay(day: number) {
  choice.value = choice.value.includes(day) ? choice.value.filter((x) => x !== day) : [...choice.value, day];
}
const saveReminder = () => reminder.run(async () => {
  if (choiceError.value) {
    reminder.error.value = choiceError.value;
    return;
  }
  const res = await api.updateReminderDays(tripId, normalizeReminderDays(choice.value));
  if (res) {
    data.value = res;
    editingReminder.value = false;
  }
});
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>
    <RouteLoader v-else-if="!data" class="mt-8" />

    <!-- Am Computer: links Überblick und Einstellungen, rechts die Fristen -->
    <div v-else class="cols-side">
      <div v-if="wide && overview" class="card mt-5 p-5" aria-live="polite">
        <p class="text-[1.375rem] font-semibold leading-snug break-words" :class="{ 'text-danger': overview.late }">{{ overview.title }}</p>
        <p class="row-sub mt-1">{{ overview.text }}</p>
      </div>
      <div v-else-if="wide" />

      <div class="mt-2 lg:mt-5">
        <DeadlineList v-if="groups.open.length" :rows="rowsOf(groups.open)" :today="data.today" @changed="load" />
        <div v-else-if="!groups.done.length" class="card px-4 py-3">
          <p class="text-[1.0625rem]">{{ data.deadlines.length ? 'Keine offenen Fristen' : 'Noch keine Fristen' }}</p>
          <p class="row-sub">Sie entstehen von selbst, wenn du Zahlungen, eine Unterkunft oder einen Flug einträgst.</p>
        </div>
        <template v-if="groups.done.length">
          <div class="group" :class="{ 'mt-3': groups.open.length }">
            <button type="button" class="row w-full text-left active:bg-fill" :aria-expanded="doneOpen" @click="unfolded = !doneOpen">
              <span class="flex-1">Erledigt</span>{{ ' ' }}
              <span class="num text-[0.9375rem] text-muted">{{ groups.done.length }}</span>
              <RowChevron class="transition-transform" :class="{ 'rotate-90': doneOpen }" />
            </button>
          </div>
          <DeadlineList v-if="doneOpen" class="mt-2" :rows="rowsOf(groups.done)" :today="data.today" @changed="load" />
        </template>
      </div>

      <div>
        <!-- Einstellungen nach der Liste: wer die Seite öffnet, will meist die Fristen sehen. Push wird meist einmal eingerichtet -->
        <div class="group mt-3">
          <component :is="detail.canEdit ? 'button' : 'div'" :type="detail.canEdit ? 'button' : undefined" class="row w-full text-left" :class="{ 'active:bg-fill': detail.canEdit }" @click="detail.canEdit && openReminder()">
            <span class="flex-1">Erinnerung</span>
            <span class="text-right text-[0.9375rem] text-muted">{{ reminderLabel(data.reminderDays) }}</span>
            <RowChevron v-if="detail.canEdit" />
          </component>
          <button type="button" class="row w-full text-left active:bg-fill" @click="pushOpen = true"><span class="flex-1">Push-Benachrichtigung</span><RowChevron /></button>
        </div>
      </div>
    </div>

    <Sheet v-if="pushOpen" title="Push-Benachrichtigung" view @close="pushOpen = false">
      <p class="row-sub mb-2 flex flex-wrap items-center gap-x-1.5 px-4">Was auf dem Handy erscheint.<InfoTip term="pushNotifications" /></p>
      <PushSettings :trip-id="tripId" />
    </Sheet>
    <Sheet v-if="editingReminder" form title="Erinnerung" @close="editingReminder = false">
      <FormBody submit-label="Änderungen sichern" :error="reminder.error.value" :pending="reminder.pending.value" @submit="saveReminder">
        <p class="row-sub flex flex-wrap items-center gap-x-1.5">Wann soll ich dich erinnern? Mehrfachauswahl, höchstens {{ MAX_REMINDER_DAYS }} Abstände.<InfoTip term="deadlineReminder" /></p>
        <div class="flex flex-wrap gap-2">
          <button
            v-for="day in REMINDER_CHOICES" :key="day" type="button" class="chip-btn"
            :class="{ active: choice.includes(day) }" :aria-pressed="choice.includes(day)"
            @click="toggleDay(day)"
          >{{ day === 1 ? '1 Tag vorher' : `${day} Tage vorher` }}</button>
        </div>
      </FormBody>
    </Sheet>
  </div>
</template>
