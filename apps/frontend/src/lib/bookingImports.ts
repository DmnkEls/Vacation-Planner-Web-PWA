import type { BookingImportDto } from '../api/client';

// Buchung importieren (#114): Texte und kleine Regeln für die Import-Seite.

export const STATUS_LABELS: Record<BookingImportDto['status'], string> = {
  QUEUED: 'Wartet auf Auswertung …',
  IN_PROGRESS: 'Wird gerade ausgewertet …',
  NEEDS_REVIEW: 'Noch nicht eingetragen',
  DONE: 'Eingetragen',
  FAILED: 'Nicht eingetragen',
};

export const isRunning = (status: BookingImportDto['status']) => status === 'QUEUED' || status === 'IN_PROGRESS';

/** Solange etwas ausgewertet wird, fragt die Seite regelmäßig nach. */
export const anyRunning = (list: BookingImportDto[]) => list.some((i) => isRunning(i.status));

/** Überschrift eines Imports: Dateiname, sonst „Geteilter Text“. */
export function importTitle(i: Pick<BookingImportDto, 'fileName' | 'source'>): string {
  if (i.fileName) return i.fileName;
  return 'Geteilter Text';
}

export const SOURCE_HINTS: Record<string, string> = {
  SCAN: 'Aus Scan gelesen – Zahlen besonders prüfen.',
  PDF: 'Aus PDF gelesen.',
  TEXT: 'Aus Text gelesen.',
};

/** Größte erlaubte Datei, wie im Backend. */
export const MAX_BYTES = 10 * 1024 * 1024;

export function fileProblem(file: { size: number; type: string; name: string }): string | null {
  if (file.size > MAX_BYTES) return 'Die Datei ist größer als 10 MB.';
  const ok = /pdf|^image\/|^text\/|rfc822/.test(file.type) || /\.(pdf|png|jpe?g|webp|txt|eml|html?)$/i.test(file.name);
  return ok ? null : 'Dieses Format kann ich nicht lesen – PDF, Bild oder Text geht.';
}

/** „2 Flüge erkannt, noch nicht eingetragen“ */
export const recognizedLine = (i: Pick<BookingImportDto, 'recognized'>): string =>
  (i.recognized ? `${i.recognized} erkannt, noch nicht eingetragen` : STATUS_LABELS.NEEDS_REVIEW);

const KINDS = {
  FLIGHT: ['Flug', 'Flüge'], ROUTE: ['Strecke', 'Strecken'], STAY: ['Unterkunft', 'Unterkünfte'], ACTIVITY: ['Aktivität', 'Aktivitäten'],
} as const;

/** „2 Flüge, 1 Unterkunft in „Portugal 2027““: was aus einem Import in der Reise steht. */
export function enteredLine(i: Pick<BookingImportDto, 'items'>, trip: string | null): string {
  const counts = new Map<keyof typeof KINDS, number>();
  for (const it of i.items) {
    const kind = it.kind === 'ROUTE' && it.summary.startsWith('Flug ') ? 'FLIGHT' : it.kind;
    counts.set(kind, (counts.get(kind) ?? 0) + 1);
  }
  const what = [...counts].map(([kind, n]) => `${n} ${KINDS[kind][n === 1 ? 0 : 1]}`).join(', ') || STATUS_LABELS.DONE;
  return trip ? `${what} in „${trip}“` : what;
}
