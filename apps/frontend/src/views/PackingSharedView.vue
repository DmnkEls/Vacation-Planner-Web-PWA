<script setup lang="ts">
// Packliste über einen geteilten Link (#211). Lesen, abhaken, hinzufügen und löschen wie in der Reise selbst,
// ohne Zugriff auf die übrigen Daten der Reise.
import { computed, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type PackingItemDto } from '../api/client';
import { useAction } from '../lib/useAction';

const route = useRoute();
const token = String(route.params.token);
const items = ref<PackingItemDto[]>([]);
const text = ref('');
const loadError = ref<string | null>(null);
const act = useAction();

const done = computed(() => items.value.filter((i) => i.checked).length);

async function load() {
  try {
    items.value = await api.sharedPacking(token);
    loadError.value = null;
  } catch {
    loadError.value = 'Dieser Link ist nicht mehr gültig oder die Packliste ist nicht erreichbar.';
  }
}

async function add() {
  const value = text.value.trim();
  if (!value) return;
  await act.run(async () => {
    await api.addSharedPacking(token, value);
    text.value = '';
    await load();
  });
}

async function toggle(item: PackingItemDto) {
  await act.run(async () => {
    await api.toggleSharedPacking(token, item.id);
    await load();
  });
}

async function remove(item: PackingItemDto) {
  await act.run(async () => {
    await api.removeSharedPacking(token, item.id);
    await load();
  });
}

onMounted(load);
</script>

<template>
  <div class="mx-auto max-w-xl p-4">
    <h1 class="text-[1.75rem] font-bold">Packliste</h1>
    <p v-if="loadError" class="mt-4 text-[0.9375rem] text-danger">{{ loadError }}</p>
    <template v-else>
      <p class="row-sub mt-1">{{ done }} von {{ items.length }} gepackt</p>
      <form class="mt-4 flex gap-2" @submit.prevent="add">
        <input v-model="text" class="field flex-1" maxlength="255" placeholder="Neuer Eintrag" aria-label="Neuer Eintrag" />
        <button type="submit" class="btn btn-primary" :disabled="act.pending.value || !text.trim()">Hinzufügen</button>
      </form>
      <p v-if="act.error.value" class="mt-2 text-[0.8125rem] text-danger">{{ act.error.value }}</p>
      <ul class="group mt-4">
        <li v-for="item in items" :key="item.id" class="flex items-center gap-3 px-4 py-3">
          <input type="checkbox" class="h-5 w-5" :checked="item.checked" :aria-label="item.text" :disabled="act.pending.value" @change="toggle(item)" />
          <span class="flex-1" :class="{ 'line-through opacity-50': item.checked }">{{ item.text }}</span>
          <button type="button" class="text-[0.9375rem] text-danger" :disabled="act.pending.value" @click="remove(item)">Entfernen</button>
        </li>
      </ul>
    </template>
  </div>
</template>
