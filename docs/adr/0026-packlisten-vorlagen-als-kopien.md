# 0026. Packlisten-Vorlagen als Kopien, Standard-Vorlagen über einen synchronen Port beim Anlegen der Reise

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #50 will Packlisten, die man wiederverwendet: eine Vorlage wie *Camping* oder *Handgepäck* anlegen, Einträge
pflegen und in eine Reise anhängen, aus einer fertigen Packliste eine Vorlage ableiten und einige Vorlagen als
*Standard für neue Reisen* festlegen. Vorlagen sind privat (jeder pflegt seine eigenen); anhängen und ableiten
darf, wer die Reise bearbeiten darf, Betrachter sehen nur.

Zu klären war:

- **Verknüpfung oder Kopie?** Ein Reise-Eintrag könnte auf den Vorlagen-Eintrag zeigen – dann würde eine Änderung an
  der Vorlage jede Reise verändern, an der sie hängt, und das Löschen der Vorlage bräuchte eine Regel für verwaiste
  Einträge. Außerdem soll dieselbe Vorlage an zwei Reisen unabhängige Häkchen haben.
- **Wie kommt die Standard-Vorlage auf eine neue Reise?** `trips` kennt keine Packlisten, und `packing` soll
  `trips` nicht direkt ansprechen. Ein `TripCreated`-Event käme erst nach dem Commit über das Outbox-Relay – die
  Reise wäre für einen Moment ohne Einträge, und ein Fehler beim Anhängen würde die Reise trotzdem existieren lassen.
- **Reihenfolge.** Packlisten-Einträge hatten bisher keine Position; angehängte Einträge sollen ans Ende und in
  der Reihenfolge der Vorlage stehen.
- **Offline (ADR-0013).** Die Packliste ist offline-fähig; das Anhängen einer Vorlage sollte es bleiben, solange
  die Vorlage einmal geladen wurde. Das Pflegen der Vorlagen vergibt IDs auf dem Server.

## Entscheidung

1. **Anhängen erzeugt Kopien.** `POST /api/v1/trips/{tripId}/packing/templates/{templateId}` legt für jeden
   Vorlagen-Eintrag, der (ohne Rücksicht auf Groß-/Kleinschreibung und Leerraum) noch nicht auf der Liste steht,
   einen eigenen `packing_items`-Eintrag an – mit `checked = false` und der nächsten freien Position. Es gibt keinen
   Bezug zwischen Reise-Eintrag und Vorlage: Vorlage und Reise ändern sich danach getrennt, ein Löschen der Vorlage
   verändert keine Reise, dieselbe Vorlage an zwei Reisen hat unabhängige Häkchen. Die Antwort enthält nur die neu
   angelegten Einträge, damit die Oberfläche sagen kann, was dazugekommen ist.
2. **Vorlagen sind ein eigener Datenbestand im Modul `packing`** (Schema `packing`, Serie V6xx, out-of-order wie die
   anderen Serien): `templates` (ID, `owner_id`, Name bis 80 Zeichen), `template_items` (Vorlage, Text bis 255,
   `position`; Löschen der Vorlage löscht ihre Einträge per `ON DELETE CASCADE`), `template_defaults`
   (Nutzer, Vorlage, `position`; ein Nutzer höchstens 50 Vorlagen, eine Vorlage höchstens 100 Einträge). Die
   Reihenfolge der Einträge und der Standard-Vorlagen wird als ganze Liste gespeichert (`PUT …/items/order`
   mit allen IDs, `PUT /settings` mit allen Standard-IDs) – wie beim Tagesplan (ADR-0017). Ersetzt wird durch
   Löschen und Einfügen, damit die Positionen ohne Key-Konflikt neu vergeben werden können.
3. **Standard-Vorlagen laufen über einen synchronen Port in `common`: `TripStarter`.** `TripService.create` ruft
   nach `grantOwner` und vor `publishAll` jeden registrierten `TripStarter` auf (`onStart(tripId, organizerId)`) – in
   derselben Transaktion. `PackingTripStarter` im Modul `packing` hängt die Standard-Vorlagen des Organisators in
   der gewählten Reihenfolge an; schlägt ein Starter fehl, wird die Reise nicht angelegt. `trips` kennt damit nur
   den Port, `packing` hängt weiterhin nur an `common` (das Reise-Recht prüft `TripAccess` dort) – die
   Architektur-Regeln bleiben unverändert.
