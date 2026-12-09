// Offline-first-Schicht (ADR-0013): Lese-Cache, Änderungswarteschlange, Synchronisation.
// Ohne Abhängigkeit vom Netz-Code: `send` wird injiziert, damit die Logik testbar ist.
import { ref } from 'vue';

export interface HttpResult {
  status: number;
  data: unknown;
  /** Server meldet: diese Änderung (Idempotency-Key) wurde schon übernommen; `data` ist dann die ursprüngliche Antwort. */
  replay?: boolean;
  /** Sekunden aus `Retry-After`, falls der Server „später erneut versuchen“ meldet. */
  retryAfter?: number;
}
/** Wirft einen TypeError bei Netzfehler (wie fetch). */
export type Send = (method: string, path: string, body: unknown, headers: Record<string, string>) => Promise<HttpResult>;

export interface KeyValueStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
  key(index: number): string | null;
  readonly length: number;
}

export interface QueuedOp {
  id: string;
  method: 'POST' | 'PUT' | 'DELETE';
  path: string;
  body?: unknown;
  at: number;
  /** Kurzbeschreibung für Fehlermeldungen („Eintrag ‚Zelt' hinzufügen"). */
  label: string;
}
export interface FailedOp extends QueuedOp {
  error: string;
}

export class OfflineUnavailableError extends Error {
  constructor() {
    super('Dafür brauchst du eine Internetverbindung.');
  }
}

interface Deps {
  send: Send;
  storage: KeyValueStorage;
  isOnline: () => boolean;
  newId: () => string;
  today: () => string;
}

const CACHE = 'vp:c:';
const QUEUE = 'vp:queue';
const FAILED = 'vp:failed';

const isNetworkError = (e: unknown) => e instanceof TypeError;
/**
 * Vorübergehend: Server- oder Sitzungsproblem, oder dieselbe Änderung wird gerade noch verarbeitet
 * (409 mit Retry-After ohne Replay, #74). Die Änderung bleibt in der Warteschlange.
 */
const isTransient = (res: HttpResult) =>
  res.status >= 500 || res.status === 401 || res.status === 429
  || (res.status === 409 && !res.replay && res.retryAfter !== undefined);
/** Ersetzt eine Platzhalter-ID überall im Body (z. B. in `itemIds` beim Umsortieren). */
function replaceInBody(body: unknown, tmp: string, realId: string): unknown {
  if (body === undefined) return body;
  const raw = JSON.stringify(body);
  return raw.includes(tmp) ? JSON.parse(raw.split(tmp).join(realId)) : body;
}
const roundCents = (n: number) => Math.round(n * 100) / 100;
/** Verständliche Texte, wenn der Server keinen eigenen liefert – etwa bei 502, solange das Backend neu startet. */
export const STATUS_TEXTS: Record<number, string> = {
  400: 'Die Angaben passen so nicht – bitte prüfen und noch einmal versuchen.',
  401: 'Deine Anmeldung ist abgelaufen – bitte neu anmelden.',
  403: 'Dafür fehlen dir die Rechte in dieser Reise.',
  404: 'Nicht gefunden – vielleicht wurde es inzwischen gelöscht.',
  408: 'Der Server hat zu lange gebraucht – bitte noch einmal versuchen.',
  409: 'Das hat sich inzwischen geändert – bitte neu laden und noch einmal versuchen.',
  413: 'Das ist zu groß zum Hochladen.',
  429: 'Gerade zu viele Anfragen – bitte einen Moment warten.',
  500: 'Auf dem Server ist etwas schiefgegangen. Bitte später noch einmal versuchen.',
  502: 'Der Server ist gerade nicht erreichbar – vermutlich startet er nach einem Update neu. Bitte in einer Minute noch einmal versuchen.',
  503: 'Der Server ist gerade nicht verfügbar – vermutlich startet er nach einem Update neu. Bitte in einer Minute noch einmal versuchen.',
  504: 'Der Server antwortet gerade nicht. Bitte in einer Minute noch einmal versuchen.',
};

