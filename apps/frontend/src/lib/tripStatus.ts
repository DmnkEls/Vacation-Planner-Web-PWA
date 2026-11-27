// Statusmodell für Reisen (#15): Idee → reserviert → festgelegt → gebucht → archiviert.
// Gleicht dem Backend (TripStatus.java): ein Schritt zurück ist immer möglich, Überspringen nicht.
import type { TripStatus } from '../api/client';

export const STATUS_ORDER: readonly TripStatus[] = ['IDEA', 'RESERVED', 'PLANNED', 'BOOKED', 'ARCHIVED'];

export const STATUS_LABELS: Record<TripStatus, string> = {
  IDEA: 'Idee',
  RESERVED: 'Reserviert',
  PLANNED: 'Festgelegt',
  BOOKED: 'Gebucht',
  ARCHIVED: 'Archiviert',
};

const NEXT: Record<TripStatus, readonly TripStatus[]> = {
  IDEA: ['RESERVED'],
  RESERVED: ['IDEA', 'PLANNED'],
  PLANNED: ['RESERVED', 'BOOKED'],
  BOOKED: ['PLANNED', 'ARCHIVED'],
  ARCHIVED: ['PLANNED'],
};

/** Status, in die von hier aus gewechselt werden darf. */
export function nextStatuses(status: TripStatus): readonly TripStatus[] {
  return NEXT[status] ?? [];
}

/** Beschriftung der Aktion im Status-Menü. */
export function statusActionLabel(from: TripStatus, to: TripStatus): string {
  switch (`${from}>${to}`) {
    case 'IDEA>RESERVED': return 'Zeitraum reservieren';
    case 'RESERVED>PLANNED': return 'Zeitraum festlegen';
    case 'PLANNED>BOOKED': return 'Als gebucht markieren';
    case 'BOOKED>ARCHIVED': return 'Archivieren';
    case 'RESERVED>IDEA': return 'Reservierung aufheben';
    case 'PLANNED>RESERVED': return 'Zurück zu reserviert';
    case 'BOOKED>PLANNED': return 'Buchung aufheben';
    case 'ARCHIVED>PLANNED': return 'Reaktivieren';
    default: return `Status auf „${STATUS_LABELS[to] ?? to}“ ändern`;
  }
}

/**
 * Wechsel, die nachfragen: Schritte zurück ändern bei allen Teilnehmern, was als belegt zählt,
 * Festlegen lässt die übrigen Möglichkeiten entfallen, und Archivieren macht die Reise erst einmal
 * schreibgeschützt.
 */
export function needsConfirm(from: TripStatus, to: TripStatus): boolean {
  switch (`${from}>${to}`) {
    case 'RESERVED>IDEA':
    case 'RESERVED>PLANNED':
    case 'PLANNED>RESERVED':
    case 'BOOKED>PLANNED':
    case 'BOOKED>ARCHIVED':
      return true;
    default:
      return false;
  }
}

export function confirmMessage(from: TripStatus, to: TripStatus): string {
  switch (`${from}>${to}`) {
    case 'RESERVED>IDEA':
      return 'Der Zeitraum gilt bei allen Teilnehmern wieder als frei. Alles, was schon geplant ist, bleibt erhalten.';
    case 'RESERVED>PLANNED':
      return 'Der reservierte Zeitraum wird Start und Ende der Reise. Die übrigen Möglichkeiten entfallen.';
    case 'PLANNED>RESERVED':
      return 'Die Reise gilt wieder nur als reserviert. Unterkünfte, Aktivitäten und Kosten bleiben erhalten.';
    case 'BOOKED>PLANNED':
      return 'Die Reise gilt wieder als festgelegt, nicht mehr als gebucht. Unterkünfte, Aktivitäten und Kosten bleiben erhalten.';
    case 'BOOKED>ARCHIVED':
      return 'Eine archivierte Reise ist schreibgeschützt und verschwindet aus den offenen Reisen. Reaktivieren geht jederzeit.';
    default:
      return '';
  }
}

/** Chip-Farbe je Status (Klassen in style.css). */
export function statusChipClass(status: TripStatus): string {
  switch (status) {
    case 'RESERVED': return 'chip-reserved';
    case 'PLANNED': return 'chip-accent';
    case 'BOOKED': return 'chip-booked';
    case 'ARCHIVED': return 'chip-archived';
    default: return '';
  }
}
