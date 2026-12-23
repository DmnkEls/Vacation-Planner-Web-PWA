<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type InvitationDto, type ParticipantDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useMeStore } from '../stores/me';
import { useAction } from '../lib/useAction';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import InfoTip from '../components/InfoTip.vue';
import { formatDate } from '../lib/format';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const trips = useTripsStore();
const me = useMeStore();
const tripId = String(route.params.id);

const roleLabel = { OWNER: 'Besitzer', EDITOR: 'Bearbeiter', VIEWER: 'Betrachter' } as const;
const act = useAction();
const removing = ref<ParticipantDto | null>(null);
const inviting = ref(false);
const inviteRole = ref<'EDITOR' | 'VIEWER'>('VIEWER');
const invitation = ref<InvitationDto | null>(null);
const copied = ref(false);
const invite = useAction();

const link = () => (invitation.value ? `${window.location.origin}/join/${invitation.value.token}` : '');

// Aktive Links (#79): der Organisator sieht sie und kann sie zurückziehen
const activeLinks = ref<InvitationDto[]>([]);
const showLinks = computed(() => detail.isOwner && activeLinks.value.length > 0);
// Entfernen nur im Bearbeiten-Modus (#86)
const editing = ref(false);
const removable = () => detail.isOwner && detail.participants.some((p) => p.role !== 'OWNER');
const revoking = ref<InvitationDto | null>(null);
const revoke = useAction();
async function loadLinks() {
  if (!detail.isOwner) return;
  try { activeLinks.value = await api.listInvitations(tripId); } catch { activeLinks.value = []; }
}
watch(() => detail.isOwner, (owner) => { if (owner) void loadLinks(); }, { immediate: true });
async function confirmRevoke() {
  const i = revoking.value;
  if (!i) return;
  const ok = await revoke.run(async () => { await api.revokeInvitation(tripId, i.token); return true; });
  if (!ok) return;
  revoking.value = null;
  await loadLinks();
}

const changeRole = (p: ParticipantDto, role: 'EDITOR' | 'VIEWER') =>
  act.run(async () => { await api.changeRole(tripId, p.userId, role); await detail.reloadParticipants(); });

async function confirmRemove() {
  const p = removing.value;
  if (!p) return;
  const selfLeave = p.userId === me.me?.userId;
  const ok = await act.run(async () => { await api.removeParticipant(tripId, p.userId); return true; });
  if (!ok) return;
  removing.value = null;
  if (selfLeave) { await trips.load(); router.replace({ name: 'trips' }); } else { await detail.reloadParticipants(); }
}

function openInvite() {
  invitation.value = null;
  copied.value = false;
  invite.error.value = null;
  inviting.value = true;
}
async function createLink() {
  const res = await invite.run(() => api.createInvitation(tripId, inviteRole.value));
  if (res) { invitation.value = res; await loadLinks(); }
}
async function copy() {
  try { await navigator.clipboard.writeText(link()); copied.value = true; } catch { /* Zwischenablage nicht verfügbar */ }
}
async function share() {
  if (navigator.share) {
    try { await navigator.share({ title: detail.trip?.title ?? 'Einladung', url: link() }); } catch { /* abgebrochen */ }
  } else {
    await copy();
  }
}
</script>

