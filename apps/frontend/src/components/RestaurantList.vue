<script setup lang="ts">
import { describeRestaurant } from '../lib/placeText';
import { googleMapsPlaceUrl } from '../lib/maps';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { api, type MenuInfoDto, type MenuRequest, type RestaurantDto, type RestaurantItemDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import InfoTip from './InfoTip.vue';
import { checkedActivity, initialDay, tripDays } from '../lib/activities';
import { titleWithTranslation } from '../lib/placeNames';
import { WEEKDAYS_SHORT } from '../lib/calendar';
import { parseIsoDate, todayIso } from '../lib/format';
import { openingHoursLines } from '../lib/openingHours';
import {
  adoptedLabel, cuisineOptions, DEFAULT_RESTAURANT_RADIUS, formatDistance, openLabel, openState, restaurantActivity,
  restaurantErrorMessage, restaurantQuery, restaurantStand, restaurantStatusText, RESTAURANT_RADII,
  type CuisineOption, type RestaurantFilter,
} from '../lib/restaurants';
import { groupMenu, menuRequest, menuStatusText, menuSummary, priceLevelLabel, PRICE_LEVELS, withinPriceLevel } from '../lib/menus';
import { formatMoney } from '../lib/format';

// Restaurants in der Nähe (#24): je Unterkunft mit Koordinaten. Die Liste holt das Backend bei OpenStreetMap und
// bewahrt sie einen Tag; beim ersten Mal antwortet es „loading“ – dann fragen wir nach retryAfterSeconds erneut.
// Fällt der Dienst aus, zeigt die Liste nur einen Hinweis, der Rest der Reise bleibt unberührt (ADR-0015).
const emit = defineEmits<{ adopted: [] }>();
const props = defineProps<{
  tripId: string;
  lat: number;
  lon: number;
  /** Reisetage und Währung der Reise – fürs Übernehmen eines Lokals in den Tagesplan. */
  start?: string | null;
  end?: string | null;
  currency: string;
  /** Wofür die Liste steht – „diese Unterkunft“ (Standard) oder das Reiseziel. */
  around?: string;
  /** Vorgeschlagener Tag beim Übernehmen, sonst der erste Reisetag. */
  day?: string | null;
}>();

const filter = ref<RestaurantFilter>({ radius: DEFAULT_RESTAURANT_RADIUS, cuisine: null, openOnly: false });
const dto = ref<RestaurantDto | null>(null);
const error = ref<string | null>(null);
let seq = 0; // Antworten zu einem veralteten Filter oder einer anderen Unterkunft verwerfen
let timer: ReturnType<typeof setTimeout> | undefined;

// Küchen stehen schon vor dem ersten Filter bereit: gemerkt aus allen Listen, die diese Unterkunft je geliefert hat
let seenItems: RestaurantItemDto[] = [];
const knownCuisines = ref<CuisineOption[]>([]);

async function load() {
  const mine = ++seq;
  clearTimeout(timer);
  error.value = null;
  try {
    const result = await api.findRestaurants(restaurantQuery(props.lat, props.lon, filter.value));
    if (mine !== seq) return;
    dto.value = result;
    if (result.status === 'loading') {
      timer = setTimeout(load, Math.max(1, result.retryAfterSeconds ?? 3) * 1000);
      return;
    }
    const byId = new Map(seenItems.map((i) => [i.id, i]));
    result.items.forEach((i) => byId.set(i.id, i));
    seenItems = [...byId.values()];
    knownCuisines.value = cuisineOptions(seenItems);
    void loadMenus(result.items);
  } catch (e) {
    if (mine !== seq) return;
    dto.value = null;
    error.value = restaurantErrorMessage(e);
  }
}

onMounted(load);
watch(() => [props.lat, props.lon, filter.value.radius, filter.value.cuisine, filter.value.openOnly], load);
onBeforeUnmount(() => {
  seq++;
  clearTimeout(timer);
});

// Speisekarten (#116): Was nachts ausgewertet wurde, kommt dazu; die nächsten Lokale mit Website werden
// automatisch für die kommende Nacht vorgemerkt, einzelne auf Wunsch.
const menus = ref(new Map<string, MenuInfoDto>());
const maxPriceLevel = ref<number | null>(null);
const requesting = ref<string | null>(null);
const nearestSent = new Set<string>();

async function loadMenus(list: RestaurantItemDto[]) {
  const reqs = list.map(menuRequest).filter((r): r is MenuRequest => r !== null).slice(0, 15);
  const fresh = reqs.filter((r) => !nearestSent.has(r.id));
  try {
    if (fresh.length) {
      fresh.forEach((r) => nearestSent.add(r.id));
      await api.menusNearest(fresh);
    }
    if (!list.length) return;
    const found = await api.menus(list.map((i) => i.id));
    const next = new Map(menus.value);
    found.forEach((m) => next.set(m.id, m));
    menus.value = next;
  } catch {
    // Speisekarten sind ein Zusatz – die Liste bleibt auch ohne sie vollständig
  }
}

async function requestMenu(r: RestaurantItemDto) {
  const req = menuRequest(r);
  if (!req) return;
  requesting.value = r.id;
  try {
    await api.requestMenu(req);
    menus.value = new Map(menus.value).set(r.id, {
      id: r.id, status: 'QUEUED', menuUrl: null, currency: null, priceTypical: null, priceLevel: null, priceCount: null, checkedAt: null,
    });
  } catch {
    // ohne Rückmeldung bleibt der Knopf stehen
  } finally {
    requesting.value = null;
  }
}

const items = computed(() => (dto.value?.items ?? []).filter((r) => withinPriceLevel(menus.value.get(r.id), maxPriceLevel.value)));
const statusText = computed(() => restaurantStatusText(dto.value));
const stand = computed(() => (dto.value ? restaurantStand(dto.value) : null));

// Übernehmen in den Tagesplan (#23): Wer die Reise ändern darf, wählt je Lokal den Tag und optional eine Uhrzeit –
// ohne Uhrzeit wird das Lokal eine Idee für den Tag. Der Eintrag bleibt als übernommen markiert, damit man nicht
// versehentlich zweimal übernimmt.
const detail = useTripDetailStore();
const canEdit = computed(() => detail.canEdit);
const days = computed(() => tripDays(props.start, props.end));
const adopting = ref<string | null>(null);
const adoptDate = ref('');
const adoptTime = ref('');
const saving = ref(false);
const adoptError = ref<string | null>(null);
const adopted = ref(new Map<string, { date: string; time: string }>());

function dayLabel(iso: string): string {
  const d = parseIsoDate(iso);
  return `${WEEKDAYS_SHORT[(d.getDay() + 6) % 7]}, ${d.toLocaleDateString('de-DE', { day: 'numeric', month: 'short', year: 'numeric' })}`;
}

function toggleAdopt(r: RestaurantItemDto) {
  adoptError.value = null;
  if (adopting.value === r.id) {
    adopting.value = null;
    return;
  }
  // heute, wenn der Tag in der Reise liegt – sonst der erste Reisetag; so wie der Tagesplan selbst startet
  adoptDate.value = props.day ?? initialDay(days.value, [], todayIso()) ?? '';
  adoptTime.value = '';
  adopting.value = r.id;
}

async function adopt(r: RestaurantItemDto) {
  if (!adoptDate.value) {
    adoptError.value = 'Die Reise hat noch keinen Zeitraum – erst Start und Ende festlegen, dann lässt sich das Lokal einem Tag zuordnen.';
    return;
  }
  saving.value = true;
  adoptError.value = null;
  try {
    const form = restaurantActivity(r, adoptDate.value, adoptTime.value, props.currency);
    form.title = await titleWithTranslation(r.name, r.readableName);
    const input = checkedActivity(form, props.currency);
    await api.addActivity(props.tripId, input);
    adopted.value = new Map(adopted.value).set(r.id, { date: input.date, time: adoptTime.value });
    emit('adopted'); // Tagesplan darüber neu laden, sonst erscheint der Eintrag erst nach einem Reload
    adopting.value = null;
  } catch (e) {
    adoptError.value = (e as Error)?.message || 'Das Lokal konnte nicht übernommen werden.';
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <section class="mt-5" aria-label="Restaurants in der Nähe">
    <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Restaurants in der Nähe<InfoTip term="restaurants" /></p>
    <p class="row-sub">Restaurants, Imbisse und Cafés rund um {{ around ?? 'diese Unterkunft' }}, nach Entfernung sortiert.</p>

    <div class="mt-3 grid grid-cols-2 gap-2">
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Umkreis</span>
        <select v-model.number="filter.radius" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Umkreis">
          <option v-for="r in RESTAURANT_RADII" :key="r" :value="r">{{ formatDistance(r) }}</option>
        </select>
      </label>
      <label v-if="knownCuisines.length" class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Küche</span>
        <select v-model="filter.cuisine" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Küche">
          <option :value="null">Alle</option>
          <option v-for="c in knownCuisines" :key="c.code" :value="c.code">{{ c.label }}</option>
        </select>
      </label>
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Preis</span>
        <select v-model="maxPriceLevel" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Preiskategorie höchstens">
          <option :value="null">Alle</option>
          <option v-for="l in PRICE_LEVELS.slice(0, 3)" :key="l" :value="l">bis {{ priceLevelLabel(l) }}</option>
        </select>
      </label>
    </div>
    <p v-if="maxPriceLevel" class="row-sub mt-1">Lokale ohne ausgewertete Speisekarte sind ausgeblendet.</p>
    <button
      type="button"
      class="btn btn-block mt-2"
      :class="filter.openOnly ? 'btn-primary' : 'btn-tinted'"
      :aria-pressed="filter.openOnly"
      @click="filter.openOnly = !filter.openOnly"
    ><span v-if="filter.openOnly" aria-hidden="true">✓ </span>Nur jetzt geöffnete</button>

    <p v-if="statusText" class="row-sub mt-3" role="status">{{ statusText }}</p>

    <div v-if="error" class="card mt-3 p-4">
      <p class="error-text">{{ error }}</p>
      <button type="button" class="btn btn-tinted btn-block mt-3" @click="load">Erneut versuchen</button>
    </div>
    <p v-else-if="dto?.status === 'ready' && !items.length" class="row-sub mt-3">
      Nichts Passendes in diesem Umkreis – größeren Umkreis wählen oder den Filter ändern.
    </p>
    <ul v-else-if="items.length" class="mt-3 grid gap-2" aria-label="Gefundene Lokale">
      <li v-for="r in items" :key="r.id" class="card !p-4">
        <div class="flex items-baseline justify-between gap-3">
          <p class="min-w-0 font-semibold">{{ r.readableName ?? r.name }}<span v-if="r.readableName" class="row-sub block font-normal">{{ r.name }}</span></p>
          <span class="num shrink-0 text-muted">{{ formatDistance(r.distanceM) }}</span>
        </div>
        <p class="row-sub">{{ r.kindLabel }}<template v-if="r.cuisineLabel"> · {{ r.cuisineLabel }}</template></p>
        <p class="row-sub">{{ describeRestaurant(r) }}</p>
        <p class="mt-1 flex flex-wrap items-center gap-1">
          <span class="chip" :class="openState(r) === 'open' ? 'chip-accent' : ''">{{ openLabel(r) }}</span>
          <span v-if="r.openingHours" class="row-sub whitespace-pre-line">{{ openingHoursLines(r.openingHours) }}</span>
        </p>
        <p v-if="r.address" class="row-sub mt-1">{{ r.address }}</p>
        <p v-if="menus.get(r.id) && menuSummary(menus.get(r.id)!)" class="mt-1">
          <span class="chip chip-accent">{{ menuSummary(menus.get(r.id)!) }}</span>
          <a
            v-if="menus.get(r.id)!.menuUrl"
            :href="menus.get(r.id)!.menuUrl!"
            target="_blank"
            rel="noopener noreferrer"
            class="ml-2 inline-flex min-h-[44px] items-center text-accent underline"
            :aria-label="`Speisekarte von ${r.name} öffnen`"
          >Speisekarte <span aria-hidden="true">↗</span></a>
        </p>
        <details v-if="menus.get(r.id)?.items?.length" class="mt-1 rounded-[var(--radius-card)] bg-canvas px-3">
          <summary class="min-h-[44px] cursor-pointer leading-[44px] text-accent">Gerichte ansehen ({{ menus.get(r.id)!.items!.length }})</summary>
          <div v-for="g in groupMenu(menus.get(r.id)!.items)" :key="g.section" class="pb-2">
            <p class="row-sub mt-1 font-semibold">{{ g.label }}</p>
            <ul>
              <li v-for="(i, n) in g.items" :key="n" class="flex items-baseline justify-between gap-3 py-0.5">
                <span class="min-w-0"><span class="block">{{ i.german || i.original }}</span><span v-if="i.german && i.german !== i.original" class="row-sub block truncate">{{ i.original }}</span></span>
                <span class="num shrink-0">{{ formatMoney(i.price, i.currency) }}</span>
              </li>
            </ul>
          </div>
          <p class="row-sub pb-2">Automatisch übersetzt; was unsicher war, steht im Original. Preise von der Karte des Lokals.</p>
        </details>
        <p v-else-if="menuStatusText(menus.get(r.id), !!r.website)" class="row-sub mt-1">{{ menuStatusText(menus.get(r.id), !!r.website) }}</p>
        <button
          v-else-if="r.website && !menus.get(r.id)"
          type="button"
          class="btn-plain mt-1 text-accent"
          :disabled="requesting === r.id"
          @click="requestMenu(r)"
        >Speisekarte heute Nacht auswerten</button>
        <a
          :href="googleMapsPlaceUrl(r.name, r.latitude, r.longitude)"
          target="_blank"
          rel="noopener noreferrer"
          class="mt-1 inline-flex min-h-[44px] items-center text-accent underline"
          :aria-label="`${r.name} in Google Maps öffnen`"
        >In Google Maps öffnen <span aria-hidden="true">↗</span></a>

        <!-- Übernehmen in den Tagesplan (#23): nur für alle, die die Reise ändern dürfen -->
        <div v-if="canEdit && adopting === r.id" class="mt-3 rounded-[var(--radius-card)] bg-canvas p-3">
          <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Reisetag</span>
              <select v-model="adoptDate" class="field" aria-label="Reisetag für das Lokal">
                <option v-for="d in days" :key="d" :value="d">{{ dayLabel(d) }}</option>
              </select>
            </label>
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Uhrzeit (optional)</span>
              <input v-model="adoptTime" class="field" type="time" />
            </label>
          </div>
          <p v-if="days.length" class="row-sub mt-1">
            Ohne Uhrzeit wird das Lokal eine Idee für den Tag – mit Uhrzeit ein fester Programmpunkt im Tagesplan.
          </p>
          <p v-else class="row-sub mt-1">
            Die Reise hat noch keinen Zeitraum – erst Start und Ende festlegen, dann lässt sich das Lokal einem Tag zuordnen.
          </p>
          <p v-if="adoptError" class="error-text mt-2" role="alert">{{ adoptError }}</p>
          <div class="mt-3 flex flex-wrap gap-2">
            <button type="button" class="btn btn-primary" :disabled="saving || !adoptDate" @click="adopt(r)">
              {{ saving ? 'Wird übernommen …' : adoptTime ? 'In den Tagesplan übernehmen' : 'Als Idee übernehmen' }}
            </button>
            <button type="button" class="btn btn-tinted" :disabled="saving" @click="adopting = null">Abbrechen</button>
          </div>
        </div>
        <p v-else-if="canEdit && adopted.get(r.id)" class="row-sub mt-2" role="status">
          <span aria-hidden="true">✓ </span>{{ adoptedLabel(adopted.get(r.id)!.date, adopted.get(r.id)!.time) }} –
          <RouterLink
            :to="`/trips/${tripId}/activities?date=${adopted.get(r.id)!.date}`"
            class="text-accent underline whitespace-nowrap"
          >im Tagesplan ansehen</RouterLink>
        </p>
        <button
          v-else-if="canEdit"
          type="button"
          class="btn btn-tinted btn-block mt-2"
          :aria-label="`${r.name} für einen Tag übernehmen`"
          @click="toggleAdopt(r)"
        >Für einen Tag übernehmen</button>
      </li>
    </ul>

    <p v-if="dto" class="row-sub mt-2">
      {{ dto.source.attribution }} (<a :href="dto.source.url" target="_blank" rel="noopener noreferrer" class="text-accent underline">{{ dto.source.license }}</a>)<template v-if="stand"> · {{ stand }}</template>
    </p>
  </section>
</template>
