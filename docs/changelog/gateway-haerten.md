# Gateway gehärtet (#77)

- **Keycloak-Verwaltung:** `/auth/admin/` und der Realm `master` gehen nur noch nach `KEYCLOAK_ADMIN_CONSOLE`
  durch – `lan` (Standard, nur private Netze), `off` (gesperrt), `on`. Erzeugt beim Start von
  `30-admin-access.sh` im Frontend-Image. Hinter einem Reverse-Proxy des NAS `off` setzen (Runbook).
- **Tokens:** Der NAS-Stack setzt `APP_SECURITY_ISSUER` aus `APP_URL`; das Backend nimmt nur Tokens dieses
  Ausstellers an, die für den Client `vacation-frontend` ausgestellt sind (`azp`, `app.security.client-id`).
- **Header:** Content-Security-Policy, `X-Content-Type-Options`, `Referrer-Policy`, `X-Frame-Options`,
  `Permissions-Policy` für die Seiten der App (`vp-headers.inc`). Keycloak-Seiten behalten ihre eigenen Header.
- **Cache:** `/assets/` (Dateinamen mit Hash) ein Jahr `immutable`, `index.html` und SPA-Fallback `no-cache`.
- **Bewusst nicht:** HSTS und eine Umleitung von Port 80 auf HTTPS. Port 80 ist der Anschluss für den
  Reverse-Proxy des NAS und für den HTTP-LAN-Betrieb (`docker-compose.lan.yml`); HSTS gilt je Hostname für alle
  Ports und würde diesen Betrieb sperren.
