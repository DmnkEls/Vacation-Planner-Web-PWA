import type { BookingImportDto, ConfirmItemDto, ConfirmPartDto } from '../api/client';

// Buchung importieren (#114): Texte und kleine Regeln für die Import-Seite.

export const STATUS_LABELS: Record<BookingImportDto['status'], string> = {
  QUEUED: 'Wartet auf Auswertung …',
  IN_PROGRESS: 'Wird gerade ausgewertet …',
  DONE: 'Eingetragen – bitte prüfen',
  NEEDS_TRIP: 'Zu welcher Reise gehört das?',
  NEEDS_CONFIRMATION: 'Stimmen die Zeiten?',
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

/** Zeit für das Eingabefeld: `HH:mm`, auch wenn das Backend Sekunden schickt. */
export const hm = (t: string | null): string => (t ? t.slice(0, 5) : '');

/** Die Felder vorbelegen – so, wie gelesen. */
export function partsAsRead(items: ConfirmItemDto[]): ConfirmPartDto[] {
  return items.map((c) => ({
    kind: c.kind,
    index: c.index,
    departureDate: c.departureDate,
    departureTime: hm(c.departureTime),
    arrivalDate: c.arrivalDate,
    arrivalTime: hm(c.arrivalTime),
  }));
}

/** Leere Felder werden als `null` geschickt, nicht als leerer Text. */
export const cleanParts = (parts: ConfirmPartDto[]): ConfirmPartDto[] =>
  parts.map((p) => ({
    ...p,
    departureDate: p.departureDate || null,
    departureTime: p.departureTime || null,
    arrivalDate: p.arrivalDate || null,
    arrivalTime: p.arrivalTime || null,
  }));
