import { describe, expect, it } from 'vitest';
import {
  STATUS_LABELS, STATUS_ORDER, confirmMessage, needsConfirm, nextStatuses, statusActionLabel, statusChipClass,
} from './tripStatus';
import type { TripStatus } from '../api/client';

describe('Statusmodell für Reisen', () => {
  it('führt vorwärts nur entlang der Kette', () => {
    expect(nextStatuses('IDEA')).toEqual(['RESERVED']);
    expect(nextStatuses('RESERVED')).toContain('PLANNED');
    expect(nextStatuses('PLANNED')).toContain('BOOKED');
    expect(nextStatuses('BOOKED')).toContain('ARCHIVED');
    expect(nextStatuses('IDEA')).not.toContain('BOOKED');
  });

  it('lässt von überall einen Schritt zurück', () => {
    expect(nextStatuses('RESERVED')).toContain('IDEA');
    expect(nextStatuses('PLANNED')).toContain('RESERVED');
    expect(nextStatuses('BOOKED')).toContain('PLANNED');
    expect(nextStatuses('ARCHIVED')).toEqual(['PLANNED']);
  });

  it('beschriftet jeden erlaubten Wechsel als Aktion', () => {
    for (const from of STATUS_ORDER) {
      for (const to of nextStatuses(from)) {
        expect(statusActionLabel(from, to)).not.toMatch(/ändern/);
      }
    }
  });

  it('fragt nur bei Schritten zurück und beim Archivieren nach', () => {
    const confirm: string[] = [];
    for (const from of STATUS_ORDER) {
      for (const to of nextStatuses(from)) {
        if (needsConfirm(from, to)) confirm.push(`${from}>${to}`);
        expect(confirmMessage(from, to).length > 0).toBe(needsConfirm(from, to));
      }
    }
    expect(confirm).toEqual(
    ['RESERVED>IDEA', 'RESERVED>PLANNED', 'PLANNED>RESERVED', 'BOOKED>PLANNED', 'BOOKED>ARCHIVED']);
  });

  it('gibt jedem Status eine Beschriftung', () => {
    for (const status of STATUS_ORDER) {
      expect(STATUS_LABELS[status]).toMatch(/\S/);
    }
    const all: TripStatus[] = ['IDEA', 'RESERVED', 'PLANNED', 'BOOKED', 'ARCHIVED'];
    expect([...STATUS_ORDER]).toEqual(all);
    expect(statusChipClass('IDEA')).toBe('');
    expect(statusChipClass('BOOKED')).toBe('chip-booked');
  });
});
