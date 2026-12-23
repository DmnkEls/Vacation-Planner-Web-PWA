// Offene Dialoge in der Reihenfolge des Öffnens: Escape, Tab und die Zurück-Taste gelten nur für den obersten.
//
// Zurück-Taste (Android, Wischgeste, Browser): Solange ein Dialog offen ist, liegt ein zusätzlicher Eintrag mit derselben
// Adresse im Verlauf. „Zurück“ verbraucht nur ihn und schließt den Dialog, statt die Seite zu verlassen. Es gibt höchstens
// einen solchen Eintrag, egal wie viele Dialoge übereinander liegen. Der Router bekommt davon nichts mit.
import type { Router } from 'vue-router';

interface OpenSheet { id: symbol; back: () => void }
const open: OpenSheet[] = [];

export function pushSheet(id: symbol, back: () => void = () => undefined): void {
  open.push({ id, back });
  schedule();
}
export function popSheet(id: symbol): void {
  open.splice(0, open.length, ...open.filter((x) => x.id !== id));
  schedule();
}
export const isTopSheet = (id: symbol) => open[open.length - 1]?.id === id;

const FLAG = 'sheet';
/** Kommt „popstate“ nach dem eigenen Zurückgehen nicht, geht es nach dieser Zeit trotzdem weiter. */
const LEAVE_TIMEOUT_MS = 1000;

let installed = false;
/** Adresse, zu der der zusätzliche Eintrag gehört; null: Es gibt gerade keinen. */
let entry: string | null = null;
let navigating = false;
let timer: ReturnType<typeof setTimeout> | undefined;
let leaving: { promise: Promise<void>; done: () => void } | null = null;

/** Erst nach dem aktuellen Durchlauf abgleichen: Schließt ein Dialog und öffnet zugleich der nächste, bleibt der Eintrag. */
function schedule(): void {
  if (!installed) return;
  clearTimeout(timer);
  timer = setTimeout(sync, 0);
}

function sync(): void {
  if (leaving || navigating) return; // beide rufen danach selbst wieder auf
  if (open.length && entry === null) {
    window.history.pushState({ ...window.history.state, [FLAG]: true }, '');
    entry = window.location.href;
  } else if (!open.length && entry !== null) {
    void leaveEntry();
  }
}

/** Geht vom zusätzlichen Eintrag zurück auf den der Seite. */
function leaveEntry(): Promise<void> {
  if (leaving) return leaving.promise;
  if (entry === null) return Promise.resolve();
  let resolve: () => void = () => undefined;
  const promise = new Promise<void>((r) => { resolve = r; });
  const mine = {
    promise,
    done: () => {
      if (leaving !== mine) return;
      leaving = null;
      entry = null;
      resolve();
      schedule();
    },
  };
  leaving = mine;
  setTimeout(mine.done, LEAVE_TIMEOUT_MS);
  window.history.back();
  return promise;
}

function onPopState(e: PopStateEvent): void {
  if (!installed) return;
  const flagged = !!(e.state as Record<string, unknown> | null)?.[FLAG];
  if (entry !== null && !flagged && window.location.href === entry) {
    e.stopImmediatePropagation(); // gleiche Seite – für den Router ist nichts passiert
    if (leaving) {
      leaving.done();
      return;
    }
    entry = null;
    open[open.length - 1]?.back();
    schedule(); // bleibt ein Dialog offen (Rückfrage, darunterliegendes Formular), braucht er wieder einen Eintrag
    return;
  }
  // „Vorwärts“ oder ein Neuladen bei offenem Dialog: Den Eintrag gibt es, den Dialog nicht mehr
  entry = flagged ? window.location.href : null;
  schedule();
}

/**
 * Muss vor `createWebHistory()` laufen: Der Router hört auf dasselbe Ereignis, und am Fenster ruft der Browser die
 * Empfänger in der Reihenfolge ihrer Anmeldung auf (Chrome auch bei `capture`).
 */
export function listenForBack(): void {
  window.addEventListener('popstate', onPopState, { capture: true });
}

/** Einmal beim Start, vor `app.use(router)`. */
export function installSheetHistory(router: Router): void {
  installed = true;
  if ((window.history.state as Record<string, unknown> | null)?.[FLAG]) entry = window.location.href;
  router.beforeEach(async () => {
    navigating = true;
    clearTimeout(timer);
    await leaveEntry(); // sonst läge der Eintrag des Dialogs zwischen den beiden Seiten
  });
  const settled = () => {
    navigating = false;
    schedule();
  };
  router.afterEach(settled);
  router.onError(settled);
}
