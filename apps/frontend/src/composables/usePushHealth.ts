// Push-Anmeldung dieses Geräts gesund halten: Verschwindet sie auf dem Server oder im Browser, meldet die App das
// Gerät still neu an. Das gilt nur, wenn derselbe Nutzer es hier angemeldet hatte und die Berechtigung noch steht –
// ein Gerät, das abgemeldet wurde oder nie angemeldet war, bleibt es.
import { ref } from 'vue';
import { api } from '../api/client';
import { currentSubscription, pushSupport, subscribeDevice, subscriptionBody, unsubscribeDevice } from '../lib/push';

/** unknown: nicht prüfbar (offline, noch nicht geladen); lost: war angemeldet, Erneuern ist gescheitert. */
export type PushState = 'unknown' | 'unsupported' | 'on' | 'off' | 'lost';

export const PUSH_USER_KEY = 'vp.pushUser';
const RECHECK_MS = 6 * 60 * 60 * 1000;

const state = ref<PushState>('unknown');
let checkedAt = 0;
let running: Promise<void> | null = null;

function rememberedUser(): string | null {
  try { return localStorage.getItem(PUSH_USER_KEY); } catch { return null; }
}
function remember(user: string | null) {
  try {
    if (user) localStorage.setItem(PUSH_USER_KEY, user); else localStorage.removeItem(PUSH_USER_KEY);
  } catch { /* ohne Speicher bleibt nur das stille Erneuern aus */ }
}

/** Neue Anmeldung beim Push-Dienst und beim Server; die Berechtigung fragt `subscribeDevice` bei Bedarf ab. */
async function subscribe(user: string | null) {
  const key = await api.pushKey();
  const subscription = await subscribeDevice(key.publicKey);
  await api.registerPushDevice(subscriptionBody(subscription));
  remember(user);
  state.value = 'on';
}

async function run(user: string) {
  const support = pushSupport();
  const before = rememberedUser();
  if (!support.ok) {
    state.value = support.reason === 'denied' && before === user ? 'lost' : 'unsupported';
    return;
  }
  let known: boolean;
  let local: PushSubscription | null;
  try {
    const [devices, subscription] = await Promise.all([api.listPushDevices(), currentSubscription()]);
    local = subscription;
    known = !!local && devices.some((d) => d.endpoint === local!.endpoint);
  } catch {
    return; // ohne Verbindung keine Aussage – der letzte Stand bleibt
  }
  if (known) {
    remember(user);
    state.value = 'on';
    return;
  }
  // Ohne Vermerk (Anmeldung von früher) zählt eine noch vorhandene Anmeldung im Browser als Wunsch des Nutzers.
  const wanted = before === user || (before === null && local !== null);
  if (!wanted) {
    state.value = 'off';
    return;
  }
  remember(user);
  if (support.permission !== 'granted') {
    state.value = 'lost';
    return;
  }
  try {
    // Der Server entfernt nur Endpunkte, die der Push-Dienst nicht mehr kennt: den alten nicht wiederverwenden.
    if (local) await unsubscribeDevice();
    await subscribe(user);
  } catch {
    state.value = 'lost';
  }
}

export function usePushHealth() {
  /** Prüft höchstens alle sechs Stunden; `force` prüft sofort. */
  function check(user: string | null, force = false): Promise<void> {
    if (!user) return Promise.resolve();
    if (running) return running;
    if (!force && state.value !== 'unknown' && Date.now() - checkedAt < RECHECK_MS) return Promise.resolve();
    checkedAt = Date.now();
    running = run(user).finally(() => { running = null; });
    return running;
  }

  /** Vom Nutzer abgemeldet: ab jetzt nicht mehr von selbst anmelden. */
  function forget() {
    remember(null);
    state.value = 'off';
  }

  return { state, check, subscribe, forget };
}
