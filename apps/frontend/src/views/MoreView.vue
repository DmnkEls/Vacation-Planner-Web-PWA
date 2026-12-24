<script setup lang="ts">
import { computed } from 'vue';
import { displayCurrency } from '../lib/displayCurrency';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { RouterLink } from 'vue-router';
import { useAuthStore } from '../stores/auth';
import { useMeStore } from '../stores/me';
import { useSignOut } from '../composables/useSignOut';
import { usePushHealth } from '../composables/usePushHealth';
import InfoTip from '../components/InfoTip.vue';
import NightRunCard from '../components/NightRunCard.vue';
import PasskeyRow from '../components/PasskeyRow.vue';
import PageHead from '../components/PageHead.vue';
import RowChevron from '../components/RowChevron.vue';
import { takePasskeyResult } from '../auth/keycloak';
import { passkeyMessage } from '../lib/passkey';

// „Mehr“ (#84): Bereiche, die nicht in die Tab-Leiste passen, und das Profil mit „Abmelden“
const auth = useAuthStore();
const me = useMeStore();
const { signOut, signingOut } = useSignOut();
const name = computed(() => me.me?.displayName ?? auth.username ?? 'Angemeldet');
const email = computed(() => me.me?.email ?? null);
const push = usePushHealth();
/** Stand der Benachrichtigungen auf diesem Gerät; rot, wenn eine Anmeldung verloren ging. */
const pushNote = computed(() => ({
  on: 'an', off: 'aus', lost: 'bitte neu anmelden', unsupported: 'nicht möglich', unknown: '',
}[push.state.value]));
/** Ergebnis, wenn Keycloak nach dem Einrichten des Fingerabdrucks hierher zurückleitet. */
const passkeyNote = passkeyMessage(takePasskeyResult());

const PAGES = [
  { to: 'deadlines', label: 'Fristen' },
  { to: 'leave', label: 'Urlaubstage' },
  { to: 'packing-templates', label: 'Packlisten-Vorlagen' },
  { to: 'notifications', label: 'Benachrichtigungen' },
  { to: 'reminders', label: 'Erinnerungen' },
  { to: 'home-address', label: 'Meine Adresse' },
  { to: 'import', label: 'Buchung importieren' },
];
</script>

<template>
  <section>
    <PageHead title="Mehr" />

    <ul class="group mt-2">
      <li v-for="p in PAGES" :key="p.to">
        <RouterLink :to="{ name: p.to }" class="row active:bg-fill">
          <span class="min-w-0 flex-1">{{ p.label }}</span>
          <span v-if="p.to === 'notifications' && pushNote" class="text-right text-[0.9375rem]" :class="push.state.value === 'lost' ? 'text-danger' : 'text-muted'">{{ pushNote }}</span>
          <RowChevron />
        </RouterLink>
      </li>
    </ul>

    <p class="section-label">Einstellungen</p>
    <ul class="group">
      <!-- Anzeigewährung (#110): Beträge in fremder Reisewährung zusätzlich umgerechnet zeigen -->
      <li class="row flex-wrap !gap-x-2 !gap-y-0 !py-0">
        <label for="display-currency">Umrechnen in</label>
        <InfoTip term="displayCurrency" />
        <select id="display-currency" v-model="displayCurrency" class="ml-auto shrink-0 field-sizing-content bg-transparent text-right text-accent outline-none">
          <option value="">Nicht umrechnen</option>
          <option v-for="c in COMMON_CURRENCIES" :key="c" :value="c">{{ c }}</option>
        </select>
      </li>
      <NightRunCard />
    </ul>

    <p class="section-label">Profil</p>
    <div class="group">
      <div class="row !py-1.5">
        <div class="min-w-0 flex-1">
          <p class="truncate">{{ name }}</p>
          <p v-if="email" class="row-sub truncate">{{ email }}</p>
        </div>
        <button type="button" class="btn-plain -mr-2 shrink-0 font-semibold !text-danger" :disabled="signingOut" @click="signOut">{{ signingOut ? 'Sende Änderungen …' : 'Abmelden' }}</button>
      </div>
      <PasskeyRow />
    </div>
    <p v-if="passkeyNote" class="row-sub mt-2 px-4" role="status">{{ passkeyNote }}</p>
  </section>
</template>
