# Offline-Start, verlässliche Wiederholungen, Abmelden mit Rückfrage (#73, #74, #75)

- **Offline-Start (#73):** Öffnet man die App ohne Netz, startet sie jetzt aus dem Cache, statt auf der
  Anmeldeseite zu landen – Voraussetzung ist, dass man auf dem Gerät schon einmal angemeldet war. Lesen und
  vormerken funktioniert wie gewohnt. Kommt das Netz zurück, zeigt die App „Wieder online – anmelden“; nach der
  Anmeldung wird die Warteschlange gesendet. Auch wenn Keycloak nicht erreichbar ist, startet die App so.
- **Wiederholungen (#74):** Der Server speichert zu jedem `Idempotency-Key` die Antwort (`V204`) und liefert sie
  bei einer Wiederholung erneut (gleicher Status und Body, Header `Idempotent-Replay: true`). Damit ersetzt der
  Client Platzhalter-IDs (`tmp-…`) auch dann, wenn die erste Antwort verloren ging. Läuft die erste Anfrage noch:
  409 + `Retry-After: 2`, die Änderung bleibt in der Warteschlange. Ein Key, der länger als zwei Minuten
  „in Bearbeitung“ hängt (Absturz), wird von der nächsten Wiederholung übernommen. Derselbe Key für eine andere
  Anfrage (anderer Nutzer, Methode oder Pfad): 422. Platzhalter-IDs werden jetzt auch im Body späterer
  Änderungen ersetzt.
- **Abmelden (#75):** Warten noch Änderungen, versucht die App zuerst zu senden. Klappt das nicht, fragt sie nach
  („Noch nicht gesendet … Trotzdem abmelden?“), statt sie still zu löschen.
- **CORS (Dev-Direktzugriff):** `Idempotency-Key` ist als Anfrage-Header erlaubt, `Idempotent-Replay` und
  `Retry-After` sind lesbar.
