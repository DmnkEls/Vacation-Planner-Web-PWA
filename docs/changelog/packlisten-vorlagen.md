# Packlisten-Vorlagen (#50)

Die Packliste einer Reise lässt sich jetzt wiederverwenden: Eine **Vorlage** wie *Camping* oder *Handgepäck* gehört
der eigenen Person, wird an beliebig viele Reisen angehängt und kann als **Standard für neue Reisen** markiert
werden. Einen Einstieg dafür gibt es auf der Reiseübersicht (*Packlisten-Vorlagen*) und in der Packliste einer
Reise (*Vorlage anhängen*, *Als Vorlage speichern*).

- **Vorlagen pflegen** (ADR-0026, immer nur die eigenen; eine fremde Vorlage gibt 404):
  `GET/POST /api/v1/packing/templates` (Name bis 80 Zeichen, höchstens 50 Vorlagen), `PUT/DELETE /api/v1/packing/templates/{id}`.
  Einträge: `POST /api/v1/packing/templates/{id}/items` (Text bis 255 Zeichen, höchstens 100, keine Doppelte –
  Groß-/Kleinschreibung und Leerraum zählen nicht, sonst 422 „Dieser Eintrag steht schon in der Vorlage.“),
  `PUT/DELETE /api/v1/packing/templates/{id}/items/{itemId}`, Reihenfolge als ganze Liste:
  `PUT /api/v1/packing/templates/{id}/items/order` mit `{ "itemIds": ["…", "…"] }` (alle IDs, sonst 422).
- **Anhängen:** `POST /api/v1/trips/{tripId}/packing/templates/{templateId}` (Bearbeitungsrecht nötig, sonst 403)
  hängt eine **eigene** Vorlage an die Packliste der Reise – als **Kopien**: Was schon auf der Liste steht, wird
  übersprungen, Neues kommt ans Ende (fortlaufende `position`), die Antwort enthält nur die neuen Einträge
  (`PackingItemResponse { id, tripId, text, checked, position }`). Vorlage und Reise ändern sich danach getrennt;
  ein Löschen der Vorlage verändert keine Reise, dieselbe Vorlage an zwei Reisen hat unabhängige Häkchen.
- **Ableiten:** `POST /api/v1/trips/{tripId}/packing/templates` mit `{ "name": "Handgepäck" }` macht aus der
  aktuellen Packliste der Reise eine neue Vorlage (ohne Doppelte, in der Reihenfolge der Liste).
- **Standard für neue Reisen:** `GET/PUT /api/v1/packing/templates/settings` mit
  `{ "defaultTemplateIds": ["…", "…"] }` (Reihenfolge zählt). `TripService.create` ruft die Standard-Vorlagen des
  Organisators **in derselben Transaktion** über den neuen Port `TripStarter` auf (`PackingTripStarter` im Modul
  `packing`) – eine neue Reise startet also mit diesen Einträgen; schlägt das Anhängen fehl, wird die Reise nicht
  angelegt. Andere Nutzer sehen von den Standard-Vorlagen nichts; eine gelöschte Vorlage fällt aus der Einstellung.
- **Reihenfolge der Packliste:** `packing_items` hat jetzt eine `position` (V602); Einträge kommen in der Position,
  bei Gleichstand nach ID. `POST /api/v1/trips/{tripId}/packing` hängt ans Ende. `PackingItemResponse` trägt `position`.
- **Offline (ADR-0013):** Das Anhängen einer einmal geladenen Vorlage funktioniert offline (Texte ohne Doppelte
  landen mit Platzhalter-IDs in der Liste und werden später gesendet). Vorlagen anlegen oder pflegen braucht eine
  Verbindung – der Server vergibt die IDs.

**Frontend:** Seite *Packlisten-Vorlagen* (`/packing-templates`) mit Liste (Name, Zahl der Einträge, Vorschau),
Auswahl je Vorlage, Einträgen mit „Nach oben“/„Nach unten“, Umbenennen, Entfernen, Hinzufügen, „Vorlage löschen“
(nach Rückfrage) und dem Umschaltknopf „☆ Standard“ (noch kein Standard) bzw. „★ Standard“ je Vorlage. In der Packliste: „Vorlage anhängen“ (Auswahlfenster
mit den eigenen Vorlagen, Rückmeldung was dazugekommen ist) und „Als Vorlage speichern“ (Name vorgeschlagen).
Betrachter sehen keine der beiden Knöpfe. Zwei Info-Kreise erklären Vorlagen und Standard-Vorlagen.

**Mock-API:** `src/mock/mockPackingTemplates.ts` mit denselben Regeln und Meldungen; neue Reisen im Mock starten
mit der Standard-Vorlage *Handgepäck*.

**Tests:** `PackingTemplateTest`, `PackingTemplateServiceTest`, `PackingTripStarterTest`, `PackingServiceTest`
(Unit, `packing`), `TripServiceTest` (Start-Reihenfolge, Startfehler), `PackingTemplateFlowIT` (Ablauf gegen die
echte Datenbank: pflegen, anhängen ohne Doppelte, unabhängige Häkchen, ableiten, Standard für neue Reisen, Rechte,
Datenschutz, ungültige Eingaben), `openApiSpecMatchesCommittedContract` (OpenAPI aktuell); Frontend: `offline.test.ts`,
`packingTemplates.test.ts`, `helpTexts.test.ts`.
