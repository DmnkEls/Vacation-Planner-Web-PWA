# 20 Fehler in der Bedienung behoben

Ergebnis einer Durchsicht aller Ansichten am Handy und am Computer. Aufbau und Seiten bleiben, wie sie sind.

**Navigation**
- Die Seitenleiste am Computer enthält jetzt auch Jetzt, Welt, Mehr und den Import. Bisher waren Benachrichtigungen,
  Erinnerungen und die eigene Adresse dort nur über die Adresszeile erreichbar.
- Alles unter „Mehr“ markiert den Tab „Mehr“ und hat oben einen Weg zurück.
- Die Karte hat einen Zurück-Link statt zweier, und er führt zur Reise.
- Unbekannte Adressen zeigen einen Hinweis statt einer leeren Seite.
- Jede Seite hat ihren eigenen Titel im Browser, z. B. „Kosten · Portugal 2027“.

**Formulare**
- Escape, Tippen daneben, „Abbrechen“ und die Zurück-Taste fragen nach, wenn schon etwas eingetragen ist.
- Die Zurück-Taste schließt nur das Formular und verlässt nicht mehr die Seite (`lib/sheetStack.ts`).
- Fehlermeldungen sind immer im Bild: über dem Knopf oder am Feld. „Strecke hinzufügen“ springt zum fehlenden Ort.
- Unter dem Speichern-Knopf schaut kein Text mehr hervor. Reine Ansichten schließen mit „Schließen“.
- Ohne Zeitraum ist „Zeitraum hinzufügen“ der Hauptknopf; „Zeitraum reservieren“ kommt mit dem ersten Zeitraum.

**Inhalt**
- „Als bezahlt markieren“ und „Bezahlt“ beim Ausgleich lassen sich 6 Sekunden lang rückgängig machen.
- Ideen zählen unter „Jetzt“ nicht mehr als laufende oder nächste Reise.
- Taxi: Fahrzeit der Straßenroute statt festem Stadttempo. Flughafen Lissabon – Ferragudo: rund 3 Stunden, vorher 10.
  Ohne Route und für Bus oder Bahn gilt das Stadttempo nur noch für die ersten 10 km.

**Lesbarkeit**
- „bereist“ und „geplant“ unter „Welt“ haben genug Kontrast. Strecken haben ein erkennbares Symbol.
- Bei 320 px Breite wird kein Titel mehr abgeschnitten.
- Karte und Heute-Ansicht haben eine Überschrift, und Vorlesehilfen nennen den sichtbaren Text der Knöpfe.
