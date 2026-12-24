// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const kc = vi.hoisted(() => ({
  init: vi.fn(async () => true),
  login: vi.fn(async () => undefined),
  onActionUpdate: undefined as undefined | ((status: string, action?: string) => void),
}));
vi.mock('keycloak-js', () => ({ default: function Keycloak() { return kc; } }));
vi.mock('../config', () => ({ config: { apiBaseUrl: '', mock: false, keycloak: { url: '', realm: '', clientId: '' } } }));

describe('Fingerabdruck einrichten', () => {
  beforeEach(() => { vi.resetModules(); kc.login.mockClear(); kc.onActionUpdate = undefined; });

  it('öffnet die Aktion bei Keycloak und kommt zu „Mehr“ zurück', async () => {
    const { initKeycloak, setupPasskey } = await import('./keycloak');
    await initKeycloak();
    setupPasskey();
    expect(kc.login).toHaveBeenCalledWith({ action: 'webauthn-register-passwordless', redirectUri: `${window.location.origin}/more` });
  });

  it('macht ohne Verbindung zu Keycloak nichts', async () => {
    const { setupPasskey } = await import('./keycloak');
    setupPasskey();
    expect(kc.login).not.toHaveBeenCalled();
  });

  it('liefert das Ergebnis genau einmal und nur für diese Aktion', async () => {
    const { initKeycloak, takePasskeyResult } = await import('./keycloak');
    await initKeycloak();
    expect(takePasskeyResult()).toBeNull();
    kc.onActionUpdate?.('success', 'UPDATE_PASSWORD');
    expect(takePasskeyResult()).toBeNull();
    kc.onActionUpdate?.('success', 'webauthn-register-passwordless');
    expect(takePasskeyResult()).toBe('success');
    expect(takePasskeyResult()).toBeNull();
  });
});

describe('passkeyPossible', () => {
  afterEach(() => vi.unstubAllGlobals());

  it.each([
    ['ja', { isUserVerifyingPlatformAuthenticatorAvailable: async () => true }, true],
    ['nein', { isUserVerifyingPlatformAuthenticatorAvailable: async () => false }, false],
    ['Fehler', { isUserVerifyingPlatformAuthenticatorAvailable: async () => { throw new Error('gesperrt'); } }, false],
    ['alter Browser', undefined, false],
  ])('%s', async (_name, api, expected) => {
    vi.stubGlobal('PublicKeyCredential', api);
    const { passkeyPossible } = await import('../lib/passkey');
    expect(await passkeyPossible()).toBe(expected);
  });
});
