import { describe, expect, it } from 'vitest';
import { anyRunning, cleanParts, fileProblem, hm, importTitle, partsAsRead } from './bookingImports';

describe('Buchung importieren (#114)', () => {
  it('prüft Dateien wie das Backend', () => {
    expect(fileProblem({ size: 100, type: 'application/pdf', name: 'a.pdf' })).toBeNull();
    expect(fileProblem({ size: 100, type: '', name: 'Bestätigung.EML' })).toBeNull();
    expect(fileProblem({ size: 100, type: 'application/zip', name: 'a.zip' })).toMatch(/Format/);
    expect(fileProblem({ size: 11 * 1024 * 1024, type: 'image/png', name: 'a.png' })).toMatch(/10 MB/);
  });

  it('zeigt Titel und erkennt laufende Aufträge', () => {
    expect(importTitle({ fileName: null, source: 'TEXT' })).toBe('Geteilter Text');
    expect(anyRunning([{ status: 'DONE' }, { status: 'QUEUED' }] as never)).toBe(true);
  });

  it('zeigt Zeiten im Feld als HH:mm und lässt leere Felder leer', () => {
    expect(hm('11:30:00')).toBe('11:30');
    expect(hm(null)).toBe('');
    const items = [{ kind: 'FLIGHT', index: 0, label: 'Flug LH 1173', departureDate: '2026-12-27', departureTime: '11:30:00',
      arrivalDate: null, arrivalTime: '14:55:00' }] as const;
    const parts = partsAsRead([...items]);
    expect(parts[0]).toEqual({ kind: 'FLIGHT', index: 0, departureDate: '2026-12-27', departureTime: '11:30',
      arrivalDate: null, arrivalTime: '14:55' });
    expect(cleanParts([{ ...parts[0], arrivalDate: '' }])[0].arrivalDate).toBeNull();
  });
});
