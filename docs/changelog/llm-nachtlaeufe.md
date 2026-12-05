# Nachtläufe mit Sprachmodell: Steckbriefe, Verhaltensregeln, Packvorschläge (#112, #113, #115)

Gemeinsamer Ablauf: Die App merkt Aufträge vor, nachts ab 3:30 Uhr (`APP_NOTES_CRON`) arbeitet das Backend sie mit
gemma3:4b ab, der Code prüft jede Antwort. Ohne eingerichtetes Sprachmodell bleibt alles wie bisher.

- **Steckbriefe für Orte (#112):** Merkmale aus fester Liste (romantisch, für Regentage, ruhig, eher lokal, mit Kindern,
  Aussicht), ungefähre Dauer und – nur mit Wikipedia-Auszug – eine kurze Beschreibung daraus. Merkmale sind Filter in
  der Liste der Orte.
- **Verhaltensregeln je Land (#113):** bis zu fünf kurze Regeln aus den Wikivoyage-Abschnitten im Reise-Briefing.
  Regeln mit Ziffern verwirft der Code; Strom, Notruf und Trinkgeld bleiben feste Daten.
- **Packvorschläge (#115):** aus Ziel, Monat, Klima der Vorjahre und Aktivitäten; was schon auf der Liste steht, fällt
  weg; Übernahme per Tipp.
