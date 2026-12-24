<script setup lang="ts">
import RouteLoader from '../components/RouteLoader.vue';
// Fristen einer Reise (#22): Zahlungen, Stornofristen, Check-in und Boarding kommen aus den Fachmodulen; hier wird
// erledigt und die Erinnerung eingestellt. Bezugstag ist der der Liste (`today` vom Server).
import { computed, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type DeadlineDto, type DeadlinesDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { formatDate } from '../lib/format';
import {
  DEFAULT_REMINDER_DAYS, MAX_REMINDER_DAYS, REMINDER_CHOICES, groupDeadlines, kindLabel, nextDeadline,
  normalizeReminderDays, reminderChoiceError, reminderLabel, relativeDayLabel,
} from '../lib/deadlines';
import DeadlineList from '../components/DeadlineList.vue';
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

const today = computed(() => data.value?.today ?? '');
/** „Zahlung · 19. Dez. 2026 (in 20 Tagen)“ – Jahr nur, wenn es vom Bezugstag abweicht; Datum und Relativangabe bleiben in einem Stück. */
const nb = (s: string) => s.replace(/ /g, '\u00a0');
function describe(x: DeadlineDto): string {
  const year = x.dueOn.slice(0, 4) !== today.value.slice(0, 4);
  // Umbruch nur vor dem Trennpunkt; Datum und Relativangabe bleiben in einem Stück
  return `${kindLabel(x.kind)} ·\u00a0${nb(formatDate(x.dueOn, year))}\u00a0(${nb(relativeDayLabel(x.dueOn, today.value))})`;
}
const groups = computed(() => groupDeadlines(data.value?.deadlines ?? []));
const next = computed(() => nextDeadline(groups.value, today.value));
const currency = computed(() => detail.trip?.currency ?? 'EUR');

/** Kopfzeile: was jetzt zählt – Verpasstes vor der nächsten Frist, sonst der Stand. */
const headline = computed(() => {
  if (!data.value || !data.value.deadlines.length) return 'Noch keine Fristen';
  if (groups.value.missed.length) return `${groups.value.missed.length} verpasste ${groups.value.missed.length === 1 ? 'Frist' : 'Fristen'}`;
  if (next.value) return next.value.title;
  return 'Alles erledigt';
});
/** Zweite Zeile der Kopfzeile. */
const subline = computed(() => {
  if (!data.value || !data.value.deadlines.length) {
    return 'Fristen entstehen, wenn du Zahlungen bei den Kosten einträgst, eine Unterkunft buchst oder einen Flug als Strecke anlegst.';
  }
  // Verpasstes zuerst – es steht oben in der Liste und zählt mehr als die nächste anstehende Frist
  const missed = groups.value.missed[0];
  if (missed) {
    return `${describe(missed)} – hol das nach oder setze das Häkchen, wenn es doch passiert ist.`;
  }
  if (next.value) return describe(next.value);
  return `${groups.value.done.length} ${groups.value.done.length === 1 ? 'Frist' : 'Fristen'} erledigt – nichts steht mehr an.`;
});
const headlineTone = computed(() => (groups.value.missed.length ? 'text-danger' : ''));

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
      <div v-if="wide" class="card mt-5 p-5" aria-live="polite">
        <p class="text-[1.375rem] font-semibold leading-snug break-words" :class="headlineTone">{{ headline }}</p>
        <p class="row-sub mt-1">{{ subline }}</p>
      </div>

      <div>
        <DeadlineList
          :deadlines="data.deadlines" :today="data.today" :currency="currency" :editable="detail.canEdit"
          empty-text="Noch keine Fristen – sie entstehen, wenn du Zahlungen bei den Kosten einträgst, eine Unterkunft buchst oder einen Flug als Strecke anlegst."
          @changed="load"
        />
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
