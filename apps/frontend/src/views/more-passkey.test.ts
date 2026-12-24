// @vitest-environment happy-dom
// „Mehr“ nach der Rückkehr von Keycloak: Hat das Einrichten des Fingerabdrucks geklappt?
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { PasskeyResult } from '../auth/keycloak';
import { openApp, type OpenApp } from '../test/app';

const back = vi.hoisted(() => ({ result: null as PasskeyResult | null, setup: vi.fn() }));
vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('../auth/keycloak', async (original) => ({
  ...await original<typeof import('../auth/keycloak')>(), takePasskeyResult: () => back.result, setupPasskey: back.setup,
}));

let ui: OpenApp;
afterEach(() => { ui?.close(); localStorage.clear(); });
const status = () => document.querySelector('main [role="status"]')?.textContent ?? '';

describe('Fingerabdruck unter „Mehr“', () => {
  it('öffnet das Einrichten', async () => {
    back.result = null;
    ui = await openApp('/more');
    await ui.click('Fingerabdruck');
    expect(back.setup).toHaveBeenCalledOnce();
  });

  it.each([
    ['success', 'Mit Fingerabdruck anmelden'],
    ['error', 'nicht eingerichtet'],
  ] as const)('meldet %s', async (result, text) => {
    back.result = result;
    ui = await openApp('/more');
    expect(status()).toContain(text);
  });

  it('sagt nach dem Abbrechen nichts', async () => {
    back.result = 'cancelled';
    ui = await openApp('/more');
    expect(status()).not.toContain('Fingerabdruck');
  });
});
