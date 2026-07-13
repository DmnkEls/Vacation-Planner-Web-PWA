import Keycloak from 'keycloak-js';
import { config } from '../config';

let kc: Keycloak | null = null;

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

// Initialisiert Keycloak (check-sso). Löst Login ggf. über Router/View aus.
// WICHTIG: PKCE (S256) braucht window.crypto.subtle, das NUR in Secure Contexts
// (HTTPS oder http://localhost) existiert. Bei HTTP-LAN-Zugriff (z. B. 192.168.x.y)
// muss PKCE daher abgeschaltet werden, sonst schlägt createLoginUrl fehl
// ("Web Crypto API is not available").
export async function initKeycloak(): Promise<boolean> {
  const k = getKeycloak();
  const authenticated = await k.init({
    onLoad: 'check-sso',
    // keycloak-js aktiviert PKCE (S256) per Default; das braucht window.crypto.subtle,
    // das NUR in Secure Contexts (HTTPS / http://localhost) existiert. Unter HTTP-LAN
    // (z. B. 192.168.x.y) muss PKCE daher explizit deaktiviert werden.
    pkceMethod: window.isSecureContext ? 'S256' : false,
  });
  return authenticated;
}

export function login(): void {
  getKeycloak().login({ redirectUri: window.location.origin + '/' });
}

export function logout(): void {
  getKeycloak().logout({ redirectUri: window.location.origin + '/' });
}

export function token(): string | undefined {
  return getKeycloak().token;
}

export function subject(): string | undefined {
  return getKeycloak().subject;
}

export function refreshIfNeeded(): Promise<void> {
  const k = getKeycloak();
  return k.updateToken(30).then(() => undefined).catch(() => { login(); });
}
