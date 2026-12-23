import type { BookingImportDto } from '../api/client';

// Buchung importieren (#114): Texte und kleine Regeln für die Import-Seite.

export const STATUS_LABELS: Record<BookingImportDto['status'], string> = {
  QUEUED: 'Wartet auf Auswertung …',
  IN_PROGRESS: 'Wird gerade ausgewertet …',
  NEEDS_REVIEW: 'Noch nicht eingetragen',
  DONE: 'Eingetragen',
  FAILED: 'Nicht eingetragen',
};

/** Solange etwas ausgewertet wird, fragt die Seite regelmäßig nach. */
export const anyRunning = (list: BookingImportDto[]) => list.some((i) => i.status === 'QUEUED' || i.status === 'IN_PROGRESS');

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

export const hintLabel = (n: number | undefined): string =>
  (!n ? 'Nichts Auffälliges' : n === 1 ? '1 Angabe ansehen' : `${n} Angaben ansehen`);
