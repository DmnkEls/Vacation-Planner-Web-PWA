import Keycloak from 'keycloak-js';
import { config } from '../config';

let kc: Keycloak | null = null;
/** false, solange Keycloak nicht initialisiert ist (z. B. Offline-Start, #73). */
let initialized = false;

export function getKeycloak(): Keycloak {
  if (!kc) {
    kc = new Keycloak({
      url: config.keycloak.url,
      realm: config.keycloak.realm,
      clientId: config.keycloak.clientId,
    });
  }
  return kc;
}

// Ziel nach dem Login (z. B. ein Einladungslink); der Router merkt es sich vor dem Redirect.
const REDIRECT_KEY = 'vp.redirect';

export function rememberRedirect(path: string): void {
  try { sessionStorage.setItem(REDIRECT_KEY, path); } catch { /* Storage nicht verfügbar */ }
}

function takeRedirect(): string {
  try {
    const p = sessionStorage.getItem(REDIRECT_KEY);
    sessionStorage.removeItem(REDIRECT_KEY);
    return p && p.startsWith('/') ? p : '/';
  } catch {
    return '/';
  }
}

// Initialisiert Keycloak (check-sso). PKCE (S256) braucht window.crypto.subtle, das NUR in
// Secure Contexts (HTTPS oder http://localhost) existiert; unter HTTP-LAN wird es abgeschaltet.
export async function initKeycloak(): Promise<boolean> {
  if (config.mock) return true;
  const k = getKeycloak();
  const ok = await k.init({
    onLoad: 'check-sso',
    pkceMethod: window.isSecureContext ? 'S256' : false,
  });
  initialized = true;
  return ok;
}

export function login(): void {
  if (config.mock) return;
  // Nach einem Offline-Start ist Keycloak nicht initialisiert: neu laden, der Start meldet dann an (check-sso).
  if (!initialized) {
    window.location.reload();
    return;
  }
  getKeycloak().login({ redirectUri: window.location.origin + takeRedirect() });
}

export function logout(): void {
  if (config.mock) return;
  if (!initialized) {
    window.location.assign('/');
    return;
  }
  getKeycloak().logout({ redirectUri: window.location.origin + '/' });
}

export function token(): string | undefined {
  return config.mock ? 'mock' : getKeycloak().token;
}

/** Erneuert das Token vor einem Request. Schlägt das fehl, ist die Sitzung abgelaufen. */
export class SessionExpiredError extends Error {
  constructor() {
    super('Deine Sitzung ist abgelaufen. Bitte melde dich erneut an.');
  }
}

export async function refreshIfNeeded(): Promise<void> {
  if (config.mock) return;
  try {
    await getKeycloak().updateToken(30);
  } catch {
    throw new SessionExpiredError();
  }
}
