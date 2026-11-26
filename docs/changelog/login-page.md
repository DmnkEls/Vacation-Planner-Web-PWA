# Anmeldung: eine Seite im Design der App, optional „Mit Google anmelden“

- Die App schickt Unangemeldete direkt zur Anmeldung bei Keycloak. Die eigene Seite `/login` mit dem
  einzelnen „Anmelden“-Button entfällt; sie erscheint nur noch, wenn Keycloak nicht erreichbar war.
- Die Anmeldeseite ist Keycloaks Seite im Design der App (Theme `vacation` im Keycloak-Image, erbt
  `keycloak.v2`, ohne eigene Templates): Icon, Name, Claim und die drei Punkte links, das Formular
  rechts, mit dem Dunkelmodus der App.
- „Mit Google anmelden“ ist optional: `GOOGLE_CLIENT_ID` und `GOOGLE_CLIENT_SECRET` am Keycloak-Container
  ergänzen den Realm um den Google-Anbieter. Ohne die Variablen gibt es keinen Button.
- Der NAS-Smoke-Test prüft beides, in einer vierten Phase mit Platzhalter-Zugangsdaten für Google.

**Bestehende Installationen:** Das Theme wird einem Realm nur beim ersten Start zugewiesen. Einmalig
in der Keycloak-Verwaltung setzen: Realm `vacation-planner` → Realm settings → Themes → Login theme
`vacation`. Die Google-Variablen wirken ebenfalls nur beim ersten Start; später den Anbieter in der
Keycloak-Verwaltung anlegen.
