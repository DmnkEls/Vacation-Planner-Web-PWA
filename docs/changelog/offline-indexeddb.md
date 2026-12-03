# Offline-Speicher in IndexedDB, Unterkünfte offline (#76, Teil 2)

- **IndexedDB statt localStorage:** Cache, Warteschlange und Wetterdaten liegen jetzt in IndexedDB
  (`lib/idbStorage.ts`). localStorage fasst je nach Browser nur ~5 MB und blockiert beim Schreiben; bei mehreren
  Reisen mit Strecken, Restaurants und Wetter wurde das knapp, und `write()` verwarf zu große Einträge still.
  Der Offline-Client liest weiter synchron aus dem Arbeitsspeicher; `initStorage()` lädt beim Start (vor der
  Anmeldung, damit der Offline-Start den gemerkten Nutzer kennt), geschrieben wird im Hintergrund.
- **Übernahme:** Beim ersten Start nach dem Update wandern alle `vp:`-Einträge aus localStorage nach IndexedDB
  (auch eine noch wartende Warteschlange) und werden dort gelöscht. Ohne IndexedDB (privater Modus mancher
  Browser) bleibt alles in localStorage.
- **Unterkunfts-Optionen offline anlegen und bearbeiten:** Preise rechnet der Client wie das Backend
  (`OptionPrice`): Gesamtpreis und Preis je Nacht aus Betrag, Einheit und Nächten, mit dem erfassten Kurs in die
  Reisewährung, auf Cent gerundet. Eine Fremdwährung ohne Kurs bleibt online, weil der Server sie ablehnt.
- **Bewusst online:** Kostenpositionen. Die Antwort enthält Summen der ganzen Reise (je Kategorie, gezahlt,
  offen, nächste Fälligkeit); lokal nachgerechnet würden Zahlen bis zur Synchronisation falsch stehen.
- Der Ende-zu-Ende-Test prüft den Sync jetzt über die Oberfläche statt über localStorage.
