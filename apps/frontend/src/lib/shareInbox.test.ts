import { describe, expect, it } from 'vitest';
import { readShared, removeShared, SHARE_CACHE } from './shareInbox';

/** Minimale Cache-API im Speicher, so wie der Service Worker (sw-share.js) den Eingang füllt. */
function fakeCaches(entries: Record<string, Response>) {
  const store = new Map<string, Response>(Object.entries(entries).map(([k, v]) => [new URL(k, 'https://app.test').href, v]));
  const opened: string[] = [];
  const cache = {
    keys: async () => [...store.keys()].map((url) => new Request(url)),
    match: async (req: Request) => store.get(req.url)?.clone(),
    delete: async (key: string) => store.delete(new URL(key, 'https://app.test').href),
  };
  const storage = { open: async (name: string) => { opened.push(name); return cache; } } as unknown as CacheStorage;
  return { storage, store, opened };
}

describe('Teilen-Eingang (#114)', () => {
  it('ohne Cache-API ist der Eingang leer und Löschen tut nichts', async () => {
    expect(await readShared(undefined)).toEqual([]);
    await expect(removeShared('/share/1', undefined)).resolves.toBeUndefined();
  });

  it('liest Dateien mit Namen und Texte, sortiert nach Schlüssel', async () => {
    const { storage, opened } = fakeCaches({
      '/share/2-text': new Response('Buchungscode ABC', { headers: { 'Content-Type': 'text/plain' } }),
      '/share/1': new Response(new Blob(['%PDF']), {
        headers: { 'Content-Type': 'application/pdf', 'X-File-Name': encodeURIComponent('Bestätigung Flug.pdf') },
      }),
    });

    const items = await readShared(storage);

    expect(opened).toEqual([SHARE_CACHE]);
    expect(items.map((i) => i.key)).toEqual(['/share/1', '/share/2-text']);
    expect(items[0]).toMatchObject({ kind: 'file', name: 'Bestätigung Flug.pdf', type: 'application/pdf' });
    expect(items[1]).toMatchObject({ kind: 'text', name: 'Geteilter Text', text: 'Buchungscode ABC' });
  });

  it('fehlende Angaben bekommen sinnvolle Vorgaben', async () => {
    const res = new Response(new Blob(['x']));
    res.headers.delete('Content-Type');
    const { storage } = fakeCaches({ '/share/1': res });
    const [item] = await readShared(storage);
    expect(item.name).toBe('bestaetigung');
    expect(item.type).toBe('application/octet-stream');
  });

  it('ein kaputt kodierter Dateiname bricht den Eingang nicht ab', async () => {
    const { storage } = fakeCaches({
      '/share/1': new Response(new Blob(['x']), { headers: { 'X-File-Name': 'Rechnung%E0%A4%A.pdf' } }),
      '/share/2-text': new Response('Hallo'),
    });
    const items = await readShared(storage);
    expect(items).toHaveLength(2);
    expect(items[0].name).toBe('Rechnung%E0%A4%A.pdf');
  });

  it('räumt einen importierten Eintrag ab', async () => {
    const { storage, store } = fakeCaches({ '/share/1': new Response('x'), '/share/2': new Response('y') });
    await removeShared('/share/1', storage);
    expect([...store.keys()].map((u) => new URL(u).pathname)).toEqual(['/share/2']);
  });
});
