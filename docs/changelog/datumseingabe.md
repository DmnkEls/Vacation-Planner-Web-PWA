# Datumseingabe: ein Kalender für alles

Alle nativen Datumsfelder (zwei getrennte „von“/„bis“-Felder, jedes mit eigenem Systemdialog) sind durch einen gemeinsamen
Kalender ersetzt:

- **Zeiträume** (`DateRangeField`): ein Feld „12. Dez. – 19. Dez. 2026“. Tippen öffnet den Kalender, erster Tipp = Start,
  zweiter = Ende, danach schließt er von selbst. Der Zeitraum ist farbig hinterlegt, oben steht die Zeit und bei
  Unterkünften die Zahl der Nächte. Ein früherer Tag wird zum neuen Start. Bei Unterkünften muss es mindestens eine Nacht sein.
  Eingesetzt bei: Reise anlegen und bearbeiten, neuer Zeitraum, Zeitraum reservieren, Aufenthalt (Check-in – Check-out).
- **Einzelne Tage** (`DateField`): ein Tipp wählt und schließt. Eingesetzt bei: Deadline im Sparplan, Tag der Urlaubstage
  (nur im Jahr, öffnet im Januar dieses Jahres, wenn nicht das laufende), Zahlung fällig/bezahlt, Stornofrist (mit „Entfernen“).
- Gemeinsame Teile: `CalendarSheet` (Monatsraster mit Montag zuerst, „Heute“, Monatswechsel, gesperrte Tage), reine
  Auswahl-Logik in `lib/dateRange.ts` mit Tests. Tage tragen vollständige Beschriftungen („Samstag, 12. Dezember 2026“).
- Keine Änderung an Daten und API.
