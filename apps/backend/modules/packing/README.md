# packing (Bounded Context)

Packliste einer Reise (Einträge, Häkchen, Reihenfolge) und die privaten **Vorlagen** einer Person, die sich an
Reisen anhängen, aus einer Packliste ableiten und als Standard für neue Reisen festlegen lassen (#50, ADR-0026).
Angehängt wird immer eine Kopie – zwischen Reise-Eintrag und Vorlage gibt es keinen Bezug.

Changelogs: `docs/changelog/M5.md` (Packliste) und `docs/changelog/packlisten-vorlagen.md` (#50).

## Gespeichertes (Schema `packing`, Serie V6xx, out-of-order)

- `packing_items` – Eintrag einer Reise: `trip_id`, Text bis 255 Zeichen, `checked`, `position` (V602; ältere
  Einträge stehen bei 0 und behalten über die ID ihre bisherige Folge). Mit der Reise gelöscht.
- `templates` (V603) – Vorlage: `owner_id` (privat), Name bis 80 Zeichen; höchstens 50 je Person.
- `template_items` – Eintrag einer Vorlage: `template_id` (löscht mit der Vorlage), Text bis 255 Zeichen,
  `position`; höchstens 100 je Vorlage, keine Doppelten.
- `template_defaults` – Standard-Vorlagen einer Person: (`user_id`, `template_id`, `position`); die Folge zählt
  beim Befüllen einer neuen Reise.

## Domäne (`domain`, ohne Spring und Persistenz)

- `PackingItem` – Eintrag mit `position`; `toggled()` behält sie.
- `PackingText` – bereinigt Texte (Trim, innerer Leerraam) und vergleicht ohne Groß-/Kleinschreibung
  (`PackingText.same`); Grundlage für „steht schon auf der Liste / in der Vorlage“.
- `PackingTemplate` – Wertobjekt mit allen Regeln: Name pflicht („Die Vorlage braucht einen Namen.“, max. 80),
  Einträge pflicht („Der Eintrag darf nicht leer sein.“, max. 255), keine Doppelten („Dieser Eintrag steht schon
  in der Vorlage.“), Grenzen 100 Einträge und 50 Vorlagen, Reihenfolge als ganze Liste („Die Reihenfolge passt
  nicht zu den Einträgen der Vorlage – bitte neu laden.“).
- `PackingTemplateRepository` – Port (`findAllByOwnerId`, `findById`, `save`, `deleteById`, `countByOwnerId`,
  `defaultTemplateIdsOf`, `saveDefaultTemplateIds`); nicht gefundene IDs melden die Ausnahmen
  `PackingTemplateNotFoundException` / `PackingTemplateItemNotFoundException` → 404.

## Anwendung (`application`)

- `PackingService` – Liste, Hinzufügen (ans Ende), Abhaken, Entfernen; `appendAll` (Texte ohne Doppelte ans
  Ende, liefert die neuen Einträge) und `textsOf` (Texte der Liste in Folge) für die Vorlagen.
- `PackingTemplateService` – Vorlagen anlegen, aus einer Packliste ableiten (`derive`), umbenennen, löschen,
  Einträge pflegen und umsortieren, Standard-Einstellungen (`settings`/`saveSettings`), `attach` (eigene Vorlage
  an die Packliste einer Reise). Alles nur für die eigene Person; fremde IDs geben 404.
- `PackingTripStarter` – implementiert den `common`-Port `TripStarter`: `TripService.create` ruft beim Anlegen
  einer Reise in derselben Transaktion `onStart(tripId, organizerId)`; hier werden die Standard-Vorlagen des
  Organisators in gewählter Folge angehängt.

## API (`interfaces/rest`)

Packliste der Reise (Lesen = alle Teilnehmer, Ändern = OWNER/EDITOR über `TripAccess.requireEdit`, sonst 403):

- `GET    /api/v1/trips/{tripId}/packing` · `POST` (201, `{ text }`) · `POST …/{itemId}/toggle` · `DELETE …/{itemId}` (204)
- `POST   /api/v1/trips/{tripId}/packing/templates/{templateId}` – eigene Vorlage anhängen (201, Liste der neuen Einträge)
- `POST   /api/v1/trips/{tripId}/packing/templates` – aus der Packliste ableiten (201, `{ name }` → Vorlage)

Vorlagen (privat, `PackingTemplateController`; Methoden absichtlich eindeutig benannt, damit springdoc keine
bestehenden `operationId`s umnummeriert):

- `GET    /api/v1/packing/templates` (`listPackingTemplates`) · `POST` (201, `createPackingTemplate`)
- `PUT    /api/v1/packing/templates/{id}` (`renamePackingTemplate`) · `DELETE` (204, `deletePackingTemplate`)
- `POST   /api/v1/packing/templates/{id}/items` (201, `addItem`) · `PUT/DELETE …/items/{itemId}` (`renameItem`, `removeItem`)
- `PUT    /api/v1/packing/templates/{id}/items/order` – `{ itemIds }`: alle IDs in der gewünschten Folge (`reorder`)
- `GET    /api/v1/packing/templates/settings` (`settings`) · `PUT` (`savePackingTemplateSettings`) – `{ defaultTemplateIds }`

Ungültige Eingaben geben 422 mit Nutzertext (`IllegalArgumentException`), fehlende oder fremde Vorlagen 404.