/** Allgemeine Titel, die Spring ohne eigenen Text schickt – dann lieber unser verständlicher Text. */
const GENERIC = /^(Bad Request|Unauthorized|Forbidden|Not Found|Conflict|Internal Server Error|Bad Gateway|Service Unavailable|Gateway Timeout)$/i;

export const problemText = (data: unknown, status: number): string => {
  const d = data as { detail?: unknown; title?: unknown } | null;
  const detail = typeof d?.detail === 'string' && d.detail.trim() && !GENERIC.test(d.detail.trim()) ? d.detail : null;
  // 503 mit eigenem Text: ein externer Dienst (z. B. OpenStreetMap) fehlt, nicht unser Server – dann dessen Text,
  // sonst hieße es fälschlich „startet nach einem Update neu“.
  // 404: die Server-Meldung nennt die interne ID („Trip nicht gefunden: 3f2a…“), das ist für Nutzer wertlos.
  if (status === 404) return STATUS_TEXTS[404];
  if (detail && (status < 500 || status === 503)) return detail;
  const fallback = STATUS_TEXTS[status] ?? (status >= 500 ? STATUS_TEXTS[500] : null);
  if (fallback) return fallback;
  const title = typeof d?.title === 'string' && !GENERIC.test(d.title) ? d.title : null;
  return detail ?? title ?? `Unerwarteter Fehler (Code ${status}). Bitte noch einmal versuchen.`;
};

/** Lesbare Beschreibung für die Fehlerliste. */
function describe(method: string, path: string, body: unknown): string {
  const b = (body ?? {}) as Record<string, unknown>;
  // Packlisten-Vorlagen (#50): vor den Packlisten-Regeln, weil ihre Pfade ebenfalls auf /packing/… enden
  if (/\/trips\/[^/]+\/packing\/templates$/.test(path) && method === 'POST') return `Vorlage „${String(b.name ?? '')}“ aus der Packliste anlegen`;
  if (/\/trips\/[^/]+\/packing\/templates\/[^/]+$/.test(path)) return 'Vorlage an die Packliste anhängen';
  if (/^\/api\/v1\/packing\/templates$/.test(path) && method === 'POST') return `Vorlage „${String(b.name ?? '')}“ anlegen`;
  if (/^\/api\/v1\/packing\/templates\/[^/]+$/.test(path) && method === 'PUT') return 'Vorlage umbenennen';
  if (/^\/api\/v1\/packing\/templates\/[^/]+$/.test(path) && method === 'DELETE') return 'Vorlage löschen';
  if (/^\/api\/v1\/packing\/templates\/[^/]+\/items$/.test(path)) return `Vorlageneintrag „${String(b.text ?? '')}“ hinzufügen`;
  if (/^\/api\/v1\/packing\/templates\/[^/]+\/items\/order$/.test(path)) return 'Vorlageneinträge umsortieren';
  if (/^\/api\/v1\/packing\/templates\/[^/]+\/items\/[^/]+$/.test(path) && method === 'PUT') return 'Vorlageneintrag umbenennen';
  if (/^\/api\/v1\/packing\/templates\/[^/]+\/items\/[^/]+$/.test(path) && method === 'DELETE') return 'Vorlageneintrag entfernen';
  if (/^\/api\/v1\/packing\/templates\/settings$/.test(path)) return 'Standard-Vorlagen festlegen';
  if (/\/packing$/.test(path) && method === 'POST') return `Packlisteneintrag „${String(b.text ?? '')}“ hinzufügen`;
  if (/\/packing\/[^/]+\/toggle$/.test(path)) return 'Packlisteneintrag abhaken';
  if (/\/packing\/[^/]+$/.test(path) && method === 'DELETE') return 'Packlisteneintrag entfernen';
  if (/\/expenses\/[^/]+$/.test(path) && method === 'DELETE') return 'Ausgabe löschen';
  if (/\/expenses$/.test(path)) return `Ausgabe „${String(b.description ?? 'ohne Beschreibung')}" erfassen`;
  if (/\/records$/.test(path)) return 'Einzahlung im Sparplan';
  if (method === 'PUT' && /\/trips\/[^/]+$/.test(path)) return 'Reise bearbeiten';
  if (/\/routes$/.test(path) && method === 'POST') return 'Strecke hinzufügen';
  if (/\/routes\/[^/]+$/.test(path) && method === 'DELETE') return 'Strecke löschen';
  if (/\/routes\/[^/]+$/.test(path) && method === 'PUT') return 'Strecke bearbeiten';
  if (/\/activities$/.test(path) && method === 'POST') return `Aktivität „${String(b.title ?? '')}“ hinzufügen`;
  if (/\/activities\/order$/.test(path)) return 'Aktivitäten umsortieren';
  if (/\/activities\/[^/]+$/.test(path) && method === 'PUT') return `Aktivität „${String(b.title ?? '')}“ bearbeiten`;
  if (/\/activities\/[^/]+$/.test(path) && method === 'DELETE') return 'Aktivität löschen';
  if (/\/accommodation-options\/[^/]+$/.test(path) && method === 'DELETE') return 'Unterkunfts-Option löschen';
  if (/\/accommodation-options$/.test(path) && method === 'POST') return `Unterkunft „${String(b.name ?? '')}“ hinzufügen`;
  if (/\/accommodation-options\/[^/]+$/.test(path) && method === 'PUT') return `Unterkunft „${String(b.name ?? '')}“ bearbeiten`;
  return `${method} ${path}`;
}

