<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
import RouteLoader from '../components/RouteLoader.vue';
// Packlisten-Vorlagen (#50, ADR-0026): private Listen, die man an Reisen anhängt – anlegen, umbenennen, löschen,
// Einträge ergänzen, umbenennen, entfernen, umsortieren und als „Standard für neue Reisen“ festlegen.
// Das Pflegen braucht eine Verbindung (der Server vergibt die IDs, ADR-0013).
import { computed, onMounted, ref } from 'vue';
import { api, type PackingTemplateDto, type PackingTemplateItemDto } from '../api/client';
import { sortTemplates } from '../lib/listOrder';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import {
  MAX_TEMPLATE_ITEM_TEXT, MAX_TEMPLATE_NAME, itemCountLabel, movedItemOrder, templatePreview,
} from '../lib/packingTemplates';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import InfoTip from '../components/InfoTip.vue';
import TextPromptSheet from '../components/TextPromptSheet.vue';

const templates = ref<PackingTemplateDto[]>([]);
const defaults = ref<string[]>([]);
const loaded = ref(false);
const loadError = ref<string | null>(null);
const act = useAction();
/** Eigener Ladezustand für den Standard-Schalter, damit die Liste dabei nicht sperrt. */
const toggle = useAction();

const selectedId = ref<string | null>(null);
const selected = computed(() => templates.value.find((t) => t.id === selectedId.value) ?? null);
const isDefault = (t: PackingTemplateDto) => defaults.value.includes(t.id);

/** Auswahlfenster: neue Vorlage, Vorlage umbenennen, Eintrag hinzufügen oder umbenennen. */
type Prompt =
  | { kind: 'create' }
  | { kind: 'rename'; template: PackingTemplateDto }
  | { kind: 'item'; template: PackingTemplateDto; item?: PackingTemplateItemDto };
const prompt = ref<Prompt | null>(null);
const promptTitle = computed(() => {
  const p = prompt.value;
  if (!p) return '';
  if (p.kind === 'create') return 'Vorlage anlegen';
  if (p.kind === 'rename') return 'Vorlage umbenennen';
  return p.item ? 'Eintrag umbenennen' : 'Eintrag hinzufügen';
});
const promptLabel = computed(() => (prompt.value?.kind === 'item' ? 'Eintrag' : 'Name der Vorlage'));
const promptInitial = computed(() => {
  const p = prompt.value;
  if (p?.kind === 'rename') return p.template.name;
  if (p?.kind === 'item') return p.item?.text ?? '';
  return '';
});

const toDelete = ref<PackingTemplateDto | null>(null);
const del = useAction();
const newText = ref('');

const openRename = (t: PackingTemplateDto) => { prompt.value = { kind: 'rename', template: t }; };
const openItem = (t: PackingTemplateDto, item?: PackingTemplateItemDto) => { prompt.value = { kind: 'item', template: t, item }; };

