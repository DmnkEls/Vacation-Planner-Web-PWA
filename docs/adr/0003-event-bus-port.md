# 0003. Event-Bus als Port (NATS-Impl folgt in M3)

- **Status:** Angenommen. Der NATS-Transport ist durch ADR-0014 ersetzt, der Port gilt weiter.
- **Datum:** 2026-07-12
- **Entscheider:** Dominik

## Kontext

Module sollen entkoppelt kommunizieren (Seam für späteren Service-Split, siehe
ADR-0002). Nahe liegend: Spring-`ApplicationEvent`s. Damit wären Producer/Consumer
aber an den Spring-Kontext gebunden — ein späterer Wechsel auf NATS (geplantes
Messaging, für Notifications-Fan-out und externe Adapter) würde alle Aufrufer
berühren. Da das Projekt bewusst NATS integrieren will, entsteht sonst technische
Schuld.

## Entscheidung

Wir definieren den Event-Bus als **eigenen Port** (`common.events.EventBus`).

- In **M1** existiert eine Platzhalter-Implementierung `InMemoryEventBus` (loggt nur).
- In **M3** wird eine NATS/JetStream-Implementierung eingefügt (gleicher Typ, drop-in),
  plus Outbox-Worker für reliable Delivery.

Aufrufer (z.B. `TripService`) kennen nur das Interface `EventBus` — nie NATS direkt.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Port + austauschbare Impl (gewählt)** | spätere NATS-Integration ohne Aufrufer-Änderung; lehrt Ports & Adapters | minimal mehr Code (Interface + 2 Impl) |
| Spring-`ApplicationEvent` direkt | am einfachsten | spätere Umstellung teuer; verdeckt die Messaging-Abhängigkeit |
| NATS ab M1 sofort | früh real | NATS/Outbox-Infra überfordert den ersten Meilenstein; Fokus lag auf Domain/REST |

## Konsequenzen

- **Positiv:** Klare Trennbarkeit; Testbarkeit (Mock des EventBus in Unit-Tests).
- **Negativ / Risiken:** zwei Implementierungen pflegen; Gefahr, dass Events in M1
  „nur geloggt" werden und vergisst, M3 nachzuziehen.
- **Folgen:** `common.outbox` (Skeleton) ist bereits angelegt; Outbox-Worker + NATS in M3.

## Referenzen

- Verwandt: ADR-0002 (Modularer Monolith), Hauptplan Sektion 5 (NATS-Design)
