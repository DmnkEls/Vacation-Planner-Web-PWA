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
export async function initKeycloak(): Promise<boolean> {
  const k = getKeycloak();
  const authenticated = await k.init({ onLoad: 'check-sso', pkceMethod: 'S256' });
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
