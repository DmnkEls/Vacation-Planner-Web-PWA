# Zeitraum reservieren und festlegen (#18)

Aus einer Idee mit mehreren Zeitfenstern wird jetzt mit einem Griff eine **Reservierung** für genau einen
dieser Zeiträume. Die Reservierung gilt bei allen Teilnehmern im Kalender als belegt, lässt sich aber jederzeit
verschieben oder aufheben – ohne dass etwas verloren geht.

- **Reservieren für einen Zeitraum:** `POST /api/v1/trips/{id}/status` mit `{ "status": "RESERVED", "periodId": "…" }`.
  Der gewählte Zeitraum wird der bevorzugte – und damit der reservierte Zeitraum der Reise. Ohne `periodId`
  gilt der bereits bevorzugte Zeitraum. `periodId` ist nur beim Reservieren erlaubt (sonst 422), ein Zeitraum
  einer anderen Reise wird mit 404 abgewiesen.
- **Reservierter Zeitraum folgt dem Stern:** Bei *Reserviert* entsprechen Start und Ende der Reise dem bevorzugten
  Zeitraum – wie bei einer Idee. Verschiebt man den Stern auf einen anderen gesammelten Zeitraum, wandert die
  Reservierung mit; die Reise trägt dann sofort die neuen Daten.
- **Geschützt:** Bei einer reservierten Reise lässt sich der bevorzugte Zeitraum weder entfernen noch den Stern
  nehmen (jeweils 409) – so bleibt immer ein fester Zeitraum. Alternativen dürfen weiter gesammelt, bevorzugt
  und entfernt werden.
- **Festlegen:** Mit dem Wechsel zu *Festgelegt* werden Start und Ende aus dem reservierten Zeitraum übernommen,
  die übrigen Möglichkeiten entfallen (wie in #17).
- **Aufheben:** *Reservierung aufheben* (`RESERVED` → `IDEA`) stellt die Idee wieder her; alle gesammelten
  Zeiträume, der Stern und alles schon Geplante bleiben erhalten. Erneutes Reservieren ist jederzeit möglich.
- **Einladungen:** Ab *Reserviert* weist die Oberfläche darauf hin, dass Mitreisende eingeladen werden können.
  Die Rechte dafür ändern sich nicht (einladen darf weiterhin, wer die Reise bearbeiten darf).

**Frontend:** „Zeitraum reservieren“ öffnet ein Auswahlfenster mit den gesammelten Zeiträumen (der bevorzugte
ist vorgewählt, inklusive Tagesanzahl). Steht der Stern bei einem anderen Zeitraum, fragt die Oberfläche nach,
ob die Reservierung dorthin verschoben werden soll. Bei *Festgelegt* und *Reservierung verschieben* ist die
Bestätigung kein roter Alarm mehr – nur noch wirklich folgenreiche Schritte (löschen, aufheben, buchen,
archivieren) erscheinen in Rot. Rot beschriftete Knöpfe erfüllen jetzt auch im hellen Modus den Kontrast ≥ 4,5:1 (WCAG AA).

**Mock-API:** spiegelt alle Regeln für Entwicklung und Tests (`src/mock/mockApi.ts`).
