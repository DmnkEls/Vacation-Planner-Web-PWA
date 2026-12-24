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
  try { sessionStorage.setItem(REDIRECT_KEY, withoutOidcParams(path)); } catch { /* Storage nicht verfügbar */ }
}

/**
 * Pfad ohne Fragment und ohne OIDC-Parameter (code, state, error …). Keycloak lehnt seit 26.8 Rückleitungen ab, die
 * solche Parameter enthalten („Ungültiger Parameter: redirect_uri“). Sie bleiben stehen, wenn eine alte Rückleitung
 * in der Adresszeile hängt – etwa nach einem Offline-Start oder beim Teilen an die App.
 */
const OIDC_PARAMS = ['code', 'state', 'session_state', 'error', 'error_description', 'error_uri', 'iss', 'kc_action', 'kc_action_status'];
export function withoutOidcParams(pathAndQuery: string): string {
  const url = new URL(pathAndQuery, 'https://app.invalid');
  for (const p of OIDC_PARAMS) url.searchParams.delete(p);
  return url.pathname + url.search;
}

/** Saubere Rückleitung für Keycloak: aktuelle Seite ohne Fragment und ohne OIDC-Parameter. */
function cleanRedirectUri(): string {
  return window.location.origin + withoutOidcParams(window.location.pathname + window.location.search);
}

function takeRedirect(): string {
  try {
    const p = sessionStorage.getItem(REDIRECT_KEY);
    sessionStorage.removeItem(REDIRECT_KEY);
    return p && p.startsWith('/') && !p.startsWith('//') ? withoutOidcParams(p) : '/';
  } catch {
    return '/';
  }
}

/** Keycloak-Aktion „Passkey einrichten“: Fingerabdruck, Gesicht oder Gerätesperre statt Passwort. */
const PASSKEY_ACTION = 'webauthn-register-passwordless';
export type PasskeyResult = 'success' | 'cancelled' | 'error';
let passkeyResult: PasskeyResult | null = null;

/** Ergebnis der letzten Einrichtung, einmal abholbar: Keycloak hängt es an die Rückleitung in die App. */
export function takePasskeyResult(): PasskeyResult | null {
  const result = passkeyResult;
  passkeyResult = null;
  return result;
}

/**
 * Öffnet Keycloaks Seite zum Einrichten und kommt zu „Mehr“ zurück. Liegt die Anmeldung mehr als fünf Minuten
 * zurück, fragt Keycloak vorher noch einmal nach dem Passwort.
 */
export function setupPasskey(): void {
  if (config.mock || !initialized) return;
  getKeycloak().login({ action: PASSKEY_ACTION, redirectUri: window.location.origin + '/more' });
}

// Initialisiert Keycloak (check-sso). PKCE (S256) braucht window.crypto.subtle, das NUR in
// Secure Contexts (HTTPS oder http://localhost) existiert; unter HTTP-LAN wird es abgeschaltet.
export async function initKeycloak(): Promise<boolean> {
  if (config.mock) return true;
  const k = getKeycloak();
  k.onActionUpdate = (status, action) => {
    if (!action || action === PASSKEY_ACTION) passkeyResult = status;
  };
  const ok = await k.init({
    onLoad: 'check-sso',
    pkceMethod: window.isSecureContext ? 'S256' : false,
    // Sonst nimmt keycloak-js die ganze Adresse samt alter Rückleitung (#error=…&state=…) als redirect_uri
    redirectUri: cleanRedirectUri(),
  });
  initialized = true;
  // Eine hängengebliebene Rückleitung aus der Adresszeile entfernen, damit sie bei keinem späteren Aufruf mitgeht
  if (/(^|[#&?])(state|code|error|session_state)=/.test(window.location.hash)) {
    window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search);
  }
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
