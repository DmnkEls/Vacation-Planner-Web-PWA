// Zentrale Konfiguration (Dev-Defaults, via VITE_* überschreibbar).
export const config = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8082',
  keycloak: {
    url: import.meta.env.VITE_KEYCLOAK_URL ?? 'http://localhost:8090',
    realm: import.meta.env.VITE_KEYCLOAK_REALM ?? 'vacation-planner',
    clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID ?? 'vacation-frontend',
  },
};