4. **Ableiten** (`POST /api/v1/trips/{tripId}/packing/templates` mit `{ name }`) erzeugt eine Vorlage des Nutzers aus
   den Texten der aktuellen Packliste der Reise – ohne Doppelte, in der Reihenfolge der Liste. Die Reise bleibt,
   wie sie ist.
5. **Rechte.** Lesen, Anlegen, Umbenennen und Löschen von Vorlagen und Einstellungen kennt nur den Nutzer selbst;
   eine fremde Vorlage gibt 404 wie sonst auch. Anhängen und Ableiten verlangen das Bearbeitungsrecht auf der Reise
   (`TripAccess.requireEdit`, Betrachter erhalten 403) – und eine **eigene** Vorlage: Die Vorlage eines anderen
   Teilnehmers bleibt unsichtbar (404).
6. **Offline.** Das Frontend rechnet das Anhängen einer einmal geladenen Vorlage lokal in den Cache ein (Texte ohne
   Doppelte, Platzhalter-IDs, `Idempotency-Key`) und sendet es später; der Server entscheidet dann neu. Vorlagen
   anlegen oder pflegen braucht eine Verbindung – der Server vergibt die IDs (ADR-0013), die Oberfläche sagt das.

## Alternativen

- **Verknüpfung mit Vorlagen-Eintrag.** Sparte Zeilen, verband aber den Lebenszyklus von Vorlage und Reise: Ändern
  der Vorlage hätte alle Reisen verändert (oder man hätte Versionen brauchen), Löschen hätte Regeln für Verweise
  gebraucht, und unabhängige Häkchen wären nur mit zusätzlichem Zustand je Reise möglich gewesen. Kopien sind
  langweilig und genau richtig.
- **`TripCreated`-Event mit Handler in `packing`.** Wäre asynchron nach dem Commit: Die Reise erschiene ohne
  Einträge, ein Fehler beim Anhängen ließe sich nicht mehr der Anlage zuschreiben, und der Nutzer sähe je nach
  Timing eine leere oder eine gefüllte Liste. Der synchrone Port hält alles in einer Transaktion.
- **Vorlagen nur im Frontend (lokal je Gerät).** Wären nicht geräteübergreifend und könnten nicht beim Anlegen
  auf dem Server berücksichtigt werden; außerdem hätte jede Oberfläche dieselben Regeln (Doppelte, Grenzen) neu
  implementieren müssen.
- **`packing_items` um `template_item_id` ergänzen.** Verleitet zu einem Bezug, der laut Punkt 1 gerade nicht
  gewollt ist.

## Folgen

- `packing_items` bekommt eine `position` (V602, Standard 0); alte Einträge behalten ihre Reihenfolge über die ID
  als zweiten Sortierschlüssel. `PackingItem` trägt die Position, der alte Vier-Argument-Konstruktor setzt 0.
- `TripService` hat einen zweiten Konstruktor mit `List<TripStarter>`; der alte Fünf-Argument-Konstruktor bleibt
  für Tests und delegiert mit einer leeren Liste.
- Ein Startfehler verhindert die Reise (`TripServiceTest.createFailsWhenAStarterFails`); das ist gewollt und
  konsistent mit Buchungen (`TripBookingItems`), die genauso in der Transaktion laufen.
- Vom Löschen einer Standard-Vorlage fällt nur die Einstellung weg; bereits angelegte Reisen bleiben unverändert.
- Grenzen: 50 Vorlagen je Nutzer, 100 Einträge je Vorlage, Name bis 80 Zeichen, Eintrag bis 255 Zeichen;
  Duplikate werden beim Anlegen und Anhängen übersprungen bzw. mit 422 abgelehnt.
- Dokumentation: `docs/changelog/packlisten-vorlagen.md`, Modul-README `packing`.
