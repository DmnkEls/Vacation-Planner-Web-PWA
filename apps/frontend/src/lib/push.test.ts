// @vitest-environment happy-dom
import { afterEach, describe, expect, it } from 'vitest';
import { deviceLabel, formatStamp, pushHint, pushSupport, PushUnavailable, urlBase64ToBytes } from './push';

// Browser-Eigenschaften, die `pushSupport` liest, je Test umbiegen und am Ende wiederherstellen.
const original = {
  secure: Object.getOwnPropertyDescriptor(window, 'isSecureContext'),
  notification: (globalThis as Record<string, unknown>).Notification,
  pushManager: (globalThis as Record<string, unknown>).PushManager,
  serviceWorker: Object.getOwnPropertyDescriptor(navigator, 'serviceWorker'),
};
function browser(over: { secure?: boolean; permission?: string; serviceWorker?: boolean; pushManager?: boolean; notification?: boolean }) {
  Object.defineProperty(window, 'isSecureContext', { value: over.secure ?? true, configurable: true });
  const g = globalThis as Record<string, unknown>;
  if (over.notification === false) delete g.Notification;
  else g.Notification = { permission: over.permission ?? 'granted' };
  if (over.pushManager === false) delete g.PushManager;
  else g.PushManager = class {};
  Object.defineProperty(navigator, 'serviceWorker', { value: over.serviceWorker === false ? undefined : {}, configurable: true });
}
afterEach(() => {
  if (original.secure) Object.defineProperty(window, 'isSecureContext', original.secure);
  else Reflect.deleteProperty(window, 'isSecureContext');
  const g = globalThis as Record<string, unknown>;
  if (original.notification) g.Notification = original.notification;
  if (original.pushManager) g.PushManager = original.pushManager;
  if (original.serviceWorker) Object.defineProperty(navigator, 'serviceWorker', original.serviceWorker);
});

describe('pushSupport: geht Push hier, und wenn nicht, warum', () => {
  it('HTTP ohne Zertifikat ist der erste Grund – vorher wird nichts anderes geprüft', () => {
    browser({ secure: false, serviceWorker: false });
    expect(pushSupport()).toEqual({ ok: false, reason: 'insecure' });
  });

  it('ohne Service Worker oder PushManager kennt der Browser kein Push', () => {
    browser({ secure: true, serviceWorker: false });
    expect(pushSupport()).toEqual({ ok: false, reason: 'unsupported' });
    browser({ secure: true, pushManager: false });
    expect(pushSupport()).toEqual({ ok: false, reason: 'unsupported' });
  });

  it('eine blockierte Berechtigung ist ein eigener Grund; offen und erteilt sind in Ordnung', () => {
    browser({ permission: 'denied' });
    expect(pushSupport()).toEqual({ ok: false, reason: 'denied' });
    browser({ permission: 'default' });
    expect(pushSupport()).toEqual({ ok: true, permission: 'default' });
    browser({ permission: 'granted' });
    expect(pushSupport()).toEqual({ ok: true, permission: 'granted' });
  });

  it('jeder Grund hat einen verständlichen Hinweis mit Weg dorthin', () => {
    expect(pushHint({ ok: true, permission: 'granted' })).toBeNull();
    expect(pushHint({ ok: false, reason: 'insecure' })).toMatch(/HTTPS/);
    expect(pushHint({ ok: false, reason: 'unsupported' })).toMatch(/Browser/);
    expect(pushHint({ ok: false, reason: 'denied' })).toMatch(/Einstellungen/);
    expect(new PushUnavailable('denied').message).toBe(pushHint({ ok: false, reason: 'denied' }));
  });
});

describe('VAPID-Schlüssel und Geräte', () => {
  it('liest base64url ohne Padding in Bytes für applicationServerKey', () => {
    expect(Array.from(urlBase64ToBytes('AAEC-vs'))).toEqual([0, 1, 2, 250, 251]);
    expect(urlBase64ToBytes('AAAAAAAAAAAAAAAAAAAA')).toHaveLength(15);
  });

  it('nennt Browser und Gerät so, dass man es in der Geräteliste wiedererkennt', () => {
    expect(deviceLabel('Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1'))
      .toBe('Safari · iPhone');
    expect(deviceLabel('Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36'))
      .toBe('Chrome · Android');
    expect(deviceLabel('Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:131.0) Gecko/20100101 Firefox/131.0')).toBe('Firefox · Windows');
    expect(deviceLabel('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36 Edg/130.0.0.0'))
      .toBe('Edge · Mac');
    expect(deviceLabel('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0.0.0 Mobile/15E148 Safari/604.1'))
      .toBe('Chrome · Mac');
    expect(deviceLabel('Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36'))
      .toBe('Chrome · Linux');
    expect(deviceLabel('Seltsamer Kiosk-Browser')).toBe('Unbekanntes Gerät');
    expect(deviceLabel('')).toBe('Unbekanntes Gerät');
    expect(deviceLabel(null)).toBe('Unbekanntes Gerät');
  });

  it('zeigt Zeitstempel aus dem Backend in lokaler Zeit mit Jahr', () => {
    expect(formatStamp(null)).toBe('');
    expect(formatStamp('kein Datum')).toBe('');
    expect(formatStamp('2026-11-29T10:04:00Z')).toMatch(/^\d{1,2}\. [A-Z][a-zäöü]{2}\. 2026, \d{2}:\d{2}$/);
  });
});
