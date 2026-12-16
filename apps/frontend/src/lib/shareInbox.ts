// Eingang für geteilte Bestätigungen (#114): Der Service Worker (public/sw-share.js) legt sie im Cache „vp-share“
// ab; die Import-Seite liest sie hier, lädt sie hoch und räumt danach auf.

export const SHARE_CACHE = 'vp-share';

export interface SharedItem {
  key: string;
  kind: 'file' | 'text';
  name: string;
  type: string;
  blob: Blob;
  text?: string;
}

/** Alles, was gerade im Eingang liegt; ohne Cache-API (Tests, alte Browser) leer. */
export async function readShared(cacheStorage: CacheStorage | undefined = globalThis.caches): Promise<SharedItem[]> {
  if (!cacheStorage) return [];
  const cache = await cacheStorage.open(SHARE_CACHE);
  const items: SharedItem[] = [];
  for (const request of await cache.keys()) {
    const res = await cache.match(request);
    if (!res) continue;
    const key = new URL(request.url).pathname;
    const type = res.headers.get('Content-Type') ?? 'application/octet-stream';
    const blob = await res.blob();
    if (key.endsWith('-text')) {
      items.push({ key, kind: 'text', name: 'Geteilter Text', type, blob, text: await blob.text() });
    } else {
      const name = safeDecode(res.headers.get('X-File-Name') ?? 'bestaetigung');
      items.push({ key, kind: 'file', name, type, blob });
    }
  }
  return items.sort((a, b) => a.key.localeCompare(b.key));
}

/** Ein kaputt kodierter Name soll den ganzen Eingang nicht blockieren: dann eben der Name, wie er kam. */
function safeDecode(value: string): string {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

export async function removeShared(key: string, cacheStorage: CacheStorage | undefined = globalThis.caches): Promise<void> {
  if (!cacheStorage) return;
  const cache = await cacheStorage.open(SHARE_CACHE);
  await cache.delete(key);
}
