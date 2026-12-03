import { describe, expect, it } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import { createIdbStorage } from './idbStorage';

/** Minimaler localStorage-Ersatz für die Übernahme alter Einträge. */
function memoryStorage(init: Record<string, string> = {}): Storage {
  const m = new Map(Object.entries(init));
  return {
    getItem: (k) => m.get(k) ?? null,
    setItem: (k, v) => { m.set(k, v); },
    removeItem: (k) => { m.delete(k); },
    key: (i) => [...m.keys()][i] ?? null,
    clear: () => m.clear(),
    get length() { return m.size; },
  };
}

describe('createIdbStorage (#76)', () => {
  it('liest synchron aus dem Arbeitsspeicher und überdauert einen Neustart', async () => {
    const idb = new IDBFactory();
    const a = createIdbStorage(idb, memoryStorage());
    await a.hydrate();
    a.setItem('vp:queue', '[1]');
    a.setItem('vp:c:/x', '"weg"');
    a.removeItem('vp:c:/x');
    expect(a.getItem('vp:queue')).toBe('[1]');
    await a.settled();

    const b = createIdbStorage(idb, memoryStorage()); // „neu geladen“
    expect(b.getItem('vp:queue')).toBeNull();
    await b.hydrate();
    expect(b.getItem('vp:queue')).toBe('[1]');
    expect(b.getItem('vp:c:/x')).toBeNull();
    expect(b.length).toBe(1);
  });

  it('übernimmt alte vp:-Einträge aus localStorage einmalig und entfernt sie dort', async () => {
    const idb = new IDBFactory();
    const legacy = memoryStorage({ 'vp:queue': '[2]', 'vp.mockOffline': '1', 'vp:c:/api/v1/me': '{"userId":"u"}' });
    const s = createIdbStorage(idb, legacy);
    await s.hydrate();
    expect(s.getItem('vp:queue')).toBe('[2]');
    expect(s.getItem('vp:c:/api/v1/me')).toBe('{"userId":"u"}');
    expect(legacy.getItem('vp:queue')).toBeNull();
    expect(legacy.getItem('vp.mockOffline')).toBe('1'); // keine Offline-Daten, bleibt
    await s.settled();
    const again = createIdbStorage(idb, memoryStorage());
    await again.hydrate();
    expect(again.getItem('vp:queue')).toBe('[2]');
  });

  it('fällt ohne IndexedDB auf localStorage zurück', async () => {
    const legacy = memoryStorage({ 'vp:queue': '[3]' });
    const s = createIdbStorage(undefined, legacy);
    await s.hydrate();
    expect(s.getItem('vp:queue')).toBe('[3]');
    s.setItem('vp:failed', '[]');
    expect(legacy.getItem('vp:failed')).toBe('[]');
  });
});
