# Module (Bounded Contexts)

Die Module leben unter `apps/backend/modules/`. Jedes Modul folgt dem Aufbau
`domain / application / infrastructure / interfaces` und hat ein eigenes DB-Schema.

| Modul | Verantwortung | Status |
|---|---|---|
| [trips](../../apps/backend/modules/trips) | Urlaub (Zeitraum, Ziel, Status, mögliche Zeiträume) | umgesetzt |
| [collaboration](../../apps/backend/modules/collaboration) | Teilen per Einladungslink, Rollen/ACLs, Links zurückziehen (#79) | umgesetzt |
| [budget](../../apps/backend/modules/budget) | Budget, Kategorien, Ausgaben | teilweise: Reisekosten (Positionen, Zahlungen, Summen je Kategorie, Fristen) (#26); Verteilung je Position (#27) |
| [deadlines](../../apps/backend/modules/deadlines) | Fristenliste je Reise und über alle Reisen, Häkchen, Erinnerungs-Abstände, Erinnerungslauf | umgesetzt (#22) |
| [expenses](../../apps/backend/modules/expenses) | Kosten-Teilung, „wer schuldet wem" | Ausgaben mit gleichmäßiger Aufteilung und Ausgleichsvorschlägen; Quelle für `costsplit` (#27) |
| [costsplit](../../apps/backend/modules/costsplit) | Wer trägt was: Soll, gezahlt, Differenz je Person, Ausgleichsliste über alle Quellen, Sparvorschlag | umgesetzt (#27) |
| [savings](../../apps/backend/modules/savings) | Sparplan je Reise mit Rate bis zur Deadline | umgesetzt |
| [accommodation](../../apps/backend/modules/accommodation) | Unterkünfte, Buchungen | teilweise: Unterkunfts-Optionen sammeln und vergleichen (#19), Unterbringung mit Zeitraum und Reihenfolge (#20) |
| [activities](../../apps/backend/modules/activities) | Ausflüge, Tagesplan | umgesetzt: Aktivitäten je Reisetag mit Tagesplan (#23), Übernahme eines Lokals aus der Restaurant-Liste (#24, ADR-0023); Übernahme als Kosten folgt (#26) |
| [itinerary](../../apps/backend/modules/itinerary) | Strecken der Reise: Anreise, Abreise, Wege (Auto, Zug, Flug, Schiff); Tagesablauf folgt | teilweise: Strecken mit Flughafen-Verzeichnis (#21, [README](../../apps/backend/modules/itinerary/README.md)); Tagesablauf (Projektion) geplant |
| [packing](../../apps/backend/modules/packing) | Packlisten, Packlisten-Vorlagen als Kopien, Standard-Vorlagen für neue Reisen | umgesetzt (M5, #50, Schema `packing`, [README](../../apps/backend/modules/packing/README.md), [ADR-0026](../adr/0026-packlisten-vorlagen-als-kopien.md)) |
| [integrations](../../apps/backend/modules/integrations) | Wetter je Reisetag (Open-Meteo, #25), Feiertage (Jollyday), Restaurants im Umkreis (Overpass, #24) | teilweise: Wetter (#25), Feiertage (#17), Restaurants (#24); POIs/Wikipedia folgen |
| [notifications](../../apps/backend/modules/notifications) | In-App, E-Mail, Web-Push | teilweise: Einträge aus `DeadlineReminderDue` (#22, Schema `notifications`), Zustellung per Web Push (#28, Schema `notifications`, V1202); In-App-Anzeige und E-Mail offen |
| [leave](../../apps/backend/modules/leave) | Urlaubstage: Kontingent je Person und Jahr, verplante Tage aus Reisen, Empfehlung zusammenhängender Blöcke mit Feiertagen und Brückentagen, Urlaubskosten je möglichem Reisezeitraum | umgesetzt (#33, Schema `leave`, [README](../../apps/backend/modules/leave/README.md), [ADR-0025](../adr/0025-urlaubstage-kontingent-und-bloecke.md)) |
| [common](../../apps/backend/common) | Shared Kernel: Event-Bus-Ports, Outbox, Security-Utils | umgesetzt |

Ein eigenes Modul `identity` war geplant, ist aber entfallen: Anmeldung und Profil liegen in Keycloak, der
Anzeigename wird in `collaboration` gespiegelt (`/api/v1/me`).

> Module mit eigener `README.md` beschreiben dort Aggregate, Events und Schnittstellen.