export function createOfflineClient(deps: Deps) {
  const { storage } = deps;
  const online = ref(deps.isOnline());
  const pending = ref<QueuedOp[]>(read<QueuedOp[]>(QUEUE, []));
  const failed = ref<FailedOp[]>(read<FailedOp[]>(FAILED, []));
  const syncing = ref(false);

  function read<T>(key: string, fallback: T): T {
    try {
      const raw = storage.getItem(key);
      return raw ? (JSON.parse(raw) as T) : fallback;
    } catch {
      return fallback;
    }
  }
  function write(key: string, value: unknown) {
    try {
      storage.setItem(key, JSON.stringify(value));
    } catch {
      /* Speicher voll oder nicht verfügbar: Cache ist nur eine Hilfe */
    }
  }
  const getCache = <T>(path: string): T | undefined => read<T | undefined>(CACHE + path, undefined);
  const setCache = (path: string, value: unknown) => write(CACHE + path, value);
  const saveQueue = () => write(QUEUE, pending.value);
  const saveFailed = () => write(FAILED, failed.value);

  /** Ersetzt eine Platzhalter-ID in allen gemerkten Antworten (nach erfolgreichem Senden). */
  function replaceIdInCache(tmp: string, realId: string) {
    for (let i = 0; i < storage.length; i++) {
      const k = storage.key(i);
      if (!k || !k.startsWith(CACHE)) continue;
      const raw = storage.getItem(k);
      if (raw && raw.includes(tmp)) {
        try { storage.setItem(k, raw.split(tmp).join(realId)); } catch { /* Speicher voll: Cache ist nur eine Hilfe */ }
      }
    }
  }

  function clear() {
    const keys: string[] = [];
    for (let i = 0; i < storage.length; i++) {
      const k = storage.key(i);
      if (k && k.startsWith('vp:')) keys.push(k);
    }
    keys.forEach((k) => storage.removeItem(k));
    pending.value = [];
    failed.value = [];
  }

  // ---- lokale Entsprechung einer Änderung (optimistisch) ----

  type CachedItem = { id: string; text: string; checked: boolean; position: number };

  /** Vergleichsschlüssel wie im Backend (`PackingText.same`): Groß-/Kleinschreibung und Leerraum egal. */
  const textKey = (text: string) => text.trim().split(/\s+/).join(' ').toLowerCase();
  const nextPosition = (list: CachedItem[]) => list.reduce((max, i) => Math.max(max, i.position ?? 0), -1) + 1;

  /** Hängt Texte ans Listenende, die (nach `textKey`) noch nicht dabeistehen; liefert die neuen Einträge. */
  function appendMissing(key: string, texts: string[]): CachedItem[] | null {
    const list = getCache<CachedItem[]>(key);
    if (!list) return null;
    const have = new Set(list.map((i) => textKey(i.text)));
    const created: CachedItem[] = [];
    let position = nextPosition(list);
    for (const text of texts) {
      if (have.has(textKey(text))) continue;
      have.add(textKey(text));
      created.push({ id: `tmp-${deps.newId()}`, text, checked: false, position: position++ });
    }
    setCache(key, [...list, ...created]);
    return created;
  }

  /** Rechnet die Änderung in den Cache ein und liefert die lokale Antwort; null = offline nicht möglich. */
  function applyLocal(op: QueuedOp): { result: unknown } | null {
    const body = (op.body ?? {}) as Record<string, unknown>;
    let m: RegExpMatchArray | null;

    if (op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/packing$/))) {
      const key = `/api/v1/trips/${m[1]}/packing`;
      const list = getCache<CachedItem[]>(key);
      if (!list) return null;
      const item: CachedItem = { id: `tmp-${op.id}`, text: String(body.text ?? ''), checked: false, position: nextPosition(list) };
      setCache(key, [...list, item]);
      return { result: item };
    }
    // Vorlage anhängen (#50): funktioniert offline mit der zuletzt geladenen Vorlagenliste (ADR-0026)
    if (op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/packing\/templates\/([^/]+)$/))) {
      const templates = getCache<{ id: string; items: { text: string }[] }[]>('/api/v1/packing/templates');
      const template = templates?.find((t) => t.id === m![2]);
      if (!template) return null;
      const created = appendMissing(`/api/v1/trips/${m[1]}/packing`, template.items.map((i) => i.text));
      return created ? { result: created } : null;
    }
    if (op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/packing\/([^/]+)\/toggle$/))) {
      const key = `/api/v1/trips/${m[1]}/packing`;
      const list = getCache<CachedItem[]>(key);
      const item = list?.find((i) => i.id === m![2]);
      if (!list || !item) return null;
      const updated = { ...item, checked: !item.checked };
      setCache(key, list.map((i) => (i.id === item.id ? updated : i)));
      return { result: updated };
    }
    if (op.method === 'DELETE' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/packing\/([^/]+)$/))) {
      const key = `/api/v1/trips/${m[1]}/packing`;
      const list = getCache<{ id: string }[]>(key);
      if (!list) return null;
      setCache(key, list.filter((i) => i.id !== m![2]));
      return { result: undefined };
    }
    if (op.method === 'DELETE' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses\/([^/]+)$/))) {
      const key = `/api/v1/trips/${m[1]}/expenses`;
      const list = getCache<{ id: string }[]>(key);
      if (!list) return null;
      setCache(key, list.filter((i) => i.id !== m![2]));
      return { result: undefined };
    }
    if (op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses$/))) {
      const key = `/api/v1/trips/${m[1]}/expenses`;
      const list = getCache<unknown[]>(key);
      const me = getCache<{ userId: string }>('/api/v1/me');
      if (!list || !me) return null;
      const expense = {
        id: `tmp-${op.id}`,
        payerId: (body.payerId as string | undefined) ?? me.userId,
        amount: body.amount,
        description: body.description ?? null,
        date: deps.today(),
        participants: body.participants ?? [],
      };
      setCache(key, [expense, ...list]);
      return { result: expense };
    }
    if (op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/savings-plans\/([^/]+)\/records$/))) {
      const planId = m[1];
      for (let i = 0; i < storage.length; i++) {
        const k = storage.key(i);
        if (!k || !k.startsWith(CACHE) || !k.endsWith('/savings-plan')) continue;
        const plan = read<Record<string, number | string | boolean> | undefined>(k, undefined);
        if (plan && plan.id === planId) {
          const saved = Number(plan.savedAmount) + Number(body.amount);
          const target = Number(plan.targetAmount);
          const updated = {
            ...plan,
            savedAmount: saved,
            remaining: Math.max(0, target - saved),
            progress: Math.min(1, saved / target),
            goalReached: saved >= target,
          };
          write(k, updated);
          return { result: updated };
        }
      }
      return null;
    }
    // Löschen aus einer Liste der Reise (#76): Strecken, Aktivitäten, Unterkunfts-Optionen
    if (op.method === 'DELETE' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/(routes|activities|accommodation-options)\/([^/]+)$/))) {
      const key = `/api/v1/trips/${m[1]}/${m[2]}`;
      const list = getCache<{ id: string }[]>(key);
      if (!list) return null;
      setCache(key, list.filter((i) => i.id !== m![3]));
      return { result: undefined };
    }
    // Aktivitäten anlegen und bearbeiten (#76): Antwort = Anfrage + Felder, die der Server ableitet
    if ((op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/activities$/)))
      || (op.method === 'PUT' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/activities\/([^/]+)$/)))) {
      const key = `/api/v1/trips/${m[1]}/activities`;
      const list = getCache<Record<string, unknown>[]>(key);
      if (!list) return null;
      const existing = m[2] ? list.find((a) => a.id === m![2]) : undefined;
      if (m[2] && !existing) return null;
      const amount = body.amount == null ? null : Number(body.amount);
      const activity = {
        ...(existing ?? { createdAt: new Date(Date.now()).toISOString(), position: list.reduce((n, a) => Math.max(n, Number(a.position ?? 0)), -1) + 1 }),
        ...body,
        id: m[2] ?? `tmp-${op.id}`,
        tripId: m[1],
        tripCurrency: (existing?.tripCurrency ?? list[0]?.tripCurrency ?? 'EUR') as string,
        amountInTripCurrency: amount == null ? null : roundCents(amount * Number(body.exchangeRate ?? 1)),
      };
      setCache(key, existing ? list.map((a) => (a.id === existing.id ? activity : a)) : [...list, activity]);
      return { result: activity };
    }
    // Unterkunfts-Optionen anlegen und bearbeiten (#76): Preise wie im Backend (OptionPrice) – Gesamtpreis und
    // Preis je Nacht aus Betrag, Einheit und Nächten, umgerechnet mit dem erfassten Kurs, auf Cent gerundet
    if ((op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/accommodation-options$/)))
      || (op.method === 'PUT' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/accommodation-options\/([^/]+)$/)))) {
      const key = `/api/v1/trips/${m[1]}/accommodation-options`;
      const list = getCache<Record<string, unknown>[]>(key);
      if (!list) return null;
      const existing = m[2] ? list.find((o) => o.id === m![2]) : undefined;
      if (m[2] && !existing) return null;
      const tripCurrency = String(existing?.tripCurrency ?? list[0]?.tripCurrency ?? 'EUR');
      const amount = body.amount == null ? null : roundCents(Number(body.amount));
      const unit = body.priceUnit === 'PER_NIGHT' ? 'PER_NIGHT' : 'TOTAL';
      const nights = body.nights == null ? null : Number(body.nights);
      const currency = String(body.currency ?? tripCurrency).toUpperCase();
      const rate = currency === tripCurrency ? 1 : Number(body.exchangeRate ?? NaN);
      if (amount != null && !Number.isFinite(rate)) return null; // Fremdwährung ohne Kurs: entscheidet der Server
      const total = amount == null ? null : unit === 'PER_NIGHT' ? (nights == null ? null : roundCents(amount * nights)) : amount;
      const perNight = amount == null ? null : unit === 'PER_NIGHT' ? amount : (nights == null ? null : roundCents(amount / nights));
      const convert = (v: number | null) => (v == null ? null : rate === 1 ? v : roundCents(v * rate));
      const option = {
        ...(existing ?? {
          createdAt: new Date(Date.now()).toISOString(),
          status: 'WATCHING',
          position: list.reduce((n, o) => Math.max(n, Number(o.position ?? 0)), -1) + 1,
        }),
        ...body,
        id: m[2] ?? `tmp-${op.id}`,
        tripId: m[1],
        tripCurrency,
        amount,
        priceUnit: unit,
        currency,
        exchangeRate: rate,
        priceTotal: total,
        pricePerNight: perNight,
        priceTotalInTripCurrency: convert(total),
        pricePerNightInTripCurrency: convert(perNight),
      };
      setCache(key, existing ? list.map((o) => (o.id === existing.id ? option : o)) : [...list, option]);
      return { result: option };
    }
    // Strecken anlegen und bearbeiten (#76): Tage aus den Zeitpunkten, Kosten als eigenes Objekt
    if ((op.method === 'POST' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/routes$/)))
      || (op.method === 'PUT' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)\/routes\/([^/]+)$/)))) {
      const key = `/api/v1/trips/${m[1]}/routes`;
      const list = getCache<Record<string, unknown>[]>(key);
      if (!list) return null;
      const existing = m[2] ? list.find((r) => r.id === m![2]) : undefined;
      if (m[2] && !existing) return null;
      const { amount, currency, exchangeRate, ...rest } = body;
      const rate = Number(exchangeRate ?? 1);
      const route: Record<string, unknown> = {
        ...(existing ?? { createdAt: new Date(Date.now()).toISOString() }),
        ...rest,
        id: m[2] ?? `tmp-${op.id}`,
        // Zeitpunkte tragen die Ortszeit samt Versatz: das Datum vorne ist der Tag vor Ort
        departureDay: String(body.departureAt ?? '').slice(0, 10),
        arrivalDay: String(body.arrivalAt ?? '').slice(0, 10),
        cost: amount == null ? null : {
          amount: Number(amount), currency: String(currency ?? 'EUR'), exchangeRate: rate,
          amountInTripCurrency: roundCents(Number(amount) * rate),
        },
      };
      const next = existing ? list.map((r) => (r.id === existing.id ? route : r)) : [...list, route];
      next.sort((a, b) => Date.parse(String(a.departureAt)) - Date.parse(String(b.departureAt)));
      setCache(key, next);
      return { result: route };
    }
    if (op.method === 'PUT' && (m = op.path.match(/^\/api\/v1\/trips\/([^/]+)$/))) {
      const key = `/api/v1/trips/${m[1]}`;
      const trip = getCache<Record<string, unknown>>(key);
      if (!trip) return null;
      const updated = { ...trip, ...body };
      setCache(key, updated);
      const all = getCache<{ id: string }[]>('/api/v1/trips');
      if (all) setCache('/api/v1/trips', all.map((t) => (t.id === m![1] ? { ...t, ...body } : t)));
      return { result: updated };
    }
    return null;
  }

    // ---- Anfragen ----

  async function request<T>(method: string, path: string, body?: unknown, label = ''): Promise<T> {
    if (method === 'GET') return get<T>(path);
    return mutate<T>(method as QueuedOp['method'], path, body, label);
  }

  async function get<T>(path: string): Promise<T> {
    if (deps.isOnline() && pending.value.length) await flush();
    if (deps.isOnline()) {
      try {
        const res = await deps.send('GET', path, undefined, {});
        // Nicht blind „online“: Eine Antwort, die noch unterwegs war, als das Netz wegfiel, darf den
        // Offline-Zustand nicht überschreiben (gefunden im Ende-zu-Ende-Test, „Synchronisiere …“ statt „Offline.“).
        online.value = deps.isOnline();
        if (res.status >= 400) throw new Error(problemText(res.data, res.status));
        setCache(path, res.data ?? null); // kein Inhalt (204) als null merken
        return res.data as T;
      } catch (e) {
        if (!isNetworkError(e)) throw e;
        online.value = false;
      }
    }
    const cached = getCache<T>(path);
    if (cached !== undefined) return cached;
    throw new Error('Du bist offline und diese Daten wurden noch nicht geladen.');
  }

  async function mutate<T>(method: QueuedOp['method'], path: string, body: unknown, label: string): Promise<T> {
    if (deps.isOnline() && pending.value.length) await flush();
    const op: QueuedOp = { id: deps.newId(), method, path, body, at: Date.now(), label: label || describe(method, path, body) };
    // Reihenfolge wahren: solange etwas wartet (Netz weg), hängt sich jede Änderung hinten an.
    if (deps.isOnline() && pending.value.length === 0) {
      try {
        const res = await deps.send(method, path, body, { 'Idempotency-Key': op.id });
        online.value = deps.isOnline();
        if (res.status >= 400 && !res.replay) throw new Error(problemText(res.data, res.status));
        // Gemerkte Antworten mitziehen: sonst kennt der Cache z. B. einen eben angelegten Packlisteneintrag
        // nicht, und ihn offline abzuhaken scheitert mit „Dafür brauchst du eine Internetverbindung“ (#81).
        try {
          if (applyLocal(op)) {
            const realId = (res.data as { id?: string } | undefined)?.id;
            if (realId) replaceIdInCache(`tmp-${op.id}`, realId);
          }
        } catch {
          /* Cache ist nur eine Hilfe; der nächste Abruf bringt den Serverstand */
        }
        return res.data as T;
      } catch (e) {
        if (!isNetworkError(e)) throw e;
        online.value = false;
      }
    }
    const local = applyLocal(op);
    if (!local) throw new OfflineUnavailableError();
    pending.value = [...pending.value, op];
    saveQueue();
    if (deps.isOnline()) void flush();
    return local.result as T;
  }

  // ---- Synchronisation ----

  let flushing: Promise<void> | null = null;

  function flush(): Promise<void> {
    if (flushing) return flushing;
    flushing = doFlush().finally(() => { flushing = null; });
    return flushing;
  }

  async function doFlush(): Promise<void> {
    // Ohne Netz oder ohne gültige Sitzung (Offline-Start, #73) gar nicht erst senden.
    if (!pending.value.length || !deps.isOnline()) return;
    syncing.value = true;
    let changed = false;
    try {
      while (pending.value.length) {
        const op = pending.value[0];
        let res: HttpResult;
        try {
          res = await deps.send(op.method, op.path, op.body, { 'Idempotency-Key': op.id });
        } catch (e) {
          if (isNetworkError(e)) { online.value = false; }
          break; // später erneut versuchen (Netz weg oder Sitzung abgelaufen)
        }
        online.value = deps.isOnline();
        if (isTransient(res)) break; // später erneut versuchen
        pending.value = pending.value.slice(1);
        changed = true;
        if (res.status >= 400 && !res.replay) {
          failed.value = [...failed.value, { ...op, error: problemText(res.data, res.status) }];
          saveFailed();
        } else {
          // Platzhalter-ID durch die echte ersetzen, damit spätere Änderungen sie treffen
          const realId = (res.data as { id?: string } | undefined)?.id;
          if (realId) {
            const tmp = `tmp-${op.id}`;
            pending.value = pending.value.map((p) => ({
              ...p,
              path: p.path.split(tmp).join(realId),
              body: replaceInBody(p.body, tmp, realId),
            }));
          }
        }
        saveQueue();
      }
    } finally {
      syncing.value = false;
    }
    if (changed && typeof window !== 'undefined') window.dispatchEvent(new Event('vp-synced'));
  }

  function setOnline(value: boolean) {
    online.value = value;
    if (value) void flush();
  }

  function dismissFailed() {
    failed.value = [];
    saveFailed();
    if (typeof window !== 'undefined') window.dispatchEvent(new Event('vp-synced'));
  }

  /** Warteschlange und Fehlerliste neu aus dem Speicher lesen (nach dem Laden aus IndexedDB, #76). */
  function reload() {
    pending.value = read<QueuedOp[]>(QUEUE, []);
    failed.value = read<FailedOp[]>(FAILED, []);
  }

  return { online, pending, failed, syncing, request, flush, setOnline, dismissFailed, clear, getCache, reload };
}
