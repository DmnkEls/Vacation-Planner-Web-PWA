// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import { createPinia } from 'pinia';
import PushSettings from './PushSettings.vue';
import { api, type PushSubscriptionDto } from '../api/client';
import { pushSupport, PushUnavailable } from '../lib/push';

// Die Browser-Seite (Service Worker, PushManager) ist hier durch Stubs ersetzt; was zählt, ist der Ablauf.
vi.mock('../lib/push', async (original) => ({
  ...await original<typeof import('../lib/push')>(),
  pushSupport: vi.fn(),
  currentSubscription: vi.fn(),
  subscribeDevice: vi.fn(),
  unsubscribeDevice: vi.fn(),
  subscriptionBody: vi.fn(),
}));

const PHONE = 'https://push.example/phone';
const TABLET = 'https://push.example/tablet';
const device = (over: Partial<PushSubscriptionDto>): PushSubscriptionDto => ({
  endpoint: PHONE, userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 Version/17.5 Mobile/15E148 Safari/604.1',
  createdAt: '2026-11-20T10:00:00Z', lastSuccessAt: null, ...over,
});
const GRANTED = { ok: true as const, permission: 'granted' as const };
const subscription = { endpoint: PHONE, getKey: () => new Uint8Array(16) };

const mounted: { app: App; host: HTMLElement }[] = [];
async function flush() {
  for (let i = 0; i < 4; i++) {
    await Promise.resolve();
    await nextTick();
  }
}
async function mount(tripId: string | undefined = 't1', general = false) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(PushSettings, general ? {} : { tripId }) });
  app.use(createPinia());
  app.mount(host);
  mounted.push({ app, host });
  await flush();
  return host;
}
const text = (host: HTMLElement) => (host.textContent ?? '').replace(/\s+/g, ' ');
const button = (host: HTMLElement, name: string) =>
  [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim().startsWith(name)) as HTMLButtonElement;
const click = async (el: Element) => { el.dispatchEvent(new Event('click', { bubbles: true })); await flush(); };

beforeEach(() => {
  vi.mocked(pushSupport).mockReturnValue(GRANTED);
  vi.spyOn(api, 'listPushDevices').mockResolvedValue([]);
  vi.spyOn(api, 'getNotificationSettings').mockResolvedValue({ enabled: true });
});
afterEach(() => {
  mounted.forEach((m) => m.app.unmount());
  mounted.length = 0;
  vi.restoreAllMocks();
  vi.clearAllMocks();
});

describe('PushSettings: Hinweise, wenn Push nicht geht', () => {
  it('ohne vertrauenswürdiges Zertifikat steht nur der Hinweis da – nichts lädt, nichts klickt', async () => {
    vi.mocked(pushSupport).mockReturnValue({ ok: false, reason: 'insecure' });
    const list = vi.spyOn(api, 'listPushDevices');
    const settings = vi.spyOn(api, 'getNotificationSettings');
    const host = await mount();
    expect(host.querySelector('[role=status]')?.textContent).toMatch(/HTTPS/);
    expect(host.querySelectorAll('button')).toHaveLength(0);
    expect(list).not.toHaveBeenCalled();
    expect(settings).not.toHaveBeenCalled();
  });

  it('eine blockierte Berechtigung sagt, wo man sie ändert', async () => {
    vi.mocked(pushSupport).mockReturnValue({ ok: false, reason: 'denied' });
    const host = await mount();
    expect(text(host)).toMatch(/blockiert.*Einstellungen/);
  });
});

