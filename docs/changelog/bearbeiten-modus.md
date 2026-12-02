# Löschen im Bearbeiten-Modus statt rotem „Entfernen“ je Zeile (#86)

- **Packliste** und **Mitreisende**: „Bearbeiten“ neben der Abschnittsüberschrift blendet „Entfernen“ ein, „Fertig“
  wieder aus (wie iOS-Listen). Vorher stand in jeder Zeile ein rotes „Entfernen“; in der Packliste löschte ein
  Fehltipp sofort.
- Der Schalter ist ein Knopf mit `aria-pressed`; Tastatur und Screenreader erreichen „Entfernen“ wie vorher.
- Bewusst unverändert: Packlisten-Vorlagen (eigene Verwaltungsseite mit Verschieben und Umbenennen je Eintrag) und
  eigene Einträge bei den Urlaubstagen (kleines ✕ mit Rückfrage).
- Wischen zum Löschen folgt nicht: Es bräuchte eine eigene Gestenbehandlung und wäre für Maus und Tastatur
  ohnehin nur eine Abkürzung.
