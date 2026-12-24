<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
// Push-Benachrichtigungen für eine Reise (#28): Gerät anmelden und abmelden, Schalter je Reise, Testnachricht.
// Ohne Reise (Mehr → Benachrichtigungen) fehlt der Schalter je Reise. Geht Push in diesem Browser nicht (HTTP, kein Support, blockiert), steht nur ein verständlicher Hinweis da.
import { computed, onMounted, ref } from 'vue';
import { api, type NotificationSettingsDto, type PushSubscriptionDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { usePushHealth } from '../composables/usePushHealth';
import { useAuthStore } from '../stores/auth';
import {
  currentSubscription, deviceLabel, formatStamp, pushHint, pushSupport, unsubscribeDevice,
} from '../lib/push';

const props = defineProps<{ tripId?: string }>();
const push = usePushHealth();

const support = ref(pushSupport());
const devices = ref<PushSubscriptionDto[]>([]);
const localEndpoint = ref<string | null>(null);
const settings = ref<NotificationSettingsDto | null>(null);
const loadError = ref<string | null>(null);
const loading = ref(false);
const loaded = ref(false);
const notice = ref<string | null>(null);
const act = useAction();

const hint = computed(() => pushHint(support.value));
/** Die Anmeldung dieses Browsers unter den Geräten des Nutzers. */
const own = computed(() => devices.value.find((d) => d.endpoint === localEndpoint.value) ?? null);
const others = computed(() => devices.value.filter((d) => d.endpoint !== localEndpoint.value));
/** Was der Schalter bedeutet – je nachdem, ob dieses Gerät überhaupt angemeldet ist. */
const toggleSubline = computed(() => {
  if (!own.value) return 'Melde dieses Gerät an, damit Fristen und Erinnerungen dieser Reise hier ankommen.';
  return settings.value?.enabled
    ? 'Fristen und Erinnerungen dieser Reise kommen auf dieses Gerät – auch wenn die App zu ist.'
    : 'Dieses Gerät bekommt zu dieser Reise nichts.';
});

async function load() {
  support.value = pushSupport();
  if (!support.value.ok) {
    devices.value = [];
    localEndpoint.value = null;
    settings.value = null;
    return;
  }
  loading.value = true;
  try {
    const [list, subscription, tripSettings] = await Promise.all([
      api.listPushDevices(), currentSubscription(), props.tripId ? api.getNotificationSettings(props.tripId) : null,
    ]);
    devices.value = list;
    localEndpoint.value = subscription?.endpoint ?? null;
    settings.value = tripSettings;
    loaded.value = true;
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  } finally {
    loading.value = false;
  }
}
onMounted(load);

const register = () => act.run(async () => {
  notice.value = null;
  try {
    await push.subscribe(useAuthStore().username);
  } catch (e) {
    support.value = pushSupport(); // verweigert der Nutzer die Berechtigung, steht der Grund ab jetzt als Hinweis da
    if (!support.value.ok) return;
    act.error.value = (e as Error).message;
    return;
  }
  await load();
});

const toggle = () => act.run(async () => {
  if (!settings.value || !props.tripId) return;
  const next = await api.updateNotificationSettings(props.tripId, !settings.value.enabled);
  if (next) settings.value = next;
});

const sendTest = () => act.run(async () => {
  const result = await api.sendTestPush();
  if (!result) return;
  notice.value = result.sent
    ? `Testnachricht unterwegs – schau auf dein Gerät (${result.sent} zugestellt${result.failed ? `, ${result.failed} fehlgeschlagen` : ''}).`
    : 'Kein Gerät hat die Testnachricht erhalten – melde zuerst dieses Gerät an.';
});

const remove = (endpoint: string) => act.run(async () => {
  if (endpoint === localEndpoint.value) {
    push.forget();
    await unsubscribeDevice();
  }
  await api.removePushDevice(endpoint);
  notice.value = 'Gerät abgemeldet – es bekommt keine Push-Nachrichten mehr.';
  await load();
});
</script>

<template>
  <div>
    <p v-if="hint" class="row-sub px-4 py-3" role="status">{{ hint }}</p>
    <p v-else-if="loadError" class="error-text">{{ loadError }}</p>
    <RouteLoader v-else-if="loading && !loaded" size="sm" class="px-4 py-3" />

    <template v-else-if="loaded">
      <div class="group">
        <div class="row flex-wrap gap-y-2">
          <span class="min-w-[11rem] flex-1 break-words">
            {{ own ? deviceLabel(own.userAgent) : 'Dieses Gerät ist nicht angemeldet' }}
            <span v-if="own && !tripId" class="row-sub block">Angemeldet, wird automatisch erneuert</span>
            <span v-if="own?.lastSuccessAt" class="row-sub block">Zuletzt zugestellt: {{ formatStamp(own.lastSuccessAt) }}</span>
          </span>
          <button v-if="!own" class="btn-plain -mx-2 shrink-0" :disabled="act.pending.value || loading" @click="register">
            Dieses Gerät anmelden
          </button>
          <button v-else class="btn-plain -mx-2 shrink-0" :disabled="act.pending.value || loading" @click="remove(own.endpoint)">
            Abmelden
          </button>
        </div>
        <button
          v-if="settings" type="button" class="row w-full text-left" :aria-pressed="settings.enabled"
          :disabled="!own || act.pending.value || loading" @click="toggle"
        >
          <span class="min-w-0 flex-1">
            Benachrichtigungen für diese Reise
            <span class="row-sub block">{{ toggleSubline }}</span>
          </span>
          <svg v-if="settings.enabled" width="16" height="12" viewBox="0 0 16 12" fill="none" class="shrink-0 text-accent" aria-hidden="true">
            <path d="M1.5 6.5l4 4L14.5 1.5" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </button>
        <div v-if="!tripId" class="row">
          <span class="min-w-0 flex-1">Testnachricht<span class="row-sub block">An alle angemeldeten Geräte</span></span>
          <button class="btn-plain -mx-2 shrink-0" :disabled="!devices.length || act.pending.value || loading" @click="sendTest">Senden</button>
        </div>
        <details v-else class="mt-2">
          <summary class="row-sub cursor-pointer px-1">Zustellung prüfen</summary>
          <div class="row mt-2">
            <span class="min-w-0 flex-1">Testnachricht an alle angemeldeten Geräte</span>
            <button class="btn-plain -mx-2 shrink-0" :disabled="!devices.length || act.pending.value || loading" @click="sendTest">Senden</button>
          </div>
        </details>
      </div>
      <p v-if="notice" class="row-sub mt-2" role="status">{{ notice }}</p>
      <p v-if="act.error.value" class="error-text !mx-0 mt-2" role="alert">{{ act.error.value }}</p>

      <template v-if="others.length">
        <p class="row-sub mt-4">Weitere angemeldete Geräte</p>
        <div class="group mt-2">
          <div v-for="d in others" :key="d.endpoint" class="row">
            <span class="min-w-0 flex-1 break-words">
              {{ deviceLabel(d.userAgent) }}
              <span class="row-sub block">Angemeldet: {{ formatStamp(d.createdAt) }}</span>
            </span>
            <button class="btn-plain -mx-2 shrink-0" :aria-label="`${deviceLabel(d.userAgent)} abmelden`" :disabled="act.pending.value || loading" @click="remove(d.endpoint)">
              Abmelden
            </button>
          </div>
        </div>
      </template>
    </template>
  </div>
</template>
