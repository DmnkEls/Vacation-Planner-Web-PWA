# expenses (Bounded Context)

Siehe Changelog M5 (`docs/changelog/M5.md`) und Quellcode unter `src/main/java/.../expenses/`.

Ausgaben werden gleichmäßig unter den Beteiligten aufgeteilt; die Ausgleichsvorschläge
(`GET /api/v1/trips/{tripId}/expenses/settlements`) gelten unverändert. Seit #27 meldet `ExpensesCostSplit` jede
Ausgabe an das Modul `costsplit` (Port `CostSplitSource`): der Zahler trägt den Betrag voll, verteilt wird
gleichmäßig auf die Beteiligten – dort entsteht gemeinsam mit den Kostenpositionen die Liste „Wer trägt was“
(ADR-0020).