async function load() {
  try {
    const [list, settings] = await Promise.all([api.listPackingTemplates(), api.getPackingTemplateSettings()]);
    templates.value = sortTemplates(list);
    defaults.value = settings.defaultTemplateIds;
    loadError.value = null;
    loaded.value = true;
    if (selectedId.value && !list.some((t) => t.id === selectedId.value)) selectedId.value = null;
    if (!selectedId.value && list.length) selectedId.value = list[0].id;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

const savePrompt = (value: string) => act.run(async () => {
  const p = prompt.value;
  if (!p) return;
  if (p.kind === 'create') {
    selectedId.value = (await api.createPackingTemplate(value)).id;
  } else if (p.kind === 'rename') {
    await api.renamePackingTemplate(p.template.id, value);
  } else if (p.item) {
    await api.renamePackingTemplateItem(p.template.id, p.item.id, value);
  } else {
    await api.addPackingTemplateItem(p.template.id, value);
  }
  prompt.value = null;
  await load();
});

const addQuick = () => act.run(async () => {
  const t = newText.value.trim();
  if (!t || !selected.value) return;
  await api.addPackingTemplateItem(selected.value.id, t);
  newText.value = '';
  await load();
});

const move = (item: PackingTemplateItemDto, delta: -1 | 1) => act.run(async () => {
  if (!selected.value) return;
  const ids = movedItemOrder(selected.value.items, item.id, delta);
  if (!ids) return;
  await api.orderPackingTemplateItems(selected.value.id, ids);
  await load();
});

const removeItem = (item: PackingTemplateItemDto) => act.run(async () => {
  if (!selected.value) return;
  await api.removePackingTemplateItem(selected.value.id, item.id);
  await load();
});

const setDefault = (t: PackingTemplateDto, on: boolean) => toggle.run(async () => {
  const next = on ? [...defaults.value, t.id] : defaults.value.filter((id) => id !== t.id);
  defaults.value = (await api.updatePackingTemplateSettings(next)).defaultTemplateIds;
});

const confirmDelete = () => del.run(async () => {
  if (!toDelete.value) return;
  await api.removePackingTemplate(toDelete.value.id);
  toDelete.value = null;
  await load();
});
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" class="lg:hidden" />
    <div class="flex flex-wrap items-end justify-between gap-x-3 gap-y-2 px-1">
      <h1 class="large-title">Packlisten-Vorlagen</h1>
      <button type="button" class="btn btn-tinted hit-44 mb-1 !min-h-[36px] !px-4 !text-[0.9375rem]" @click="prompt = { kind: 'create' }">+ Neu</button>
    </div>
    <p class="row-sub mt-1 flex flex-wrap items-center gap-x-1.5 px-1">Packlisten, die du an Reisen anhängst<InfoTip term="packingTemplates" /></p>

    <p v-if="loadError" class="error-text mt-4">{{ loadError }}</p>
    <RouteLoader v-else-if="!loaded" class="mt-8" />
    <div v-else-if="!templates.length" class="mt-12 px-6 text-center">
      <p class="text-[1.375rem] font-semibold">Noch keine Vorlagen</p>
      <p class="row-sub mx-auto mt-1 max-w-xs text-[0.9375rem]">Lege eine Packliste an, die du immer wieder brauchst – zum Beispiel fürs Camping oder fürs Handgepäck.</p>
      <button type="button" class="btn btn-primary mt-6" @click="prompt = { kind: 'create' }">Erste Vorlage anlegen</button>
    </div>

    <template v-else>
      <ul class="group mt-4">
        <li v-for="t in templates" :key="t.id" class="flex items-center">
          <button
            type="button"
            class="row min-w-0 flex-1 text-left active:bg-fill"
            :aria-pressed="t.id === selectedId"
            @click="selectedId = t.id"
          >
            <div class="min-w-0 flex-1">
              <p class="font-medium">{{ t.name }}</p>
              <p class="row-sub truncate">{{ itemCountLabel(t.items.length) }}<template v-if="t.items.length"> · {{ templatePreview(t) }}</template></p>
            </div>
          </button>
          <button
            type="button"
            class="btn-plain shrink-0"
            :class="isDefault(t) ? 'font-semibold text-accent' : ''"
            :aria-pressed="isDefault(t)"
            :aria-label="`${isDefault(t) ? 'Standard' : 'Als Standard setzen'}: ${t.name}`"
            :disabled="toggle.pending.value"
            @click="setDefault(t, !isDefault(t))"
          ><span aria-hidden="true">{{ isDefault(t) ? '★' : '☆' }}</span> {{ isDefault(t) ? 'Standard' : 'Als Standard setzen' }}</button>
        </li>
      </ul>
      <!-- Text und Kreis in einem Inline-Verbund: Bei mehrzeiligem Hinweis bleibt der Kreis hinter dem letzten Wort statt allein darunter zu stehen. -->
      <p class="row-sub mt-1 px-1"><span>Standard-Vorlagen landen automatisch auf der Packliste neuer Reisen&nbsp;<InfoTip term="packingTemplateDefault" /></span></p>

      <template v-if="selected">
        <p class="section-label mt-6">Einträge in „{{ selected.name }}“</p>
        <div class="-ml-2 mt-2 flex flex-wrap gap-1">
          <button type="button" class="btn-plain" :disabled="act.pending.value" @click="openRename(selected)">Umbenennen</button>
          <button type="button" class="btn-plain !text-danger" :disabled="act.pending.value" @click="toDelete = selected">Vorlage löschen</button>
        </div>

        <ul class="group mt-2">
          <li v-for="(item, index) in selected.items" :key="item.id" class="flex items-center gap-1 px-4 py-1">
            <button
              type="button"
              class="min-h-[44px] min-w-0 flex-1 truncate text-left"
              :aria-label="`${item.text} umbenennen`"
              :disabled="act.pending.value"
              @click="openItem(selected, item)"
            >{{ item.text }}</button>
            <button type="button" class="btn-plain min-w-[44px] shrink-0 !px-2" :aria-label="`${item.text} in der Vorlage nach oben`" :disabled="act.pending.value || index === 0" @click="move(item, -1)">↑</button>
            <button type="button" class="btn-plain min-w-[44px] shrink-0 !px-2" :aria-label="`${item.text} in der Vorlage nach unten`" :disabled="act.pending.value || index >= selected.items.length - 1" @click="move(item, 1)">↓</button>
            <button type="button" class="btn-plain shrink-0 !px-2 !text-danger" :aria-label="`${item.text} aus der Vorlage entfernen`" :disabled="act.pending.value" @click="removeItem(item)">Entfernen</button>
          </li>
          <li v-if="!selected.items.length" class="row row-sub">Noch keine Einträge – füge unten den ersten hinzu.</li>
          <li class="flex items-center">
            <input v-model="newText" aria-label="Neuer Eintrag" placeholder="Neuer Eintrag" class="field field-plain" :maxlength="MAX_TEMPLATE_ITEM_TEXT" @keyup.enter="addQuick" />
            <button type="button" class="btn-plain shrink-0 font-semibold" :disabled="act.pending.value || !newText.trim()" @click="addQuick">Hinzufügen</button>
          </li>
        </ul>
        <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
      </template>
    </template>

    <TextPromptSheet
      v-if="prompt"
      :title="promptTitle"
      :label="promptLabel"
      :initial="promptInitial"
      :confirm-label="prompt.kind === 'item' && !prompt.item ? 'Hinzufügen' : 'Speichern'"
      :max-length="prompt.kind === 'item' ? MAX_TEMPLATE_ITEM_TEXT : MAX_TEMPLATE_NAME"
      :placeholder="prompt.kind === 'item' ? 'z. B. Zahnbürste' : 'z. B. Camping, Handgepäck'"
      :pending="act.pending.value"
      :error="act.error.value"
      @save="savePrompt"
      @close="prompt = null"
    />
    <ConfirmSheet
      v-if="toDelete"
      title="Vorlage löschen?"
      :message="`„${toDelete.name}“ wird gelöscht. Packlisten von Reisen, an denen sie hing, bleiben unverändert.`"
      confirm-label="Löschen"
      :pending="del.pending.value"
      :error="del.error.value"
      @confirm="confirmDelete"
      @close="toDelete = null"
    />
  </section>
</template>
