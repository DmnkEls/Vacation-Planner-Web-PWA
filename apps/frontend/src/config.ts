// Zentrale Konfiguration (Dev-Defaults, via VITE_* überschreibbar).
// apiBaseUrl '' = gleicher Origin (Vite-Proxy im Dev, Reverse-Proxy im Betrieb).
export const config = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? '',
  // VITE_AUTH_MODE=mock: kein Keycloak, kein Backend – Beispieldaten im Browser (Entwicklung, Screenshots).
  mock: import.meta.env.VITE_AUTH_MODE === 'mock',
  keycloak: {
    url: import.meta.env.VITE_KEYCLOAK_URL ?? 'http://localhost:8090',
    realm: import.meta.env.VITE_KEYCLOAK_REALM ?? 'vacation-planner',
    clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID ?? 'vacation-frontend',
  },
};
