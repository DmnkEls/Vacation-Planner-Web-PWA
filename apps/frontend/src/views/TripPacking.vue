<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type PackingItemDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';

const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const items = ref<PackingItemDto[]>([]);
const text = ref('');
const loadError = ref<string | null>(null);
const act = useAction();

const done = computed(() => items.value.filter((i) => i.checked).length);
const percent = computed(() => (items.value.length ? Math.round((done.value / items.value.length) * 100) : 0));

async function load() {
  try {
    items.value = await api.listPacking(tripId);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

const add = () => act.run(async () => {
  const t = text.value.trim();
  if (!t) return;
  items.value.push(await api.addPacking(tripId, t));
  text.value = '';
});
const toggle = (i: PackingItemDto) => act.run(async () => {
  i.checked = (await api.togglePacking(tripId, i.id)).checked;
});
const remove = (i: PackingItemDto) => act.run(async () => {
  await api.removePacking(tripId, i.id);
  items.value = items.value.filter((x) => x.id !== i.id);
});
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div v-if="items.length" class="card mt-5 p-5">
      <p class="num text-[1.75rem] font-bold leading-none">{{ done }} <span class="text-muted">von {{ items.length }}</span></p>
      <p class="row-sub mt-1">eingepackt</p>
      <div class="progress mt-3" role="progressbar" aria-label="Fortschritt beim Packen" :aria-valuenow="percent" aria-valuemin="0" aria-valuemax="100"><div :style="{ width: percent + '%' }"></div></div>
    </div>

    <p class="section-label">Packliste</p>
    <ul class="group">
      <li v-for="i in items" :key="i.id" class="flex items-center">
        <button class="row min-w-0 flex-1 text-left active:bg-fill" :disabled="!detail.canEdit" :aria-pressed="i.checked" @click="toggle(i)">
          <span class="flex h-[22px] w-[22px] shrink-0 items-center justify-center rounded-full border-[1.5px]" :class="i.checked ? 'border-accent bg-accent' : 'border-muted/50'">
            <svg v-if="i.checked" width="12" height="10" viewBox="0 0 12 10" fill="none" aria-hidden="true"><path d="M1 5l3.5 3.5L11 1.5" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
          </span>
          <span class="truncate" :class="i.checked ? 'text-muted line-through' : ''">{{ i.text }}</span>
        </button>
        <button v-if="detail.canEdit" class="btn-plain shrink-0 !text-danger" :aria-label="`${i.text} entfernen`" @click="remove(i)">Entfernen</button>
      </li>
      <li v-if="!items.length" class="row row-sub">Noch nichts auf der Liste</li>
      <li v-if="detail.canEdit" class="flex items-center">
        <input v-model="text" aria-label="Neuer Eintrag" placeholder="Neuer Eintrag" class="field" @keyup.enter="add" />
        <button class="btn-plain shrink-0 font-semibold" :disabled="act.pending.value || !text.trim()" @click="add">Hinzufügen</button>
      </li>
    </ul>
    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
  </div>
</template>
