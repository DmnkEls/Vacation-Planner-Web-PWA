import { ref } from 'vue';

// Löschen mit „Rückgängig“: Der Eintrag verschwindet sofort aus der Liste, gelöscht wird erst nach einer kurzen Frist
// auf dem Server. Wer innerhalb der Frist „Rückgängig“ tippt, bekommt ihn zurück und nichts wurde gesendet.

export const UNDO_MS = 6000;

export interface UndoableDelete {
  /** Text im Hinweis, z. B. „Abendessen gelöscht“. */
  label: string;
  /** Eindeutiger Schlüssel des Eintrags (z. B. „expense:<id>“). Damit bleibt er auch nach einem Seitenwechsel ausgeblendet. */
  key?: string;
  /** Eintrag aus der Anzeige nehmen. */
  hide: () => void;
  /** Eintrag wieder anzeigen (Rückgängig oder Fehler beim Löschen). */
  restore: () => void;
  /** Das eigentliche Löschen auf dem Server. */
  commit: () => Promise<unknown>;
}

export const undoToast = ref<{ label: string; failed?: boolean } | null>(null);

/** Schlüssel der Einträge, die gerade auf das Löschen warten. Liegt im Modul, damit eine neu geöffnete Seite sie kennt. */
export const pendingDeleteKeys = ref<ReadonlySet<string>>(new Set());
/** Zählt jedes Ende eines Löschvorgangs (gelöscht, rückgängig, fehlgeschlagen). Listen laden dann neu. */
export const deleteEpoch = ref(0);

export function isPendingDelete(key: string): boolean {
  return pendingDeleteKeys.value.has(key);
}

function addKey(key: string | undefined) {
  if (!key) return;
  pendingDeleteKeys.value = new Set([...pendingDeleteKeys.value, key]);
}

function settle(job: UndoableDelete) {
  if (job.key && pendingDeleteKeys.value.has(job.key)) {
    const next = new Set(pendingDeleteKeys.value);
    next.delete(job.key);
    pendingDeleteKeys.value = next;
  }
  deleteEpoch.value++;
}

let pending: { job: UndoableDelete; timer: ReturnType<typeof setTimeout> } | null = null;
let failedTimer: ReturnType<typeof setTimeout> | undefined;

async function run(job: UndoableDelete) {
  try {
    await job.commit();
    settle(job);
  } catch {
    job.restore();
    settle(job);
    undoToast.value = { label: `„${job.label}“ konnte nicht gelöscht werden`, failed: true };
    clearTimeout(failedTimer);
    failedTimer = setTimeout(() => { if (undoToast.value?.failed) undoToast.value = null; }, 4000);
  }
}

/** Sendet ein wartendes Löschen sofort, z. B. beim Verlassen der Seite oder vor dem nächsten Löschen. */
export function flushPendingDelete(): Promise<void> {
  if (!pending) return Promise.resolve();
  const { job, timer } = pending;
  clearTimeout(timer);
  pending = null;
  undoToast.value = null;
  return run(job);
}

export function deleteWithUndo(job: UndoableDelete, ms = UNDO_MS): void {
  void flushPendingDelete();
  addKey(job.key);
  job.hide();
  undoToast.value = { label: `${job.label} gelöscht` };
  const timer = setTimeout(() => {
    if (pending?.job !== job) return;
    pending = null;
    undoToast.value = null;
    void run(job);
  }, ms);
  pending = { job, timer };
}

export function undoPendingDelete(): void {
  if (!pending) return;
  const { job, timer } = pending;
  clearTimeout(timer);
  pending = null;
  undoToast.value = null;
  job.restore();
  settle(job);
}

/** Nur für Tests. */
export function resetUndoDelete(): void {
  if (pending) clearTimeout(pending.timer);
  pending = null;
  undoToast.value = null;
  pendingDeleteKeys.value = new Set();
}
