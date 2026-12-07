# Keycloak 26.0 → 26.8

- Der wöchentliche Sicherheitsscan meldete im Keycloak-Image 2 kritische und 28 hohe Lücken (u. a. alte Zertifikate und
  OpenJDK). Keycloak 26.8 bringt aktuelle Basis-Pakete und die Sicherheitskorrekturen der 26.x-Reihe.
- Innerhalb von 26 passt Keycloak seine Datenbank beim ersten Start selbst an; Anmeldungen und Nutzer bleiben.
  Zurück auf 26.0 geht danach nur mit einem Backup – deshalb vorher `kc-db` sichern (Runbook, Backup).
- Das Anmelde-Design erbt weiter von `keycloak.v2` und überschreibt nur Styles und Texte.

## Für Portainer-Stacks im Web-Editor

Compose-Änderungen im Repo kommen dort nicht von selbst an. Den `healthcheck`-Block von `keycloak` durch diesen
ersetzen (`$$p` genau so lassen):

```yaml
    healthcheck:
      test:
        - CMD
        - bash
        - -c
        - >-
          for p in /auth/health/ready /health/ready; do
          exec 3<>/dev/tcp/localhost/9000 || exit 1;
          printf 'GET %s HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' "$$p" >&3;
          if head -n1 <&3 | grep -q ' 200 '; then exit 0; fi;
          done; exit 1
      interval: 15s
      timeout: 5s
      retries: 20
```

Gewertet wird nur die Statuszeile: Die Antwort enthält auch während des Starts ein `"UP"` (Unterprüfung
„Graceful Shutdown“), ein Textvergleich meldet deshalb zu früh „gesund“.

`SENTRY_ENVIRONMENT` lässt sich jetzt am Stack setzen (Standard `nas` bzw. `lan`); vorher galt immer der feste Wert.
