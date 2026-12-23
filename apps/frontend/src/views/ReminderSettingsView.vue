<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
// Erinnerungen an Ausflüge und Touren, je Person (Mehr → Erinnerungen): an oder aus, wie viele Tage vorher und um
// welche Uhrzeit. Jede Änderung wird sofort gespeichert; ausgeschaltet ist nichts außer dieser Person.
import { computed, onMounted, ref } from 'vue';
import { api, type ReminderSettings } from '../api/client';
import RouteLoader from '../components/RouteLoader.vue';
import { useAction } from '../lib/useAction';

const DAY_OPTIONS: { value: number; label: string }[] = [
  { value: 0, label: 'Am selben Tag' },
  { value: 1, label: 'Am Vortag' },
  { value: 2, label: '2 Tage vorher' },
];

/** Der Scheduler läuft jede volle Stunde, also gibt es nur ganze Stunden. */
const HOURS = Array.from({ length: 24 }, (_, h) => `${String(h).padStart(2, '0')}:00`);

const settings = ref<ReminderSettings | null>(null);
const loadError = ref<string | null>(null);
const timeOpen = ref(false);
const act = useAction();

async function load() {
  try {
    settings.value = await api.reminderSettings();
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);

const timeLabel = computed(() => {
  const s = settings.value;
  if (!s) return '';
  const day = DAY_OPTIONS.find((d) => d.value === s.daysBefore)?.label ?? '';
  return `${day}, ${s.remindAt}`;
});

/** Speichert die ganze Einstellung; bei Fehler kommt die letzte gespeicherte Fassung zurück. */
async function save(next: ReminderSettings) {
  const previous = settings.value;
  settings.value = next;
  const saved = await act.run(() => api.saveReminderSettings(next));
  if (saved) settings.value = saved;
  else settings.value = previous;
}

function toggleEnabled(on: boolean) {
  if (settings.value) void save({ ...settings.value, enabled: on });
}

function pickDays(days: number) {
  if (settings.value) void save({ ...settings.value, daysBefore: days });
}

function pickTime(time: string) {
  if (settings.value && HOURS.includes(time)) void save({ ...settings.value, remindAt: time });
}
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" />
    <h1 class="large-title px-1">Erinnerungen</h1>
    <p class="row-sub mt-1 px-1">Für Ausflüge und Touren mit Uhrzeit. Nur für dich.</p>

    <p v-if="loadError" class="error-text mt-4">{{ loadError }}</p>
    <RouteLoader v-else-if="!settings" class="mt-8" />

    <template v-else>
      <ul class="group mt-5">
        <li>
          <label class="row w-full">
            <span class="min-w-0 flex-1 font-medium">Ausflüge und Touren</span>
            <input
              type="checkbox" class="h-5 w-5" :checked="settings.enabled" :disabled="act.pending.value"
              @change="toggleEnabled(($event.target as HTMLInputElement).checked)"
            />
          </label>
        </li>
        <li v-if="settings.enabled">
          <button
            type="button" class="row w-full active:bg-fill" :aria-expanded="timeOpen" aria-controls="reminder-time"
            @click="timeOpen = !timeOpen"
          >
            <span class="min-w-0 flex-1 font-medium">Zeitpunkt</span>
            <span class="text-[0.9375rem] text-muted">{{ timeLabel }}</span>
          </button>
        </li>
      </ul>

      <div v-if="settings.enabled && timeOpen" id="reminder-time" class="group mt-3">
        <ul>
          <li v-for="d in DAY_OPTIONS" :key="d.value">
            <button
              type="button" class="row w-full active:bg-fill" :disabled="act.pending.value"
              :aria-pressed="settings.daysBefore === d.value" @click="pickDays(d.value)"
            >
              <span class="min-w-0 flex-1">{{ d.label }}</span>
              <span v-if="settings.daysBefore === d.value" class="text-accent" aria-hidden="true">✓</span>
            </button>
          </li>
          <li>
            <label class="row w-full">
              <span class="min-w-0 flex-1">Uhrzeit</span>
              <select
                class="field field-plain !w-auto !pr-9" :value="settings.remindAt" :disabled="act.pending.value"
                aria-label="Uhrzeit der Erinnerung"
                @change="pickTime(($event.target as HTMLSelectElement).value)"
              >
                <option v-for="h in HOURS" :key="h" :value="h">{{ h }} Uhr</option>
              </select>
            </label>
          </li>
        </ul>
      </div>

      <p v-if="act.error.value" class="error-text mt-4">{{ act.error.value }}</p>
      <p class="row-sub mt-3 px-1">Die Erinnerung kommt als Push-Nachricht, wenn du Push für die Reise eingeschaltet hast.</p>
    </template>
  </section>
</template>
