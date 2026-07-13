# Runbook: LAN-Deployment (gesamtes Heimnetz)

Stellt die komplette App **in einem Origin** hinter einem nginx-Reverse-Proxy bereit,
publishiert auf `0.0.0.0:8095`. Von jedem Gerät im LAN (Handy, Laptop) unter
`http://<windows-host>:8095/` erreichbar.

## Architektur (Single-Origin)

```
LAN-Gerät -> http://<host>:8095  (nginx-Proxy, Docker published 0.0.0.0)
                ├── /            -> frontend (Vue PWA, gebaut mit relativen URLs)
                ├── /api/        -> backend:8082 (Spring Boot)
                ├── /actuator/   -> backend:8082
                └── /auth/       -> keycloak:8080 (KC_HTTP_RELATIVE_PATH=/auth)
```

Ein Origin = **kein CORS**, keine IP-abhängigen Redirect-URIs (Realm nutzt `*`).
Interne Dienste (Postgres/NATS/Keycloak/Mailpit/Backend) kommunizieren im Docker-Netz.

## Voraussetzungen

- Docker Desktop mit WSL-Integration aktiv.
- Windows-Host-LAN-IP kennen: `ipconfig.exe` (z.B. `192.168.1.29`).
- Windows-Firewall: eingehend auf Port **8095** erlauben (TCP) – sonst sind andere
  Geräte blockiert. PowerShell als Admin:
  ```powershell
  New-NetFirewallRule -DisplayName "Vacation Planner LAN" -Direction Inbound `
    -Protocol TCP -LocalPort 8095 -Action Allow
  ```

## Start / Stop

```bash
cd <repo>
docker compose -f infra/docker/docker-compose.lan.yml up -d --build   # starten
docker compose -f infra/docker/docker-compose.lan.yml ps              # Status
docker compose -f infra/docker/docker-compose.lan.yml down            # stoppen
```

## Konfiguration (nur bei anderer IP nötig)

1. `infra/docker/keycloak/realm-import-lan.json` → `rootUrl` auf neue IP:8095 setzen.
2. `infra/docker/docker-compose.lan.yml` → `KC_HOSTNAME` auf neue IP setzen.
3. Realm einmal frisch importieren (Volume löschen oder `down -v`).

## Login

- App: `http://<windows-host>:8095/`
- Test-User: `testuser` / `test123` (oder `alice` / `alice123`)
- Keycloak-Admin: `http://<windows-host>:8095/auth/admin` → `admin` / `admin`

## Hinweise / Sicherheit

- `redirectUris`/`webOrigins` sind `*` (nur für Dev/LAN!). Für echte Multi-User-Setups
  konkrete Origins eintragen.
- Alles über **HTTP** (kein TLS) – fürs LAN okay, ins Internet niemals.
- Der Keycloak-Issuer erscheint ohne Port (`http://<ip>/auth/…`) – funktional irrelevant,
  da der Backend nur die JWKS-Signatur prüft (keine Issuer-Validierung).
