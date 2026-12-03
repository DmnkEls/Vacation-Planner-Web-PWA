import type { KeyValueStorage } from './offline';

/**
 * Speicher für Cache und Warteschlange (#76): IndexedDB statt localStorage.
 *
 * localStorage fasst je nach Browser nur ~5 MB und blockiert beim Schreiben. IndexedDB fasst ein Vielfaches und
 * schreibt asynchron. Der Offline-Client liest aber synchron (z. B. „gibt es einen gemerkten Nutzer?“ beim Start),
 * deshalb hält dieser Speicher alles im Arbeitsspeicher und schreibt im Hintergrund nach IndexedDB.
 * `hydrate()` lädt einmal beim Start, bevor die App erscheint.
 *
 * Ohne IndexedDB (privater Modus mancher Browser, Tests) bleibt es beim Arbeitsspeicher und – als Rückfall – bei
 * localStorage.
 */
const DB = 'vacation-planner';
const STORE = 'kv';

function open(idb: IDBFactory): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = idb.open(DB, 1);
    req.onupgradeneeded = () => req.result.createObjectStore(STORE);
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

const done = (tx: IDBTransaction) =>
  new Promise<void>((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
    tx.onabort = () => reject(tx.error);
  });

export interface IdbStorage extends KeyValueStorage {
  /** Lädt den Inhalt aus IndexedDB (einmal beim Start) und übernimmt alte „vp:“-Einträge aus localStorage. */
  hydrate(): Promise<void>;
  /** Wartet, bis alle Schreibvorgänge in IndexedDB angekommen sind (Tests, Abmelden). */
  settled(): Promise<void>;
}

export function createIdbStorage(idb: IDBFactory | undefined, legacy: Storage | undefined): IdbStorage {
  const map = new Map<string, string>();
  let db: IDBDatabase | null = null;
  let chain: Promise<void> = Promise.resolve();

  /** Schreibvorgänge strikt nacheinander, damit ein späteres Löschen nicht vor dem Schreiben ankommt. */
  function persist(op: (store: IDBObjectStore) => void) {
    if (!db) {
      legacyWrite(op);
      return;
    }
    const d = db;
    chain = chain
      .then(() => {
        const tx = d.transaction(STORE, 'readwrite');
        op(tx.objectStore(STORE));
        return done(tx);
      })
      .catch(() => { /* Speicher voll oder gesperrt: der Arbeitsspeicher bleibt gültig */ });
  }

  // Ohne IndexedDB direkt in localStorage spiegeln (bisheriges Verhalten)
  function legacyWrite(op: (store: IDBObjectStore) => void) {
    if (!legacy) return;
    const fake = {
      put: (value: string, key: string) => { try { legacy.setItem(key, value); } catch { /* voll */ } },
      delete: (key: string) => legacy.removeItem(key),
    } as unknown as IDBObjectStore;
    op(fake);
  }

  return {
    getItem: (key) => map.get(key) ?? null,
    setItem(key, value) {
      map.set(key, value);
      persist((s) => s.put(value, key));
    },
    removeItem(key) {
      map.delete(key);
      persist((s) => s.delete(key));
    },
    key: (index) => [...map.keys()][index] ?? null,
    get length() {
      return map.size;
    },
    async hydrate() {
      const legacyEntries: [string, string][] = [];
      if (legacy) {
        for (let i = 0; i < legacy.length; i++) {
          const k = legacy.key(i);
          if (k && k.startsWith('vp:')) legacyEntries.push([k, legacy.getItem(k) ?? '']);
        }
      }
      if (!idb) {
        legacyEntries.forEach(([k, v]) => map.set(k, v));
        return;
      }
      try {
        db = await open(idb);
        const tx = db.transaction(STORE, 'readonly');
        const store = tx.objectStore(STORE);
        const [keys, values] = await Promise.all([
          new Promise<IDBValidKey[]>((res, rej) => { const r = store.getAllKeys(); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); }),
          new Promise<unknown[]>((res, rej) => { const r = store.getAll(); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); }),
        ]);
        keys.forEach((k, i) => map.set(String(k), String(values[i])));
        // Einmalige Übernahme aus localStorage (Stand vor #76); IndexedDB hat Vorrang
        if (legacyEntries.length) {
          for (const [k, v] of legacyEntries) {
            if (!map.has(k)) { map.set(k, v); persist((s) => s.put(v, k)); }
            legacy!.removeItem(k);
          }
        }
      } catch {
        db = null; // IndexedDB nicht nutzbar: weiter mit localStorage
        legacyEntries.forEach(([k, v]) => map.set(k, v));
      }
    },
    settled: () => chain,
  };
}
