# „Heute“ in der richtigen Zeitzone, Beträge mit höchstens zwei Nachkommastellen (#80)

- **Zeitzone:** Ausgaben ohne Datum, Sparplan-Rate und Sparvorschlag der Kostenverteilung rechnen „heute“ jetzt
  über die `Clock`-Bean (`app.time-zone`, Standard Europe/Berlin). Vorher galt die Zone des Containers (UTC):
  zwischen 0 und 1 Uhr (Sommer: 2 Uhr) bekam eine Ausgabe das Datum vom Vortag. Eine ArchUnit-Regel verbietet
  `LocalDate.now()` und `LocalDateTime.now()` ohne Argument.
- **Beträge:** Alle Geldbeträge der API (Ausgaben, Kostenpositionen, Zahlungen, Unterkunft, Aktivitäten, Strecken,
  Sparplan) haben höchstens 9 Stellen vor und 2 nach dem Komma (422 mit Nutzertext). Vorher wurde `0,001 €`
  angenommen und als 0 Cent gerechnet, sehr große Werte endeten in einem 500er.
- Fremdwährungen mit Kurs bleiben wie gehabt (Reisewährung Euro, Preise in Fremdwährung werden umgerechnet).
