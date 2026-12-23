<script setup lang="ts">
import { computed } from 'vue';
import { displayCurrency } from '../lib/displayCurrency';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { RouterLink } from 'vue-router';
import { useAuthStore } from '../stores/auth';
import { useMeStore } from '../stores/me';
import { useSignOut } from '../composables/useSignOut';
import { usePushHealth } from '../composables/usePushHealth';
import NightRunCard from '../components/NightRunCard.vue';

// „Mehr“ (#84): Bereiche, die nicht in die Tab-Leiste passen, und das Profil mit „Abmelden“
const auth = useAuthStore();
const me = useMeStore();
const { signOut, signingOut } = useSignOut();
const name = computed(() => me.me?.displayName ?? auth.username ?? 'Angemeldet');
const push = usePushHealth();
const pushLine = computed(() => ({
  on: 'Dieses Gerät ist angemeldet',
  off: 'Dieses Gerät ist nicht angemeldet',
  lost: 'Dieses Gerät bekommt keine Meldungen',
  unsupported: 'Auf diesem Gerät gerade nicht möglich',
  unknown: 'Flugänderungen, Fristen und Erinnerungen',
}[push.state.value]));
const email = computed(() => me.me?.email ?? null);
</script>

<template>
  <section>
    <h1 class="large-title px-1">Mehr</h1>

    <ul class="group mt-5">
      <li>
        <RouterLink :to="{ name: 'deadlines' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Fristen</p>
            <p class="row-sub">Anstehende Zahlungen, Buchungen und Abgaben</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'leave' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Urlaubstage</p>
            <p class="row-sub">Kontingent, verplante Tage und Brückentage</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'packing-templates' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Packlisten-Vorlagen</p>
            <p class="row-sub">Listen zum Anhängen an Reisen</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'notifications' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Benachrichtigungen</p>
            <p class="row-sub">{{ pushLine }}</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'reminders' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Erinnerungen</p>
            <p class="row-sub">Ausflüge und Touren, wie viele Tage vorher und um wie viel Uhr</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'home-address' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Meine Adresse</p>
            <p class="row-sub">Start des Hinflugs und Ziel des Rückflug-Transfers, nur auf diesem Gerät</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
      <li>
        <RouterLink :to="{ name: 'import' }" class="row w-full active:bg-fill">
          <div class="min-w-0 flex-1">
            <p class="font-medium">Buchung importieren</p>
            <p class="row-sub">Alle hochgeladenen Bestätigungen und noch nicht zugeordnete</p>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </RouterLink>
      </li>
    </ul>

    <!-- Anzeigewährung (#110): Beträge in fremder Reisewährung zusätzlich umgerechnet zeigen -->
    <p class="section-label mb-3 mt-8">Anzeige</p>
    <ul class="group">
      <li class="row flex-wrap gap-x-4 gap-y-2">
        <label for="display-currency" class="min-w-[12rem] flex-1">
          <span class="block font-medium">Beträge umrechnen in</span>
          <span class="row-sub block">Bei Reisen in anderer Währung steht der Gegenwert dahinter („≈ …“), zum Tageskurs der EZB.</span>
        </label>
        <select id="display-currency" v-model="displayCurrency" class="ml-auto shrink-0 bg-transparent text-accent outline-none">
          <option value="">Nicht umrechnen</option>
          <option v-for="c in COMMON_CURRENCIES" :key="c" :value="c">{{ c }}</option>
        </select>
      </li>
    </ul>

    <NightRunCard />

    <p class="section-label mb-3 mt-8">Profil</p>
    <ul class="group">
      <li class="row">
        <div class="min-w-0 flex-1">
          <p class="truncate font-medium">{{ name }}</p>
          <p v-if="email" class="row-sub truncate">{{ email }}</p>
        </div>
      </li>
      <li>
        <button class="row w-full justify-center font-medium text-danger active:bg-fill" :disabled="signingOut" @click="signOut">
          {{ signingOut ? 'Sende Änderungen …' : 'Abmelden' }}
        </button>
      </li>
    </ul>
  </section>
</template>
