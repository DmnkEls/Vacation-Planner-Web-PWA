<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
// Vorlage an eine Packliste anhängen (#50): listet die eigenen Vorlagen; ein Tipp hängt sie an. Gibt es noch keine,
// führt der Knopf zur Verwaltung. Das Anklicken meldet die View, die das Anhängen macht (Fehler bleiben dort sichtbar).
import type { PackingTemplateDto } from '../api/client';
import { itemCountLabel, templatePreview } from '../lib/packingTemplates';
import Sheet from './Sheet.vue';

defineProps<{ templates: PackingTemplateDto[]; loading?: boolean; pending?: boolean; error?: string | null }>();
const emit = defineEmits<{ pick: [id: string]; manage: []; close: [] }>();
</script>

<template>
  <Sheet title="Vorlage anhängen" @close="emit('close')">
    <p v-if="error" role="alert" class="error-text !mx-0">{{ error }}</p>
    <RouteLoader v-if="loading" size="sm" class="mt-2" />
    <template v-else-if="templates.length">
      <p class="row-sub mt-1">Was schon auf der Liste steht, wird übersprungen.</p>
      <ul class="group mt-3">
        <li v-for="t in templates" :key="t.id">
          <button type="button" class="row w-full text-left active:bg-fill" :disabled="pending" @click="emit('pick', t.id)">
            <div class="min-w-0 flex-1">
              <p class="font-medium">{{ t.name }}</p>
              <p class="row-sub truncate">{{ itemCountLabel(t.items.length) }}<template v-if="t.items.length"> · {{ templatePreview(t) }}</template></p>
            </div>
            <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
              <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
          </button>
        </li>
      </ul>
      <button type="button" class="btn-plain btn-block mt-3" @click="emit('manage')">Vorlagen verwalten</button>
    </template>
    <template v-else>
      <p class="row-sub mt-2">Noch keine Vorlagen. Eine Vorlage ist eine Packliste, die du an beliebig viele Reisen anhängst.</p>
      <button type="button" class="btn btn-tinted btn-block mt-4" @click="emit('manage')">Vorlage anlegen</button>
    </template>
  </Sheet>
</template>
