# 0014. Events prozessintern zustellen statt über NATS

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Domain-Events laufen über die Outbox und seit M3 über NATS/JetStream an die Handler (ADR-0003,
0009, 0010). Genutzt wird das für eine Handvoll Events; einzige fachliche Wirkung ist heute das
Aufräumen abhängiger Daten beim Löschen eines Trips. Das Deployment auf dem NAS zeigt: NATS ist dort
ein eigener Container mit eigenem Volume, der nichts leistet, was die eine laufende Backend-Instanz
nicht selbst könnte. Für den Betrieb mit einer Instanz und wenigen Nutzern ist der Broker reine
Betriebslast.

## Entscheidung

Der `OutboxRelay` stellt Events prozessintern zu: Der `LocalEventPublisher` ruft für jeden
passenden `EventHandler` diesen in einer eigenen Transaktion auf. Unverändert bleiben:

- der Port `EventBus` und die Outbox (ADR-0003, 0009): Event und Geschäftsänderung in einer
  Transaktion, Backoff, `dead` nach `max-attempts`;
- die Inbox (ADR-0010): pro Konsument wirkt jede Event-ID höchstens einmal;
- at-least-once: Stürzt das Backend zwischen Handler-Transaktion und `published`, wird das Event
  erneut zugestellt und über die Inbox übersprungen.

`NATS_URL`, der Container `nats` und das Volume `nats-data` entfallen überall (Dev-, LAN- und
NAS-Stack, Helm-Chart).

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Prozessintern zustellen (gewählt)** | ein Container und eine Abhängigkeit weniger, gleiche Zusicherungen, kein Verbindungs-Handling | keine Zustellung über mehrere Prozesse hinweg |
| NATS/JetStream behalten | Events überstehen einen Backend-Neustart auch ohne Outbox | die Outbox besteht bereits; Betriebslast ohne Nutzen bei einer Instanz |
| Direkter Aufruf ohne Outbox | am einfachsten | Verlust bei Absturz zwischen Commit und Handler, kein Wiederholversuch (widerspricht ADR-0009) |

## Konsequenzen

- **Positiv:** Dev-, LAN- und NAS-Stack sowie das Helm-Chart kommen ohne NATS aus; das Backend startet
  ohne Broker; der Integrationstest braucht keinen NATS-Container.
- **Negativ / Risiken:** Ein langsamer Handler hält den Relay bis zum Ende seiner Transaktion. Läuft
  das Backend später mehrfach und soll Events zwischen Prozessen austauschen, braucht es wieder einen
  Broker – dann am Port andocken (ADR-0003) und dieses ADR ersetzen.
- **Folgen:** `TripsFlowIT` prüft die Kaskade funktional (Trip löschen → Sparplan und Teilnehmer weg).
  ADR-0003 gilt für den Port weiter, seine NATS-Entscheidung ist hierdurch ersetzt.

## Referenzen

- Runbook: `docs/runbooks/messaging.md`
- Vorgänger: ADR-0003 (Event-Bus als Port), ADR-0009 (Outbox härten), ADR-0010 (Inbox)