<template>
  <div>
    <!-- Am Computer: links die Personen, rechts offene Einladungen -->
    <div :class="showLinks ? 'cols' : 'lg:max-w-2xl'">
      <div>
        <p class="section-label mb-3 flex items-center justify-between">
          <span class="flex flex-wrap items-center gap-x-1.5">Mitreisende<InfoTip term="roles" /></span>
          <button v-if="removable()" class="btn-plain hit-44 !min-h-0 !py-0 normal-case tracking-normal" :aria-pressed="editing" @click="editing = !editing">
            {{ editing ? 'Fertig' : 'Bearbeiten' }}
          </button>
        </p>
        <ul class="group">
          <li v-for="p in detail.participants" :key="p.userId" class="row">
            <div class="min-w-0 flex-1">
              <p class="truncate">{{ p.displayName || 'Noch nicht angemeldet' }}<span v-if="p.userId === me.me?.userId" class="text-muted"> (du)</span></p>
            </div>
            <select v-if="detail.isOwner && p.role !== 'OWNER'" :value="p.role" :aria-label="`Rolle von ${p.displayName ?? 'Nutzer'}`" class="bg-transparent text-[0.9375rem] text-accent outline-none"
                    @change="changeRole(p, ($event.target as HTMLSelectElement).value as 'EDITOR' | 'VIEWER')">
              <option value="EDITOR">Bearbeiter</option>
              <option value="VIEWER">Betrachter</option>
            </select>
            <span v-else class="chip" :class="p.role === 'OWNER' ? 'chip-accent' : ''">{{ roleLabel[p.role] }}</span>
            <button v-if="detail.isOwner && editing && p.role !== 'OWNER'" class="btn-plain !px-1 !text-danger" :aria-label="`${p.displayName ?? 'Nutzer'} entfernen`" @click="removing = p">Entfernen</button>
          </li>
        </ul>
        <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>

        <button v-if="detail.isOwner" class="btn btn-primary btn-block mt-4" @click="openInvite">Einladungslink erstellen</button>
        <button v-if="!showLinks && detail.myRole" class="btn btn-danger btn-block mt-4" @click="removing = detail.participants.find((p) => p.userId === me.me?.userId) ?? null">Reise verlassen</button>
      </div>

      <div v-if="showLinks">
        <p class="section-label mb-3 mt-8 lg:mt-7">Offene Einladungslinks</p>
        <ul class="group">
          <li v-for="i in activeLinks" :key="i.token" class="row">
            <div class="min-w-0 flex-1">
              <p class="truncate">{{ roleLabel[i.role] }}</p>
              <p class="row-sub">gültig bis {{ formatDate(i.expiresAt.slice(0, 10), true) }}</p>
            </div>
            <button class="btn-plain !px-1 !text-danger" :aria-label="`Link für ${roleLabel[i.role]} zurückziehen`" @click="revoking = i">Zurückziehen</button>
          </li>
        </ul>
        <p class="mx-4 mt-2 text-[0.8125rem] text-muted">Wer einen zurückgezogenen Link öffnet, kann nicht mehr beitreten. Wer schon beigetreten ist, bleibt dabei.</p>
      </div>
    </div>

    <Sheet v-if="inviting" title="Einladen" :view="!!invitation" @close="inviting = false">
      <template v-if="!invitation">
        <p class="mt-1 text-[0.9375rem] text-muted">Wer den Link öffnet und sich anmeldet, wird Teil der Reise. Der Link gilt 7 Tage.<InfoTip term="inviteLink" /></p>
        <div class="group mt-3">
          <div class="row"><label for="invite-role" class="min-w-0 flex-1">Rolle</label><InfoTip term="roles" />
            <select id="invite-role" v-model="inviteRole" class="bg-transparent text-[1.0625rem] text-accent outline-none">
              <option value="VIEWER">Betrachter</option>
              <option value="EDITOR">Bearbeiter</option>
            </select>
          </div>
        </div>
        <p v-if="invite.error.value" role="alert" class="error-text !mx-0">{{ invite.error.value }}</p>
        <button class="btn btn-primary btn-block mt-4" :disabled="invite.pending.value" @click="createLink">Link erzeugen</button>
      </template>
      <template v-else>
        <div class="group mt-3"><p class="num break-all p-4 text-[0.9375rem]">{{ link() }}</p></div>
        <div class="mt-4 grid gap-2">
          <button class="btn btn-primary btn-block" @click="share">Teilen</button>
          <button class="btn btn-tinted btn-block" @click="copy">{{ copied ? 'Kopiert' : 'Link kopieren' }}</button>
        </div>
      </template>
    </Sheet>

    <ConfirmSheet
      v-if="revoking"
      title="Link zurückziehen?"
      :message="`Der Link für ${revoking ? roleLabel[revoking.role] : ''} funktioniert danach nicht mehr. Wer schon beigetreten ist, bleibt dabei.`"
      confirm-label="Zurückziehen"
      :pending="revoke.pending.value"
      :error="revoke.error.value"
      @confirm="confirmRevoke"
      @close="revoking = null"
    />

    <ConfirmSheet
      v-if="removing"
      :title="removing.userId === me.me?.userId ? 'Reise verlassen?' : 'Person entfernen?'"
      :message="removing.userId === me.me?.userId ? 'Du siehst die Reise danach nicht mehr, bis dich jemand erneut einlädt.' : `${removing.displayName ?? 'Diese Person'} verliert den Zugriff auf die Reise.`"
      :confirm-label="removing.userId === me.me?.userId ? 'Verlassen' : 'Entfernen'"
      :pending="act.pending.value"
      :error="act.error.value"
      @confirm="confirmRemove"
      @close="removing = null"
    />
  </div>
</template>
