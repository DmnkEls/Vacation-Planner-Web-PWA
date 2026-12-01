// Web Push im Browser (#28): Gerät bei der Anwendung anmelden, Status lesen und verständliche Hinweise, wenn Push
// hier nicht geht. Die eigentliche Zustellung (RFC 8030/8291/8292) macht das Backend; hier gibt es nur die
// Browser-Seite: Service Worker, PushManager, Berechtigung.

/** Ob Push in diesem Browser auf dieser Seite möglich ist; wenn nicht, warum. */
export type PushSupport =
  | { ok: true; permission: NotificationPermission }
  | { ok: false; reason: 'insecure' | 'unsupported' | 'denied' };

/** Push ist nicht möglich – der Grund ist schon als Hinweis formuliert. */
export class PushUnavailable extends Error {
  constructor(readonly reason: 'insecure' | 'unsupported' | 'denied') {
    super(pushReason(reason));
    this.name = 'PushUnavailable';
  }
}

function pushReason(reason: 'insecure' | 'unsupported' | 'denied'): string {
  switch (reason) {
    case 'insecure':
      return 'Push funktioniert nur in der installierten App oder über HTTPS – diese Seite ist unverschlüsselt geöffnet.';
    case 'unsupported':
      return 'Dieser Browser kann keine Push-Benachrichtigungen.';
    case 'denied':
      return 'Benachrichtigungen sind für diese Seite blockiert. Erlaube sie in den Einstellungen des Browsers oder des Geräts.';
  }
}

/** Hinweis, warum Push hier nicht geht; `null`, wenn alles möglich ist. */
export function pushHint(support: PushSupport): string | null {
  return support.ok ? null : pushReason(support.reason);
}

export function pushSupport(): PushSupport {
  if (typeof window === 'undefined' || !window.isSecureContext) return { ok: false, reason: 'insecure' };
  const supported =
    typeof navigator !== 'undefined' && !!navigator.serviceWorker &&
    typeof PushManager !== 'undefined' && typeof Notification !== 'undefined'; // manche In-App-Browser haben den Schlüssel, aber nichts dahinter
  if (!supported) return { ok: false, reason: 'unsupported' };
  if (Notification.permission === 'denied') return { ok: false, reason: 'denied' };
  return { ok: true, permission: Notification.permission };
}

/** Fragt die Berechtigung ein, wenn sie noch offen ist (Safari braucht dafür eine Nutzergeste). */
export async function ensurePermission(): Promise<NotificationPermission> {
  if (Notification.permission !== 'default') return Notification.permission;
  return Notification.requestPermission();
}

/** base64url (ohne Padding, wie der VAPID-Schlüssel geliefert wird) in Bytes für `applicationServerKey`. */
export function urlBase64ToBytes(value: string): Uint8Array {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
  const raw = atob(padded);
  return Uint8Array.from(raw, (c) => c.charCodeAt(0));
}

/** Aktuelle Push-Anmeldung dieses Browsers (oder `null`, noch nie angemeldet). */
export async function currentSubscription(): Promise<PushSubscription | null> {
  if (typeof navigator === 'undefined' || !navigator.serviceWorker) return null;
  const registration = await navigator.serviceWorker.getRegistration();
  if (!registration || !registration.pushManager) return null;
  return (await registration.pushManager.getSubscription()) ?? null;
}

/** Meldet dieses Gerät beim Push-Dienst an. Wirft `PushUnavailable`, wenn die Berechtigung fehlt. */
export async function subscribeDevice(applicationServerKey: string): Promise<PushSubscription> {
  const support = pushSupport();
  if (!support.ok) throw new PushUnavailable(support.reason);
  if ((await ensurePermission()) !== 'granted') throw new PushUnavailable('denied');
  const registration = await navigator.serviceWorker.ready;
  return registration.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: urlBase64ToBytes(applicationServerKey) as BufferSource,
  });
}

/** Meldet diesen Browser beim Push-Dienst ab; `true`, wenn eine Anmeldung bestand. */
export async function unsubscribeDevice(): Promise<boolean> {
  const subscription = await currentSubscription();
  return subscription ? subscription.unsubscribe() : false;
}

/** Anmeldung so, wie das Backend sie speichert: Endpunkt, Schlüssel, Kennung des Browsers. */
export function subscriptionBody(subscription: PushSubscription): {
  endpoint: string;
  keys: { p256dh: string; auth: string };
  userAgent: string;
} {
  const keys = subscription.getKey('p256dh');
  const auth = subscription.getKey('auth');
  return {
    endpoint: subscription.endpoint,
    keys: { p256dh: keys ? base64Bytes(new Uint8Array(keys)) : '', auth: auth ? base64Bytes(new Uint8Array(auth)) : '' },
    userAgent: typeof navigator === 'undefined' ? '' : navigator.userAgent,
  };
}

function base64Bytes(bytes: Uint8Array): string {
  let raw = '';
  bytes.forEach((b) => { raw += String.fromCharCode(b); });
  return btoa(raw);
}

/** Zeitstempel aus dem Backend (UTC, ISO) in lokaler Zeit: „29. Nov. 2026, 10:04“. */
export function formatStamp(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const day = date.toLocaleDateString('de-DE', { day: 'numeric', month: 'short', year: 'numeric' });
  return `${day}, ${date.toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })}`;
}

/** Kurzer Name des Browsers für die Geräteliste: „Safari · iPhone“, „Chrome · Android“, sonst „Gerät“. */
export function deviceLabel(userAgent: string | null | undefined): string {
  if (!userAgent) return 'Unbekanntes Gerät';
  const ua = userAgent;
  const browser =
    /Edg\//.test(ua) ? 'Edge' :
    /OPR\/|Opera/.test(ua) ? 'Opera' :
    /SamsungBrowser/.test(ua) ? 'Samsung Internet' :
    /Firefox\/|FxiOS/.test(ua) ? 'Firefox' :
    /CriOS/.test(ua) ? 'Chrome' :
    /Chrome\//.test(ua) ? 'Chrome' :
    /Safari\//.test(ua) ? 'Safari' : null;
  const os =
    /iPhone/.test(ua) ? 'iPhone' :
    /iPad/.test(ua) ? 'iPad' :
    /Android/.test(ua) ? 'Android' :
    /Mac OS X|Macintosh/.test(ua) ? 'Mac' :
    /Windows/.test(ua) ? 'Windows' :
    /Linux/.test(ua) ? 'Linux' :
    /CrOS/.test(ua) ? 'ChromeOS' : null;
  if (browser && os) return `${browser} · ${os}`;
  if (browser) return browser;
  if (os) return `Browser · ${os}`;
  return 'Unbekanntes Gerät';
}
