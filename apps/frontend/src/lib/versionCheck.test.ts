import { describe, expect, it, vi } from 'vitest';
import { checkVersion, type VersionEnv } from './versionCheck';

function env(over: Partial<VersionEnv> = {}) {
  const store = new Map<string, string>();
  const e: VersionEnv = {
    fetchVersion: vi.fn(async () => 'neu'),
    clearCaches: vi.fn(async () => undefined),
    unregisterWorkers: vi.fn(async () => undefined),
    reload: vi.fn(),
    isBusy: () => false,
    isHidden: () => false,
    storage: {
      getItem: (k) => store.get(k) ?? null,
      setItem: (k, v) => { store.set(k, v); },
      removeItem: (k) => { store.delete(k); },
    },
    wait: vi.fn(async () => undefined),
    ...over,
  };
  return e;
}

describe('checkVersion', () => {
  it('lässt alles, wenn die Version stimmt', async () => {
    const e = env({ fetchVersion: async () => 'alt' });
    expect(await checkVersion('alt', e)).toBe('current');
    expect(e.reload).not.toHaveBeenCalled();
    expect(e.clearCaches).not.toHaveBeenCalled();
  });

  it('räumt bei neuer Version Caches und Service Worker ab und lädt neu', async () => {
    const e = env();
    expect(await checkVersion('alt', e)).toBe('reloaded');
    expect(e.clearCaches).toHaveBeenCalled();
    expect(e.unregisterWorkers).toHaveBeenCalled();
    expect(e.reload).toHaveBeenCalledOnce();
  });

  it('lädt für dieselbe Version nur einmal neu (keine Schleife)', async () => {
    const e = env();
    await checkVersion('alt', e);
    expect(await checkVersion('alt', e)).toBe('loop-guard');
    expect(e.reload).toHaveBeenCalledOnce();
  });

  it('erlaubt nach erfolgreichem Update ein weiteres für die nächste Version', async () => {
    const e = env();
    await checkVersion('alt', e);
    await checkVersion('neu', e); // jetzt aktuell, Sperre fällt
    e.fetchVersion = async () => 'neuer';
    expect(await checkVersion('neu', e)).toBe('reloaded');
  });

  it('macht offline oder ohne Antwort nichts', async () => {
    const off = env({ fetchVersion: async () => { throw new Error('offline'); } });
    expect(await checkVersion('alt', off)).toBe('unknown');
    const empty = env({ fetchVersion: async () => null });
    expect(await checkVersion('alt', empty)).toBe('unknown');
    expect(off.reload).not.toHaveBeenCalled();
    expect(empty.reload).not.toHaveBeenCalled();
  });

  it('wartet, solange jemand tippt, und lädt danach neu', async () => {
    let busy = 3;
    const e = env({ isBusy: () => busy-- > 0 });
    expect(await checkVersion('alt', e)).toBe('reloaded');
    expect(e.wait).toHaveBeenCalledTimes(3);
  });

  it('lädt im Hintergrund sofort neu, auch wenn ein Dialog offen ist', async () => {
    const e = env({ isBusy: () => true, isHidden: () => true });
    expect(await checkVersion('alt', e)).toBe('reloaded');
    expect(e.wait).not.toHaveBeenCalled();
  });

  it('lädt auch neu, wenn das Aufräumen scheitert', async () => {
    const e = env({ clearCaches: async () => { throw new Error('x'); }, unregisterWorkers: async () => { throw new Error('y'); } });
    expect(await checkVersion('alt', e)).toBe('reloaded');
    expect(e.reload).toHaveBeenCalled();
  });

  it('prüft ohne eigene Kennung nicht', async () => {
    const e = env();
    expect(await checkVersion(null, e)).toBe('unknown');
    expect(e.fetchVersion).not.toHaveBeenCalled();
  });
});
