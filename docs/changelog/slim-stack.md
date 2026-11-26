# Schlanker Stack: NATS raus, Gateway im Frontend-Image

- Events werden prozessintern zugestellt; Outbox, Relay und Inbox bleiben (ADR-0014). Der Container
  `nats` und das Volume `nats-data` entfallen in Dev-, LAN- und NAS-Stack und im Helm-Chart.
- Der Gateway (HTTPS, Routing) liegt im Frontend-Image. Das vierte Image
  `vacation-planner-gateway` entfällt, der NAS-Stack hat fünf statt sieben Dienste.
- Images nur noch für `amd64` (Ziel-NAS: NAS, x86_64).
- Flyway `out-of-order: true`: Migrationen mit kleinerer Nummer als die höchste bereits ausgeführte
  lassen bestehende Datenbanken nicht mehr im Start scheitern.
- Smoke-Test des NAS-Stacks als Skript (`infra/docker/nas/smoke-test.sh`): erster Start, Neustart
  mit erhaltenen Volumes, Betrieb hinter einem Reverse-Proxy.
- Keycloak im NAS-Stack mit festem Heap (`-Xms256m -Xmx512m`). Mit den Standardwerten füllte der
  erste Start die 1-GB-Grenze bis oben aus, in CI wurde der Container damit beendet (Exit 137).

**Umstellung bestehender NAS-Stacks:** Compose-Datei aus `infra/docker/nas/docker-compose.yml` neu
einfügen. Der Dienst `nats` und das Volume `nats-data` entfallen, der Dienst `gateway` heißt jetzt
`frontend` und trägt Ports und `APP_HOST`.
