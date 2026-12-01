# 0023. Restaurant als Aktivität: Übernahme in den Tagesplan ohne neuen Endpunkt und ohne Kopie-Bezug

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #24 will unter der Vorschlagsliste der Restaurants in der Nähe die Möglichkeit, ein Lokal **„als Aktivität
oder Idee für einen Tag zu übernehmen“** – der Tagesplan aus #23 ist das Ziel. Die Liste selbst speichert nichts
(ADR-0021): Sie ist ein Zwischenspeicher je Unterkunft und Umkreis, keine eigenen Einträge der Reise. Ein Lokal ist
also ein Vorschlag, eine Aktivität ein Eintrag mit Tag, Uhrzeit, Ort, Kosten und Buchungsstand.

Zu klären war, wo die Übernahme passiert und was aus einem Lokal wird:

- ein eigener Backend-Endpunkt, der eine OSM-Id annimmt und eine Aktivität anlegt,
- ein dauerhafter Bezug zwischen Aktivität und Lokal (etwa `osmId` an der Aktivität), damit man weiß, woher der
  Eintrag kommt und nichts doppelt übernommen wird,
- oder ein reines Frontend, das aus dem Lokal die Eingabe des Aktivitätsformulars füllt und den bestehenden
  Endpunkt `POST /api/v1/trips/{tripId}/activities` nutzt.

## Entscheidung

1. **Die Übernahme ist ein Frontend-Schritt über den bestehenden Endpunkt.** `restaurantActivity()` in
   `lib/restaurants.ts` macht aus einem `RestaurantItemDto` die Eingabe des Aktivitätsformulars, `checkedActivity()`
   (dieselbe Prüfung wie im Tagesplan) validiert sie, `api.addActivity()` legt sie an. Es gibt keinen neuen Endpunkt,
   keine neue Tabelle und keine Erweiterung des Vertrags – die Rechteprüfung (OWNER und EDITOR), die Regel „Datum im
   Reisezeitraum“ und das Limit von 200 Aktivitäten greifen unverändert im Modul `activities`.
2. **Was aus einem Lokal wird.** Titel und Ortsname sind der Name des Lokals, Kategorie `FOOD` („Essen & Trinken“),
   Koordinaten und der Karten-Link (OpenStreetMap) werden übernommen, Adresse und Öffnungszeiten stehen in den
   Notizen. Der **Betrag bleibt leer**: OpenStreetMap kennt keine Preise, und eine Aktivität ohne Betrag ist im
   Tagesplan kein Kostenpunkt. Wer den Preis kennt, trägt ihn dort ein – der Eintrag ist dann ein normaler.
3. **Ohne Uhrzeit eine Idee, mit Uhrzeit fest eingeplant.** Das ist die Unterscheidung, die der Tagesplan schon
   trifft (ADR-0017: Einträge mit Uhrzeit stehen nach der Uhrzeit, Ideen ohne Uhrzeit danach). Die Übernahme
   fragt deshalb nur den Tag und optional eine Uhrzeit; vorgeschlagen ist heute, wenn das in der Reise liegt,
   sonst der erste Reisetag – so wie der Tagesplan selbst startet.
4. **Kein dauerhafter Bezug.** Die Aktivität weiß nicht, aus welchem Lokal sie entstand. Der Vorschlag ist eine
   Hilfe beim Planen; nach dem Übernehmen ist der Tagesplan-Eintrag die Wahrheit und darf dort umbenannt, verschoben
   oder gelöscht werden. Die Liste markiert ein übernommenes Lokal nur so lange, bis die Seite neu geladen wird –
   ein zweites Anlegen ist damit möglich, aber bewusst, nicht versehentlich.
5. **Einstieg in den Tagesplan.** `TripActivities.vue` öffnet mit `?date=JJJJ-MM-TT` direkt auf diesem Tag; die
   Bestätigung unter dem Lokal verlinkt dorthin. Hat die Reise keinen Zeitraum, erklärt das Formular das direkt
   (das Backend antwortete sonst mit 409) und die Übernahme bleibt aus.

## Alternativen

- **Backend-Endpunkt mit OSM-Id.** Hätte den Vorschlag in der Aktivität persistiert und Doppeltes verhindert –
  aber nur so lange der Cache-Eintrag existiert (30 Tage) und nur für diese eine Anfrage; dafür ein neuer Endpunkt,
  eine neue Spalte, Vertragsänderung und eine zweite Regel für Rechte und Reisezeitraum. Der Nutzen trägt das nicht.
- **Restaurant-Id an der Aktivität.** Einen Vorschlag nachträglich „nachzuführen“ (geänderte Öffnungszeiten)
  wäre denkbar, verlangt aber eine laufende Abhängigkeit vom Zwischenspeicher; der Tagesplan würde Einträge
  enthalten, deren Herkunft verschwindet. Notizen mit Adresse und Öffnungszeiten reichen für den Reisealltag.

## Folgen

- Die Übernahme ist mit den bestehenden Tests des Tagesplans abgedeckt; neu sind nur die Abbildung (Notizen,
  Kategorie, leerer Betrag) und der Ablauf in der Liste (Rechte, Tag, Uhrzeit, Fehler, Bestätigung, Link).
- Die Aktivität ist nach dem Übernehmen ein normaler Eintrag: Kosten, Buchungsstand und Umbenennung passieren im
  Tagesplan, nicht in der Restaurant-Liste.
- Die OpenStreetMap-Herkunft steht weiterhin nur an der Liste (ADR-0021); die Aktivität trägt nur den Karten-Link.
- **Migrationen:** Dieser Schritt legt keine Tabellen an und verschiebt keine Versionen; die Aktivitäten behalten
  `V901__init_activities.sql` (Serie V9xx).
