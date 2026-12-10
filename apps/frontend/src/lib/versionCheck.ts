// Update erzwingen: Niemand soll Browser-Cache oder PWA von Hand leeren müssen.
// Der Build schreibt seine Kennung in den Code (__APP_VERSION__) und in /version.json (nie gecacht).
// Weicht /version.json vom laufenden Code ab, räumt die App Caches und Service Worker ab und lädt neu.
// Offline-Daten (IndexedDB: Cache und Warteschlange) bleiben unangetastet, ebenso geteilte Dateien („vp-share“).

declare const __APP_VERSION__: string | undefined;

export const RUNNING_VERSION: string | null = typeof __APP_VERSION__ === 'string' ? __APP_VERSION__ : null;
export const CHECK_EVERY_MS = 5 * 60 * 1000;
export const BUSY_RETRY_MS = 5 * 1000;
/** Caches, die ein Update überleben: geteilte Bestätigungen, die noch importiert werden (sw-share.js). */
export const KEEP_CACHES = ['vp-share'];
const RELOADED_FOR = 'vp-reloaded-for';

export interface VersionEnv {
  fetchVersion: () => Promise<string | null>;
  clearCaches: () => Promise<void>;
  unregisterWorkers: () => Promise<void>;
  reload: () => void;
  /** Wahr, solange jemand tippt oder ein Formular-Dialog offen ist: dann warten statt Eingaben zu verlieren. */
  isBusy: () => boolean;
  isHidden: () => boolean;
  storage: Pick<Storage, 'getItem' | 'setItem' | 'removeItem'> | null;
  wait: (ms: number) => Promise<void>;
}

/** Ergebnis einer Prüfung, für Tests und Protokoll. */
export type CheckResult = 'current' | 'unknown' | 'loop-guard' | 'reloaded';

/**
 * Prüft einmal. Bei neuer Version wird – sobald niemand mehr tippt oder die App im Hintergrund ist – aufgeräumt und
 * neu geladen. Ein zweites Neuladen für dieselbe Version unterbleibt (Schutz vor Schleifen, z. B. bei einem Proxy,
 * der noch die alte index.html liefert).
 */
export async function checkVersion(running: string | null, env: VersionEnv): Promise<CheckResult> {
  if (!running) return 'unknown';
  let remote: string | null;
  try {
    remote = await env.fetchVersion();
  } catch {
    return 'unknown'; // offline oder Server nicht erreichbar: alles bleibt, wie es ist
  }
  if (!remote) return 'unknown';
  if (remote === running) {
    env.storage?.removeItem(RELOADED_FOR);
    return 'current';
  }
  if (env.storage?.getItem(RELOADED_FOR) === remote) return 'loop-guard';

  while (env.isBusy() && !env.isHidden()) await env.wait(BUSY_RETRY_MS);

  env.storage?.setItem(RELOADED_FOR, remote);
  try { await env.clearCaches(); } catch { /* Neuladen hilft trotzdem */ }
  try { await env.unregisterWorkers(); } catch { /* dito */ }
  env.reload();
  return 'reloaded';
}

function safeSession(): VersionEnv['storage'] {
  try { return window.sessionStorage; } catch { return null; }
}

export function browserEnv(): VersionEnv {
  return {
    async fetchVersion() {
      const res = await fetch(`/version.json?t=${Date.now()}`, { cache: 'no-store', credentials: 'same-origin' });
      if (!res.ok) return null;
      const body = (await res.json()) as { version?: unknown };
      return typeof body.version === 'string' ? body.version : null;
    },
    async clearCaches() {
      if (!('caches' in window)) return;
      const keys = await caches.keys();
      await Promise.all(keys.filter((k) => !KEEP_CACHES.includes(k)).map((k) => caches.delete(k)));
    },
    async unregisterWorkers() {
      if (!('serviceWorker' in navigator)) return;
      const regs = await navigator.serviceWorker.getRegistrations();
      await Promise.all(regs.map((r) => r.unregister()));
    },
    reload: () => window.location.reload(),
    isBusy() {
      const el = document.activeElement as HTMLElement | null;
      const typing = !!el && (el.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(el.tagName));
      return typing || !!document.querySelector('[role="dialog"][aria-modal="true"]');
    },
    isHidden: () => document.visibilityState === 'hidden',
    storage: safeSession(),
    wait: (ms) => new Promise((r) => setTimeout(r, ms)),
  };
}

let running = false;

/** Prüft beim Start, bei jeder Rückkehr in die App und alle paar Minuten. */
export function enforceLatestVersion(env: VersionEnv = browserEnv()): void {
  if (!RUNNING_VERSION) return; // Entwicklung (vite dev) hat keine version.json
  const run = async () => {
    if (running || !navigator.onLine) return;
    running = true;
    try { await checkVersion(RUNNING_VERSION, env); } finally { running = false; }
  };
  void run();
  setInterval(run, CHECK_EVERY_MS);
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') void run(); });
  window.addEventListener('online', () => void run());
}
