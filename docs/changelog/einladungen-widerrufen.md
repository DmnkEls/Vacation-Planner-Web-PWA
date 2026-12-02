# Einladungslinks auflisten und zurückziehen (#79)

- `GET /api/v1/trips/{tripId}/invitations`: noch gültige Links der Reise (Token, Rolle, gültig bis), neueste
  zuerst. Nur der Organisator; Bearbeiter/Betrachter 403, Fremde 404.
- `DELETE /api/v1/trips/{tripId}/invitations/{token}`: zieht einen Link zurück (204, unbekannt 404). Wer ihn danach
  öffnet, bekommt „nicht gefunden“; wer schon beigetreten ist, bleibt dabei.
- Abgelaufene Links werden nachts (03:23) gelöscht.
- Oberfläche „Personen“: Abschnitt „Offene Einladungslinks“ mit „Zurückziehen“ und Rückfrage.
