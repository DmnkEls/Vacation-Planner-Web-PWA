# Architecture Decision Records (ADRs)

ADRs dokumentieren **warum** eine Architektur-Entscheidung getroffen wurde — nicht nur
*was*. Sie sind das wichtigste Handwerkszeug eines Architekten und leben direkt im Repo.

- Nummerierung fortlaufend (`NNNN-titel.md`).
- Status: `Vorgeschlagen` → `Angenommen` → ggf. `Veraltet` / `Ersetzt durch …`.
- Neu: [`0000-template.md`](0000-template.md) kopieren und ausfüllen.

## Index

| # | Titel | Status |
|---|---|---|
| [0001](0001-record-architecture-decisions.md) | ADRs als Praxis einführen | Angenommen |
| [0002](0002-modular-monolith.md) | Modularer Monolith statt Microservices | Angenommen |
| [0003](0003-event-bus-port.md) | Event-Bus als Port | Angenommen (NATS-Transport ersetzt durch 0014) |
| [0004](0004-collaboration-ohne-echtzeit.md) | Collaboration: Teilen ohne Echtzeit (kein WebSocket/CRDT) | Vorgeschlagen |
| [0005](0005-spring-boot-4-java-25.md) | Spring Boot 4.1 / Java 25 | Angenommen |
| [0006](0006-keycloak-oidc-resource-server.md) | Auth: Keycloak (OIDC) als OAuth2 Resource Server | Angenommen |
| [0007](0007-trip-access-port.md) | Zugriffsprüfung über Port TripAccess | Vorgeschlagen |
| [0008](0008-synchrones-owner-grant.md) | Owner-Rolle synchron | Vorgeschlagen |
| [0009](0009-outbox-haertung.md) | Outbox härten | Vorgeschlagen |
| [0010](0010-durable-consumer-inbox.md) | Durable Consumer und Inbox | Vorgeschlagen |
| [0011](0011-fehlerformat-problemdetail.md) | Fehlerformat ProblemDetail | Vorgeschlagen |
| [0012](0012-betraege-auf-cent.md) | Kostenaufteilung centgenau | Vorgeschlagen |
| [0013](0013-offline-first-sync.md) | Offline-first mit Änderungswarteschlange | Vorgeschlagen |
| [0014](0014-events-prozessintern-zustellen.md) | Events prozessintern zustellen statt über NATS | Vorgeschlagen |
| [0015](0015-externe-datenquellen.md) | Externe Datenquellen für Vorschläge und Reisedetails | Vorgeschlagen |
| [0016](0016-reise-strecken-ortszeit-und-flughafenverzeichnis.md) | Reise-Strecken: Ortszeit mit Zeitversatz und Flughafen-Verzeichnis als Datei im Image | Vorgeschlagen |
| [0017](0017-tagesplan-folge-je-tag.md) | Tagesplan: Folge je Tag als ganze Liste speichern | Vorgeschlagen |
| [0018](0018-reisekosten-positionen-lose-bezuege.md) | Reisekosten als eigene Positionen mit losen Bezügen auf Fachobjekte | Vorgeschlagen |
| [0019](0019-fristen-als-abgeleitete-liste.md) | Fristen als abgeleitete Liste über einen gemeinsamen Port, nur Nutzerzustand gespeichert | Vorgeschlagen |
| [0020](0020-kostenverteilung-und-sparvorschlag.md) | Kostenverteilung als abgeleitete Rechnung über einen gemeinsamen Port, Verteilung als Wertobjekt | Vorgeschlagen |
| [0021](0021-restaurants-overpass-im-hintergrund.md) | Restaurants in der Nähe: Overpass im Hintergrund laden, einen Tag im Zwischenspeicher halten, Öffnungszeiten konservativ | Vorgeschlagen |
| [0022](0022-wetter-je-reisetag-open-meteo-im-backend.md) | Wetter je Reisetag: Open-Meteo nur vom Backend, 16-Tage-Fenster 15 Minuten frisch, letzte Werte bei Ausfall, Klima bei fernen Reisen | Vorgeschlagen |
| [0023](0023-restaurant-als-aktivitaet-im-tagesplan.md) | Restaurant als Aktivität: Übernahme in den Tagesplan im Frontend über den bestehenden Endpunkt, ohne Uhrzeit als Idee, ohne dauerhaften Bezug | Vorgeschlagen |
| [0024](0024-web-push-zustellung.md) | Web Push: außerhalb des Event-Relays zustellen, genau einmal je Eintrag und Gerät, Anwendungsschlüssel im Datenbestand statt in der Konfiguration | Vorgeschlagen |
| [0025](0025-urlaubstage-kontingent-und-bloecke.md) | Urlaubstage: Kontingent je Person und Jahr, Verplantes aus Reisen abgeleitet, Blöcke als reine Berechnung über einen Tageskalender | Vorgeschlagen |
| [0026](0026-packlisten-vorlagen-als-kopien.md) | Packlisten-Vorlagen als Kopien ohne Bezug zur Reise, Standard-Vorlagen über einen synchronen Port beim Anlegen der Reise | Vorgeschlagen |
| [0027](0027-fehlerberichte-sentry.md) | Fehlerberichte mit Sentry | Vorgeschlagen |
| [0028](0028-sprachmodell-nur-zum-zuordnen.md) | Lokales Sprachmodell nur zum Zuordnen, nie für harte Fakten | Angenommen |
| [0029](0029-modell-liest-regeln-belegen.md) | Sprachmodell liest vor, feste Regeln belegen jeden Wert | Vorgeschlagen |
