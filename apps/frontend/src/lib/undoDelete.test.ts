import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { deleteEpoch, deleteWithUndo, flushPendingDelete, isPendingDelete, offerUndo, resetUndoDelete, undoPendingDelete, undoToast } from './undoDelete';

function job(over: Partial<Parameters<typeof deleteWithUndo>[0]> = {}) {
  return { label: 'Abendessen', hide: vi.fn(), restore: vi.fn(), commit: vi.fn().mockResolvedValue(undefined), ...over };
}

describe('deleteWithUndo', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { resetUndoDelete(); vi.useRealTimers(); });

  it('blendet sofort aus und löscht erst nach der Frist', async () => {
    const j = job();
    deleteWithUndo(j, 1000);
    expect(j.hide).toHaveBeenCalledOnce();
    expect(undoToast.value?.label).toBe('Abendessen gelöscht');
    expect(j.commit).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1000);
    expect(j.commit).toHaveBeenCalledOnce();
    expect(undoToast.value).toBeNull();
  });

  it('Rückgängig bringt den Eintrag zurück und sendet nichts', async () => {
    const j = job();
    deleteWithUndo(j, 1000);
    undoPendingDelete();
    await vi.advanceTimersByTimeAsync(2000);
    expect(j.restore).toHaveBeenCalledOnce();
    expect(j.commit).not.toHaveBeenCalled();
    expect(undoToast.value).toBeNull();
  });

  it('ein zweites Löschen sendet das erste sofort', async () => {
    const a = job({ label: 'A' });
    const b = job({ label: 'B' });
    deleteWithUndo(a, 1000);
    deleteWithUndo(b, 1000);
    await vi.advanceTimersByTimeAsync(0);
    expect(a.commit).toHaveBeenCalledOnce();
    expect(b.commit).not.toHaveBeenCalled();
    expect(undoToast.value?.label).toBe('B gelöscht');
  });

  it('flush sendet sofort', async () => {
    const j = job();
    deleteWithUndo(j, 1000);
    await flushPendingDelete();
    expect(j.commit).toHaveBeenCalledOnce();
  });

  it('bei einem Fehler kommt der Eintrag zurück und es gibt einen Hinweis', async () => {
    const j = job({ commit: vi.fn().mockRejectedValue(new Error('nope')) });
    deleteWithUndo(j, 1000);
    await vi.advanceTimersByTimeAsync(1000);
    expect(j.restore).toHaveBeenCalledOnce();
    expect(undoToast.value?.failed).toBe(true);
  });

  it('merkt sich ausstehende Löschungen über Seitenwechsel hinweg (Schlüssel)', async () => {
    const j = job({ key: 'expense:1' });
    deleteWithUndo(j, 1000);
    expect(isPendingDelete('expense:1')).toBe(true);
    await vi.advanceTimersByTimeAsync(1000);
    expect(j.commit).toHaveBeenCalledOnce();
    expect(isPendingDelete('expense:1')).toBe(false);
  });

  it('Rückgängig löst den Schlüssel und meldet das Ende', () => {
    const j = job({ key: 'packing:2' });
    deleteWithUndo(j, 1000);
    const before = deleteEpoch.value;
    undoPendingDelete();
    expect(isPendingDelete('packing:2')).toBe(false);
    expect(deleteEpoch.value).toBeGreaterThan(before);
  });

  it('meldet auch einen fehlgeschlagenen Löschvorgang als beendet', async () => {
    const j = job({ key: 'expense:3', commit: vi.fn().mockRejectedValue(new Error('x')) });
    deleteWithUndo(j, 1000);
    const before = deleteEpoch.value;
    await vi.advanceTimersByTimeAsync(1000);
    expect(isPendingDelete('expense:3')).toBe(false);
    expect(deleteEpoch.value).toBeGreaterThan(before);
  });
});

describe('offerUndo', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { resetUndoDelete(); vi.useRealTimers(); });

  it('lädt sofort neu, macht auf Wunsch rückgängig und lädt noch einmal', async () => {
    const undo = vi.fn().mockResolvedValue(undefined);
    const before = deleteEpoch.value;
    offerUndo('Hotel als bezahlt markiert', undo, 1000);
    expect(undoToast.value).toEqual({ label: 'Hotel als bezahlt markiert' });
    expect(deleteEpoch.value).toBe(before + 1);
    undoPendingDelete();
    await vi.advanceTimersByTimeAsync(0);
    expect(undo).toHaveBeenCalledOnce();
    expect(undoToast.value).toBeNull();
    expect(deleteEpoch.value).toBe(before + 2);
  });

  it('lässt nach der Frist alles, wie es ist', async () => {
    const undo = vi.fn();
    offerUndo('Hotel als bezahlt markiert', undo, 1000);
    await vi.advanceTimersByTimeAsync(1000);
    expect(undoToast.value).toBeNull();
    undoPendingDelete();
    expect(undo).not.toHaveBeenCalled();
  });

  it('sagt es, wenn das Rückgängigmachen scheitert', async () => {
    offerUndo('Hotel als bezahlt markiert', () => Promise.reject(new Error('offline')), 1000);
    undoPendingDelete();
    await vi.advanceTimersByTimeAsync(0);
    expect(undoToast.value?.failed).toBe(true);
    await vi.advanceTimersByTimeAsync(4000);
    expect(undoToast.value).toBeNull();
  });

  it('weicht dem nächsten Löschen, ohne etwas zurückzunehmen', async () => {
    const undo = vi.fn();
    offerUndo('Hotel als bezahlt markiert', undo, 1000);
    const j = job();
    deleteWithUndo(j, 1000);
    undoPendingDelete();
    expect(j.restore).toHaveBeenCalledOnce();
    expect(undo).not.toHaveBeenCalled();
  });
});
