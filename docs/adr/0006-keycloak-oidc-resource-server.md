# 0006. Auth: Keycloak (OIDC) als OAuth2 Resource Server

- **Status:** Angenommen
- **Datum:** 2026-07-12
- **Entscheider:** Dominik

## Kontext

Trips sollen nur für authentifizierte Nutzer erreichbar sein; der Organisator eines Trips
muss dem anmeldenden Nutzer entsprechen (nicht vom Client frei wählbar). Keycloak war im
Hauptplan als IdP vorgesehen (Realm `vacation-planner`). Frage: wie binden wir das Backend
an Keycloak, ohne die Domäne an Security-Details zu koppeln?

## Entscheidung

Das Backend wird als **OAuth2 Resource Server** (Spring Security) konfiguriert:

- Validierung von **JWT-Access-Tokens** von Keycloak (RS256) via JWKS-Endpoint
  (`…/realms/vacation-planner/protocol/openid-connect/certs`).
- **Stateless** (keine Server-Sessions), CSRF deaktiviert.
- Der `sub`-Claim des JWT wird als `organizerId` verwendet — im Controller per
  `@AuthenticationPrincipal Jwt` ausgelesen, **nicht** mehr aus dem Request-Body.
- Öffentlich bleiben: `/actuator/health`, `/actuator/info`, OpenAPI/Swagger.
- Keycloak-Realm wird für lokal via `--import-realm` aus
  `infra/docker/keycloak/realm-import.json` provisioniert (Clients `vacation-backend`
  (bearer-only) + `vacation-frontend` (public/PKCE), Rollen `user`/`trip-organizer`,
  Testuser).

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **OAuth2 Resource Server (gewählt)** | stateless, Standard, decoupled von Session-Storage; Frontend kann später per PKCE einloggen | Token-Validation pro Request (JWKS cached → unkritisch) |
| Spring Session + serverseitige Sessions | einfach | nicht stateless; schlecht für spätere Skalierung/PWA |
| Eigenbau-Auth mit Self-signed JWT | volle Kontrolle | unsicher; nicht „lern-würdig" für OIDC-Standard |

## Konsequenzen

- **Positiv:** Saubere Trennung; `organizerId` vertrauenswürdig aus Token; später
  rollenbasierte Fein-Autorisierung (z.B. nur `trip-organizer` darf anlegen) nachrüstbar.
- **Negativ / Risiken:** Token-Lebensdauer/Refresh muss im Frontend (M6) gelöst werden;
  Keycloak-Verfügbarkeit nötig (Dev-Stack läuft, M8 dann im Cluster).
- **Folgen:** `spring-boot-starter-oauth2-resource-server` in `bootstrap`;
  `spring-security-oauth2-jose` in `trips` (für die Typen in der Controller-Schicht);
  `spring-security-test` für Mock-JWT in Tests.

## Referenzen

- Hauptplan Sektion 6 (Auth), Changelog M2
