<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
import { googleMapsPlaceUrl } from '../lib/maps';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { api, type SightDto, type SightItemDto, type SightProfileDto, type PlaceDescriptionDto, type SightTrait, type WikiSummaryDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import InfoTip from './InfoTip.vue';
import { checkedActivity, initialDay, tripDays } from '../lib/activities';
import { titleWithTranslation } from '../lib/placeNames';
import { WEEKDAYS_SHORT } from '../lib/calendar';
import { parseIsoDate, todayIso } from '../lib/format';
import { openingHoursLines } from '../lib/openingHours';
import {
  adoptedLabel, formatDistance, openLabel, openState, restaurantErrorMessage, restaurantStand, restaurantStatusText,
} from '../lib/restaurants';
import {
  languageCount, defaultSightFilter, indoorFirst, isRainy, presentTraits, profileRequests, TRAIT_LABELS, withTrait, sightActivity, sightInfoUrl, sightQuery, sightTags, SIGHT_RADII, type SightFilter,
} from '../lib/sights';

// Orte für Aktivitäten im Umkreis (#109): Museen, Aussichtspunkte, Parks, Strände, Tempel … rund um die Unterkunft.
// Gleicher Ablauf wie die Restaurantliste: Das Backend holt bei OpenStreetMap und bewahrt einen Tag; beim ersten
// Mal kommt „loading“, dann fragen wir nach retryAfterSeconds erneut. Filter und Sortierung rechnet das Backend.
const emit = defineEmits<{ adopted: [] }>();
const props = defineProps<{
  tripId: string;
  lat: number;
  lon: number;
  start?: string | null;
  end?: string | null;
  currency: string;
  /** Wofür die Liste steht – „diese Unterkunft“ (Standard) oder das Reiseziel. */
  around?: string;
  /** Vorgeschlagener Tag beim Übernehmen, sonst der erste Reisetag. */
  day?: string | null;
}>();

const filter = ref<SightFilter>(defaultSightFilter());
const dto = ref<SightDto | null>(null);
const error = ref<string | null>(null);
let seq = 0;
let timer: ReturnType<typeof setTimeout> | undefined;

async function load() {
  const mine = ++seq;
  clearTimeout(timer);
  error.value = null;
  try {
    const result = await api.findSights(sightQuery(props.lat, props.lon, filter.value));
    if (mine !== seq) return;
    dto.value = result;
    if (result.status !== 'loading') void loadProfiles(result.items);
    if (result.status === 'loading') {
      timer = setTimeout(load, Math.max(1, result.retryAfterSeconds ?? 3) * 1000);
    }
  } catch (e) {
    if (mine !== seq) return;
    dto.value = null;
    error.value = restaurantErrorMessage(e);
  }
}

// Regen heute (#109): Dann stehen Orte drinnen oben – nur bei „Nächste zuerst“, die Vorhersage kommt vom Backend.
const rainy = ref(false);
async function loadRain() {
  try {
    const today = todayIso();
    const forecast = await api.dailyForecast(props.lat, props.lon, today, today);
    rainy.value = isRainy(forecast.days[0]);
  } catch {
    rainy.value = false; // ohne Vorhersage bleibt es bei der Entfernung
  }
}

onMounted(() => {
  void load();
  void loadRain();
});
watch(() => [props.lat, props.lon, JSON.stringify(filter.value)], load);
onBeforeUnmount(() => {
  seq++;
  clearTimeout(timer);
});

// Steckbriefe (#112): Das Laden der Liste liest nur vorhandene Steckbriefe. Angefordert wird einer nur, wenn die
// Person den Ort selbst öffnet – sonst entstanden beim Aufklappen 25 Aufträge auf einmal (NAS-Bericht, Punkt 1).
// Fehler sind still – die Liste funktioniert auch ohne.
const profiles = ref(new Map<string, SightProfileDto>());
const trait = ref<SightTrait | null>(null);
async function loadProfiles(list: SightItemDto[]) {
  if (!list.length) return;
  try {
    const found = await api.sightProfiles(list.map((s) => s.id));
    const next = new Map(profiles.value);
    found.forEach((p) => next.set(p.id, p));
    profiles.value = next;
  } catch {
    // ohne Steckbriefe weiter
  }
}
async function requestProfile(s: SightItemDto) {
  if (profiles.value.has(s.id)) return;
  try {
    await api.requestSightProfiles(profileRequests([s]));
    await loadProfiles([s]);
  } catch {
    // ohne Steckbrief weiter
  }
}
const traits = computed(() => presentTraits(profiles.value.values()));
function profileOf(id: string): SightProfileDto | null {
  const p = profiles.value.get(id);
  return p && p.status === 'OK' ? p : null;
}

const rainFirst = computed(() => rainy.value && filter.value.sort === 'distance' && filter.value.setting !== 'outdoor');
const items = computed(() => withTrait(
  rainFirst.value ? indoorFirst(dto.value?.items ?? []) : dto.value?.items ?? [], profiles.value, trait.value));
const categories = computed(() => dto.value?.categories ?? []);
const statusText = computed(() => restaurantStatusText(dto.value));
const stand = computed(() => (dto.value ? restaurantStand(dto.value) : null));

function toggle(key: 'openOnly' | 'freeOnly') {
  filter.value = { ...filter.value, [key]: !filter.value[key] };
}

const TOGGLES = [
  { key: 'openOnly', label: 'Jetzt geöffnet' },
  { key: 'freeOnly', label: 'Kostenlos' },
] as const;

// Kurzinfo aus Wikipedia (#117): nur auf Tipp und nur für Orte mit Wikidata-Eintrag; einmal geladen bleibt sie hier.
type Info = { state: 'loading' } | { state: 'ok'; summary: WikiSummaryDto; source: PlaceDescriptionDto['source'] } | { state: 'none' } | { state: 'error' };
const infos = ref(new Map<string, Info>());
const infoOpen = ref(new Set<string>());

function sourceOf(id: string): PlaceDescriptionDto['source'] | null {
  const info = infos.value.get(id);
  return info?.state === 'ok' ? info.source : null;
}

function summaryOf(id: string): WikiSummaryDto | null {
  const info = infos.value.get(id);
  return info?.state === 'ok' ? info.summary : null;
}

function infoId(s: SightItemDto): string {
  return `info-${s.id.replace(/[^a-z0-9]/gi, '-')}`;
}

async function toggleInfo(s: SightItemDto) {
  if (!infoOpen.value.has(s.id)) void requestProfile(s);
  const open = new Set(infoOpen.value);
  if (open.has(s.id)) {
    open.delete(s.id);
    infoOpen.value = open;
    return;
  }
  open.add(s.id);
  infoOpen.value = open;
  const known = infos.value.get(s.id);
  if (known && known.state !== 'error') return;
  infos.value = new Map(infos.value).set(s.id, { state: 'loading' });
  let next: Info;
  try {
    if (s.wikidata) {
      const summary = await api.wikiSummary(s.wikidata);
      next = summary ? { state: 'ok', summary, source: 'wikipedia' } : { state: 'none' };
    } else {
      // ohne Wikidata: Wikivoyage oder ein Satz aus den Tags (#213)
      const d = await api.placeDescription({ name: s.name, category: s.categoryLabel });
      next = { state: 'ok', source: d.source, summary: { wikidata: '', title: s.name, extract: d.text, language: d.language, url: d.url ?? '', languages: 0, license: d.license ?? '' } };
    }
  } catch {
    next = { state: 'error' };
  }
  infos.value = new Map(infos.value).set(s.id, next);
}

// Übernehmen in den Tagesplan (#23) wie bei den Restaurants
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

function toggleAdopt(s: SightItemDto) {
  adoptError.value = null;
  if (adopting.value === s.id) {
    adopting.value = null;
    return;
  }
  adoptDate.value = props.day ?? initialDay(days.value, [], todayIso()) ?? '';
  adoptTime.value = '';
  adopting.value = s.id;
}

async function adopt(s: SightItemDto) {
  if (!adoptDate.value) {
    adoptError.value = 'Die Reise hat noch keinen Zeitraum – erst Start und Ende festlegen, dann lässt sich der Ort einem Tag zuordnen.';
    return;
  }
  saving.value = true;
  adoptError.value = null;
  try {
    const form = sightActivity(s, adoptDate.value, adoptTime.value, props.currency);
    form.title = await titleWithTranslation(s.name, s.readableName);
    const input = checkedActivity(form, props.currency);
    await api.addActivity(props.tripId, input);
    adopted.value = new Map(adopted.value).set(s.id, { date: input.date, time: adoptTime.value });
    emit('adopted'); // Tagesplan darüber neu laden, sonst erscheint der Eintrag erst nach einem Reload
    adopting.value = null;
  } catch (e) {
    adoptError.value = (e as Error)?.message || 'Der Ort konnte nicht übernommen werden.';
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <section class="mt-5" aria-label="Unternehmungen in der Nähe">
    <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Unternehmungen in der Nähe<InfoTip term="sights" /></p>
    <p class="row-sub">Museen, Aussichtspunkte, Parks, Strände, Tempel und mehr rund um {{ around ?? 'diese Unterkunft' }}.</p>

    <div class="mt-3 grid grid-cols-2 gap-2">
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Umkreis</span>
        <select v-model.number="filter.radius" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Umkreis">
          <option v-for="r in SIGHT_RADII" :key="r" :value="r">{{ formatDistance(r) }}</option>
        </select>
      </label>
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Art</span>
        <select v-model="filter.category" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Art des Orts">
          <option :value="null">Alle</option>
          <option v-for="c in categories" :key="c.code" :value="c.code">{{ c.label }} ({{ c.count }})</option>
        </select>
      </label>
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Lage</span>
        <select v-model="filter.setting" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Drinnen oder draußen">
          <option :value="null">Egal</option>
          <option value="indoor">Drinnen</option>
          <option value="outdoor">Draußen</option>
        </select>
      </label>
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Sortierung</span>
        <select v-model="filter.sort" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Sortierung">
          <option value="distance">Nächste zuerst</option>
          <option value="known">Bekannte zuerst</option>
        </select>
      </label>
    </div>
    <div class="mt-2 flex flex-wrap gap-2" role="group" aria-label="Weitere Filter">
      <button
        v-for="t in TOGGLES"
        :key="t.key"
        type="button"
        class="chip-btn"
        :class="{ active: filter[t.key] }"
        :aria-pressed="filter[t.key]"
        @click="toggle(t.key)"
      >{{ t.label }}</button>
    </div>
    <div v-if="traits.length" class="mt-2 flex flex-wrap gap-2" role="group" aria-label="Merkmale">
      <button
        v-for="t in traits"
        :key="t"
        type="button"
        class="chip-btn"
        :class="{ active: trait === t }"
        :aria-pressed="trait === t"
        @click="trait = trait === t ? null : t"
      >{{ TRAIT_LABELS[t] }}</button>
    </div>

    <p v-if="rainFirst && items.length" class="row-sub mt-3">Heute ist Regen angesagt – Orte drinnen stehen oben.</p>
    <p v-if="statusText" class="row-sub mt-3" role="status">{{ statusText }}</p>

    <div v-if="error" class="card mt-3 p-4">
      <p class="error-text">{{ error }}</p>
      <button type="button" class="btn btn-tinted btn-block mt-3" @click="load">Erneut versuchen</button>
    </div>
    <p v-else-if="dto?.status === 'ready' && !items.length" class="row-sub mt-3">
      Nichts Passendes in diesem Umkreis – größeren Umkreis wählen oder einen Filter lösen.
    </p>
    <ul v-else-if="items.length" class="mt-3 grid gap-2" aria-label="Gefundene Orte">
      <li v-for="s in items" :key="s.id" class="card !p-4">
        <div class="flex items-baseline justify-between gap-3">
          <p class="min-w-0 font-semibold">{{ s.readableName ?? s.name }}<span v-if="s.readableName" class="row-sub block font-normal">{{ s.name }}</span></p>
          <span class="num shrink-0 text-muted">{{ formatDistance(s.distanceM) }}</span>
        </div>
        <p class="row-sub">{{ s.categoryLabel }}<template v-if="s.languages"> · Wikipedia in {{ languageCount(s.languages) }}</template><template v-else-if="s.known"> · bekannt</template></p>
        <p class="mt-1 flex flex-wrap items-center gap-1">
          <span v-for="tag in sightTags(s)" :key="tag" class="chip">{{ tag }}</span>
          <span v-if="s.openingHours || s.openNow !== null" class="chip" :class="openState(s) === 'open' ? 'chip-accent' : ''">{{ openLabel(s) }}</span>
        </p>
        <template v-if="profileOf(s.id)">
          <!-- Die aufgeklappte Kurzinfo zeigt denselben Wikipedia-Text – außer er ist übersetzt, dann steht dort das Original -->
          <p v-if="profileOf(s.id)!.description && (profileOf(s.id)!.translated || !infoOpen.has(s.id))" class="mt-1 text-[0.9375rem]">
            {{ profileOf(s.id)!.description }}
            <a v-if="profileOf(s.id)!.sourceUrl" :href="profileOf(s.id)!.sourceUrl!" target="_blank" rel="noopener noreferrer" class="row-sub underline">{{ profileOf(s.id)!.translated ? '(Wikipedia, maschinell übersetzt)' : '(Wikipedia)' }}</a>
          </p>
          <p v-if="profileOf(s.id)!.traits.length || profileOf(s.id)!.duration" class="mt-1 flex flex-wrap gap-1">
            <span v-for="t in profileOf(s.id)!.traits" :key="t" class="chip">{{ TRAIT_LABELS[t] }}</span>
            <span v-if="profileOf(s.id)!.duration" class="chip">≈ {{ profileOf(s.id)!.duration }}</span>
          </p>
        </template>
        <p v-if="s.openingHours" class="row-sub mt-1 whitespace-pre-line">{{ openingHoursLines(s.openingHours) }}</p>
        <p v-if="s.address" class="row-sub mt-1">{{ s.address }}</p>
        <p class="mt-1 flex flex-wrap gap-x-4">
          <a
            :href="googleMapsPlaceUrl(s.name, s.latitude, s.longitude)"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex min-h-[44px] items-center text-accent underline"
            :aria-label="`${s.name} in Google Maps öffnen`"
          >Google Maps <span aria-hidden="true">↗</span></a>
          <a
            v-if="s.website"
            :href="s.website"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex min-h-[44px] items-center text-accent underline"
            :aria-label="`Website von ${s.name} öffnen`"
          >Website <span aria-hidden="true">↗</span></a>
          <button
            type="button"
            class="inline-flex min-h-[44px] items-center text-accent underline"
            :aria-expanded="infoOpen.has(s.id)"
            :aria-controls="infoId(s)"
            @click="toggleInfo(s)"
          >{{ infoOpen.has(s.id) ? 'Kurzinfo ausblenden' : 'Kurzinfo' }}</button>
        </p>
        <div v-if="infoOpen.has(s.id)" :id="infoId(s)" class="mt-1 rounded-[var(--radius-card)] bg-canvas p-3" aria-live="polite">
          <template v-if="summaryOf(s.id)">
            <p class="text-[0.9375rem]" :lang="summaryOf(s.id)!.language">{{ summaryOf(s.id)!.extract }}</p>
            <p v-if="sourceOf(s.id) === 'wikipedia'" class="row-sub mt-1">
              <a
                :href="summaryOf(s.id)!.url"
                target="_blank"
                rel="noopener noreferrer"
                class="text-accent underline"
              >Wikipedia</a> · {{ summaryOf(s.id)!.license }} · Artikel in {{ languageCount(summaryOf(s.id)!.languages) }}
            </p>
            <p v-else-if="sourceOf(s.id) === 'wikivoyage'" class="row-sub mt-1">
              <a :href="summaryOf(s.id)!.url" target="_blank" rel="noopener noreferrer" class="text-accent underline">Wikivoyage</a> · {{ summaryOf(s.id)!.license }}
            </p>
            <p v-else class="row-sub mt-1">Aus den Angaben zum Ort – kein Artikel gefunden.</p>
          </template>
          <p v-else-if="infos.get(s.id)?.state === 'none'" class="row-sub">
            Kein deutscher oder englischer Wikipedia-Artikel.
            <a v-if="sightInfoUrl(s)" :href="sightInfoUrl(s)!" target="_blank" rel="noopener noreferrer" class="text-accent underline">Bei Wikidata ansehen</a>
          </p>
          <p v-else-if="infos.get(s.id)?.state === 'error'" class="row-sub">Wikipedia ist gerade nicht erreichbar – später noch einmal tippen.</p>
          <RouteLoader v-else size="sm" label="Wird geladen …" />
        </div>

        <div v-if="canEdit && adopting === s.id" class="mt-3 rounded-[var(--radius-card)] bg-canvas p-3">
          <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Reisetag</span>
              <select v-model="adoptDate" class="field" aria-label="Reisetag für den Ort">
                <option v-for="d in days" :key="d" :value="d">{{ dayLabel(d) }}</option>
              </select>
            </label>
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Uhrzeit (optional)</span>
              <input v-model="adoptTime" class="field" type="time" />
            </label>
          </div>
          <p v-if="!days.length" class="row-sub mt-1">
            Die Reise hat noch keinen Zeitraum – erst Start und Ende festlegen, dann lässt sich der Ort einem Tag zuordnen.
          </p>
          <p v-if="adoptError" class="error-text mt-2" role="alert">{{ adoptError }}</p>
          <div class="mt-3 flex flex-wrap gap-2">
            <button type="button" class="btn btn-primary" :disabled="saving || !adoptDate" @click="adopt(s)">
              {{ saving ? 'Wird übernommen …' : adoptTime ? 'In den Tagesplan übernehmen' : 'Als Idee übernehmen' }}
            </button>
            <button type="button" class="btn btn-tinted" :disabled="saving" @click="adopting = null">Abbrechen</button>
          </div>
        </div>
        <p v-else-if="canEdit && adopted.get(s.id)" class="row-sub mt-2" role="status">
          <span aria-hidden="true">✓ </span>{{ adoptedLabel(adopted.get(s.id)!.date, adopted.get(s.id)!.time) }} –
          <RouterLink
            :to="`/trips/${tripId}/activities?date=${adopted.get(s.id)!.date}`"
            class="text-accent underline whitespace-nowrap"
          >im Tagesplan ansehen</RouterLink>
        </p>
        <button
          v-else-if="canEdit"
          type="button"
          class="btn btn-tinted btn-block mt-2"
          :aria-label="`${s.name} für einen Tag übernehmen`"
          @click="toggleAdopt(s)"
        >Für einen Tag übernehmen</button>
      </li>
    </ul>

    <p v-if="dto" class="row-sub mt-2">
      {{ dto.source.attribution }} (<a :href="dto.source.url" target="_blank" rel="noopener noreferrer" class="text-accent underline">{{ dto.source.license }}</a>)<template v-if="stand"> · {{ stand }}</template>
    </p>
  </section>
</template>
