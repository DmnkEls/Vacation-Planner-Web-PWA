# 0005. Spring Boot 4.1 / Java 25

- **Status:** Angenommen
- **Datum:** 2026-07-12
- **Entscheider:** Dominik

## Kontext

Zum Projektstart (2026) ist Spring Boot 3.x am Ende seines Supports; Spring Boot 4
(Spring Framework 7, Hibernate 7, Jakarta EE 11) ist der aktuelle GA-Zweig. Java 25
ist das aktuelle LTS. „Latest-Deps by Policy" (siehe Hauptplan) verlangt aktuellste
GA-Versionen.

## Entscheidung

Backend auf **Spring Boot 4.1.3** + **Java 25 (Temurin)**. Parent erbt vom
`spring-boot-starter-parent:4.1.3`. Weitere pinned Versionen: MapStruct 1.6.3,
springdoc-openapi 3.0.3 (Boot-4-Line), Flyway via Boot (12.x).

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Boot 4.1 / Java 25 (gewählt)** | aktuell, LTS, Virtual Threads GA, bessere Obs. | 3rd-Party-Starter teils noch nicht Boot-4-reif |
| Boot 3.3.x / Java 21 | größeres Ökosystem, viele Tutorials | läuft 2026 aus Support; „veraltet" zum Start |

## Konsequenzen & Boot-4-Eigenheiten (in M1 passiert)

- **Flyway**: In Boot 4 wurde die Autoconfig ausgelagert — `flyway-core` allein reicht
  **nicht**. Es wird `spring-boot-starter-flyway` benötigt (bringt
  `spring-boot-flyway`-Autoconfig). Zusätzlich `flyway-database-postgresql` (Flyway 10+
  trennt DB-Treiber).
- **Testcontainers**: Boot 4.1 importiert `testcontainers-bom:2.0.5`. In **2.x wurden
  die DB-Module umbenannt** (`org.testcontainers:postgresql` existiert nur bis 1.21.4).
  Daher pinnen wir Testcontainers auf **1.21.4** (letzte 1.x, mit `PostgreSQLContainer`
  + `junit-jupiter`).
- **MockMvc**: `@AutoConfigureMockMvc` nicht zuverlässig verfügbar → MockMvc manuell am
  `WebApplicationContext` aufsetzen (`MockMvcBuilders.webAppContextSetup`).
- **Positiv:** Virtual Threads, verbesserte Actuator/Observability, strukturiertere Config.

## Referenzen

- M0.1 Changelog (JDK/Maven-Setup), M1 Changelog (Boot-4-Eigenheiten)
