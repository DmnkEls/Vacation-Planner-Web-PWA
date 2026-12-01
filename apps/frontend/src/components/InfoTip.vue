<script setup lang="ts">
// Info-Kreis (#51): kleiner Kreis neben einem Begriff. Beim Überfahren mit der Maus, beim Antippen und beim
// Anspringen mit der Tastatur erscheint die Kurz-Erklärung darunter. Der Text bleibt im Fluss (innerhalb der
// Karte, unter dem Begriff) und schwebt nie über einem Rand. Es ist immer nur ein Kreis offen (lib/infoTip.ts).
import { computed, onBeforeUnmount, ref } from 'vue';
import { helpTexts, type HelpKey } from '../lib/helpTexts';
import { claimOpen, nextTipId, releaseOpen } from '../lib/infoTip';

const props = defineProps<{ term: HelpKey }>();
const entry = computed(() => helpTexts[props.term]);
// Feste Id je Kreis (einmal beim Einrichten vergeben), über aria-describedby mit dem Text verknüpft.
const id = `info-${props.term}-${nextTipId()}`;
const button = ref<HTMLButtonElement | null>(null);
const panel = ref<HTMLElement | null>(null);
const open = ref(false);

const CLOSE_DELAY = 180; // ms: Die Maus darf vom Kreis in den Text wandern, ohne dass er zuklappt.
const OPEN_GRACE = 400; // ms: Ein Antippen öffnet schon über den Fokus, der Klick direkt danach darf nicht wieder schließen.
let closeTimer: ReturnType<typeof setTimeout> | undefined;
let openedAt = 0;

function show() {
  clearTimeout(closeTimer);
  if (open.value) return;
  open.value = true;
  openedAt = Date.now();
  claimOpen(hide);
  document.addEventListener('pointerdown', outside, true);
  document.addEventListener('keydown', escape, true);
}

function hide() {
  clearTimeout(closeTimer);
  if (!open.value) return;
  open.value = false;
  releaseOpen(hide);
  document.removeEventListener('pointerdown', outside, true);
  document.removeEventListener('keydown', escape, true);
}

function closeSoon() {
  clearTimeout(closeTimer);
  closeTimer = setTimeout(hide, CLOSE_DELAY);
}

function stay() {
  clearTimeout(closeTimer);
}

// Nur die Maus öffnet und schließt über das Betreten und Verlassen. Ein Antippen schickt hinterher
// künstliche „Maus verlässt“-Ereignisse (pointerType touch) – die dürfen den Text nicht zuklappen.
const isMouse = (event: PointerEvent) => event.pointerType !== 'touch' && event.pointerType !== 'pen';
function enter(event: PointerEvent) {
  if (isMouse(event)) show();
}
function leave(event: PointerEvent) {
  if (isMouse(event)) closeSoon();
}
function stayHere(event: PointerEvent) {
  if (isMouse(event)) stay();
}

function onClick() {
  if (open.value && Date.now() - openedAt < OPEN_GRACE) return;
  if (open.value) hide();
  else show();
}

/** Antippen außerhalb von Kreis und Text schließt. */
function outside(event: Event) {
  const target = event.target as Node | null;
  if (target && (button.value?.contains(target) || panel.value?.contains(target))) return;
  hide();
}

/** Esc schließt nur den Kreis – ein darüberliegendes Sheet bleibt offen (Event wird nicht weitergereicht). */
function escape(event: KeyboardEvent) {
  if (event.key !== 'Escape') return;
  event.stopPropagation();
  hide();
}

onBeforeUnmount(hide);
</script>

<template>
  <button
    ref="button"
    type="button"
    class="info-tip"
    :aria-label="`Erklärung zu ${entry.term}`"
    :aria-describedby="id"
    :aria-controls="id"
    :aria-expanded="open"
    @focus="show"
    @blur="closeSoon"
    @click.stop="onClick"
    @pointerenter="enter"
    @pointerleave="leave"
  >
    <span aria-hidden="true">i</span>
  </button>
  <span
    v-show="open"
    :id="id"
    ref="panel"
    class="info-tip-text basis-full"
    @pointerenter="stayHere"
    @pointerleave="leave"
  >{{ entry.text }}</span>
</template>
