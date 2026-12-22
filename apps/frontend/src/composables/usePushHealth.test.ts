// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, type PushSubscriptionDto } from '../api/client';
import { currentSubscription, pushSupport, subscribeDevice, subscriptionBody, unsubscribeDevice } from '../lib/push';
import { PUSH_USER_KEY, usePushHealth } from './usePushHealth';

vi.mock('../lib/push', () => ({
  pushSupport: vi.fn(), currentSubscription: vi.fn(), subscribeDevice: vi.fn(), unsubscribeDevice: vi.fn(), subscriptionBody: vi.fn(),
}));

const sub = (endpoint: string) => ({ endpoint }) as unknown as PushSubscription;
const OLD = 'https://push.example/alt';
const NEW = 'https://push.example/neu';
const { state, check, forget } = usePushHealth();
let register: ReturnType<typeof vi.spyOn>;

beforeEach(() => {
  localStorage.clear();
  state.value = 'unknown';
  vi.mocked(pushSupport).mockReturnValue({ ok: true, permission: 'granted' });
  vi.mocked(currentSubscription).mockResolvedValue(null);
  vi.mocked(subscribeDevice).mockResolvedValue(sub(NEW));
  vi.mocked(subscriptionBody).mockImplementation((s) => ({ endpoint: s.endpoint, keys: { p256dh: 'p', auth: 'a' }, userAgent: '' }));
  vi.spyOn(api, 'pushKey').mockResolvedValue({ publicKey: 'k' });
  vi.spyOn(api, 'listPushDevices').mockResolvedValue([]);
  register = vi.spyOn(api, 'registerPushDevice').mockResolvedValue({} as PushSubscriptionDto);
});
afterEach(() => { vi.restoreAllMocks(); vi.clearAllMocks(); });

describe('Push-Anmeldung erneuern', () => {
  it('ein bekanntes Gerät bleibt, wie es ist, und wird vermerkt', async () => {
    vi.mocked(currentSubscription).mockResolvedValue(sub(OLD));
    vi.spyOn(api, 'listPushDevices').mockResolvedValue([{ endpoint: OLD } as PushSubscriptionDto]);
    await check('anna', true);
    expect(state.value).toBe('on');
    expect(localStorage.getItem(PUSH_USER_KEY)).toBe('anna');
    expect(register).not.toHaveBeenCalled();
  });

  it('kennt der Server das Gerät nicht mehr, kommt eine neue Anmeldung statt des alten Endpunkts', async () => {
    vi.mocked(currentSubscription).mockResolvedValue(sub(OLD));
    await check('anna', true);
    expect(unsubscribeDevice).toHaveBeenCalledTimes(1);
    expect(register).toHaveBeenCalledWith(expect.objectContaining({ endpoint: NEW }));
    expect(state.value).toBe('on');
  });

  it('hat der Browser die Anmeldung verloren, wird sie erneuert', async () => {
    localStorage.setItem(PUSH_USER_KEY, 'anna');
    await check('anna', true);
    expect(register).toHaveBeenCalledTimes(1);
    expect(state.value).toBe('on');
  });

  it('nie angemeldet oder abgemeldet: nichts passiert von selbst', async () => {
    await check('anna', true);
    expect(state.value).toBe('off');
    localStorage.setItem(PUSH_USER_KEY, 'anna');
    forget();
    await check('anna', true);
    expect(state.value).toBe('off');
    expect(subscribeDevice).not.toHaveBeenCalled();
  });

  it('ein Gerät eines anderen Nutzers wird nicht übernommen', async () => {
    localStorage.setItem(PUSH_USER_KEY, 'ben');
    vi.mocked(currentSubscription).mockResolvedValue(sub(OLD));
    await check('anna', true);
    expect(state.value).toBe('off');
    expect(unsubscribeDevice).not.toHaveBeenCalled();
  });

  it('scheitert das Erneuern oder ist Push blockiert, gilt die Anmeldung als verloren', async () => {
    localStorage.setItem(PUSH_USER_KEY, 'anna');
    vi.mocked(subscribeDevice).mockRejectedValue(new Error('Push-Dienst weg'));
    await check('anna', true);
    expect(state.value).toBe('lost');
    vi.mocked(pushSupport).mockReturnValue({ ok: false, reason: 'denied' });
    await check('anna', true);
    expect(state.value).toBe('lost');
  });

  it('ohne Verbindung bleibt der letzte Stand, und es wird nichts abgemeldet', async () => {
    localStorage.setItem(PUSH_USER_KEY, 'anna');
    vi.spyOn(api, 'listPushDevices').mockRejectedValue(new Error('offline'));
    await check('anna', true);
    expect(state.value).toBe('unknown');
    expect(unsubscribeDevice).not.toHaveBeenCalled();
  });
});