describe('PushSettings: Gerät anmelden, Reise an- und ausschalten, abmelden', () => {
  it('ohne Anmeldung dieses Browsers ist der Schalter ausgegraut und „Dieses Gerät anmelden\" führt zum Ziel', async () => {
    const { currentSubscription, subscribeDevice, subscriptionBody } = await import('../lib/push');
    let registered = false;
    vi.mocked(currentSubscription).mockImplementation(async () => (registered ? subscription as unknown as PushSubscription : null));
    vi.spyOn(api, 'pushKey').mockResolvedValue({ publicKey: 'BIeD…' });
    vi.mocked(subscribeDevice).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.mocked(subscriptionBody).mockReturnValue({ endpoint: PHONE, keys: { p256dh: 'p', auth: 'a' }, userAgent: 'Safari · iPhone' });
    vi.spyOn(api, 'listPushDevices').mockImplementation(async () => (registered ? [device({})] : []));
    const register = vi.spyOn(api, 'registerPushDevice').mockImplementation(async () => { registered = true; return device({}); });

    const host = await mount();
    expect(text(host)).toMatch(/Dieses Gerät ist nicht angemeldet/);
    const toggle = host.querySelector('button[aria-pressed]') as HTMLButtonElement;
    expect(toggle.disabled).toBe(true);
    expect(toggle.getAttribute('aria-pressed')).toBe('true');

    await click(button(host, 'Dieses Gerät anmelden'));
    expect(subscribeDevice).toHaveBeenCalledWith('BIeD…');
    expect(vi.spyOn(api, 'registerPushDevice')).toHaveBeenCalledWith({ endpoint: PHONE, keys: { p256dh: 'p', auth: 'a' }, userAgent: 'Safari · iPhone' });
    expect(register).toHaveBeenCalledTimes(1);
    expect(text(host)).toMatch(/Safari · iPhone/);
    expect(text(host)).toMatch(/kommen auf dieses Gerät/);
    expect((host.querySelector('button[aria-pressed]') as HTMLButtonElement).disabled).toBe(false);
  });

  it('der Schalter gilt je Reise und wird sofort gespeichert', async () => {
    const { currentSubscription } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([device({})]);
    const update = vi.spyOn(api, 'updateNotificationSettings').mockResolvedValue({ enabled: false });
    const host = await mount('t7');
    await click(host.querySelector('button[aria-pressed]')!);
    expect(update).toHaveBeenCalledWith('t7', false);
    expect(host.querySelector('button[aria-pressed]')?.getAttribute('aria-pressed')).toBe('false');
    expect(text(host)).toMatch(/bekommt zu dieser Reise nichts/);
  });

  it('Abmelden nimmt den Browser und den Server zurück', async () => {
    const { currentSubscription, unsubscribeDevice } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.mocked(unsubscribeDevice).mockResolvedValue(true);
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([device({})]);
    const remove = vi.spyOn(api, 'removePushDevice').mockResolvedValue(undefined);
    const host = await mount();
    await click(button(host, 'Abmelden'));
    expect(unsubscribeDevice).toHaveBeenCalledTimes(1);
    expect(remove).toHaveBeenCalledWith(PHONE);
    expect(text(host)).toMatch(/abgemeldet/);
  });

  it('ein anderes Gerät wird nur serverseitig abgemeldet', async () => {
    const { currentSubscription, unsubscribeDevice } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([device({}), device({ endpoint: TABLET, userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:131.0) Gecko/20100101 Firefox/131.0' })]);
    const remove = vi.spyOn(api, 'removePushDevice').mockResolvedValue(undefined);
    const host = await mount();
    expect(text(host)).toMatch(/Weitere angemeldete Geräte/);
    expect(text(host)).toMatch(/Firefox · Windows/);
    await click(host.querySelector('[aria-label="Firefox · Windows abmelden"]')!);
    expect(remove).toHaveBeenCalledWith(TABLET);
    expect(unsubscribeDevice).not.toHaveBeenCalled();
  });

  it('verweigert der Nutzer die Berechtigung, steht der Grund als Hinweis da und nichts wird angemeldet', async () => {
    const { currentSubscription, subscribeDevice } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(null);
    vi.spyOn(api, 'pushKey').mockResolvedValue({ publicKey: 'BIeD…' });
    vi.mocked(subscribeDevice).mockRejectedValue(new PushUnavailable('denied'));
    vi.mocked(pushSupport).mockReturnValueOnce(GRANTED).mockReturnValueOnce(GRANTED).mockReturnValue({ ok: false, reason: 'denied' });
    const register = vi.spyOn(api, 'registerPushDevice');
    const host = await mount();
    await click(button(host, 'Dieses Gerät anmelden'));
    expect(register).not.toHaveBeenCalled();
    expect(text(host)).toMatch(/blockiert/);
  });

  it('die Testnachricht zählt zugestellte und fehlgeschlagene Geräte', async () => {
    const { currentSubscription } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([device({})]);
    vi.spyOn(api, 'sendTestPush').mockResolvedValue({ sent: 1, failed: 1 });
    const host = await mount();
    await click(button(host, 'Senden'));
    expect(text(host)).toMatch(/Testnachricht unterwegs .*1 zugestellt, 1 fehlgeschlagen/);
    vi.spyOn(api, 'sendTestPush').mockResolvedValue({ sent: 0, failed: 2 });
    await click(button(host, 'Senden'));
    expect(text(host)).toMatch(/Kein Gerät hat die Testnachricht erhalten/);
  });

  it('ohne Reise gibt es Gerät und Testnachricht, aber keinen Schalter je Reise', async () => {
    const { currentSubscription } = await import('../lib/push');
    vi.mocked(currentSubscription).mockResolvedValue(subscription as unknown as PushSubscription);
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([device({})]);
    const settings = vi.spyOn(api, 'getNotificationSettings');
    const host = await mount(undefined, true);
    expect(text(host)).toMatch(/wird automatisch erneuert/);
    expect(button(host, 'Senden')).toBeTruthy();
    expect(host.querySelector('button[aria-pressed]')).toBeNull();
    expect(settings).not.toHaveBeenCalled();
  });
});
