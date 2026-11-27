# Frontend (Vue 3 PWA, Mobile-First)

Urlaubsplanung als installierbare PWA: Login via Keycloak (PKCE), Trips anlegen/verwalten,
Sparplan mit Fortschrittsbalken.

## Stack

Vue 3.5 (Composition API) · Vite 7 · TypeScript · TailwindCSS v4 · Pinia · Vue Router ·
keycloak-js · vite-plugin-pwa.

## Entwicklung

```bash
cd apps/frontend
npm install
npm run dev        # http://localhost:5173 (Proxy /api -> :8082)
```

Voraussetzungen: Backend auf :8082, Keycloak auf :8090 (Realm `vacation-planner`,
Public Client `vacation-frontend`). Konfiguration via `.env` (siehe `.env.example`).

## Build / PWA

```bash
npm run build      # vue-tsc Typcheck + Vite-Build + Service-Worker
npm run preview
```

## Struktur

```
src/
  auth/keycloak.ts    Keycloak-Init/Login/Logout/Token
  api/client.ts       fetch-Wrapper mit Bearer-Token, Typen
  stores/             Pinia (auth, trips)
  router/             Route-Guard (requiresAuth)
  views/              Login, Trips (Liste+Anlegen), Trip-*, Calendar (Kalender über alle Reisen)
  lib/                tripStatus, calendar (Kalenderrechnung), format, …
```

## Docker

`apps/frontend/Dockerfile` (nginx, statisches `dist/`).
