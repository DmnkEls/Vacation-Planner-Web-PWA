# Web Push für Erinnerungen (#28)

Fällige Fristen kommen jetzt als Push-Nachricht auf die angemeldeten Geräte – auch wenn die Anwendung zu ist. Der
Eintrag im Benachrichtigungskanal der Reise (#22) bleibt die Wahrheit; Push ist ein Zustellweg dazu.

- **Anwendungsschlüssel:** `GET /api/v1/push/key` liefert den öffentlichen VAPID-Schlüssel (base64url), mit dem der
  Browser das Gerät anmeldet. Die Schlüssel werden beim ersten Aufruf erzeugt und in `notifications.push_keys`
  gespeichert (eine Zeile, `V1202`) – sie gehören zum Datenbestand, ein neuer Schlüssel meldet alle Geräte ab.
- **Gerät anmelden:** `PUT /api/v1/push/subscriptions` mit `{ endpoint, keys: { p256dh, auth }, userAgent }`
  (alles base64url, wie der Browser es aus der Subscription liest) – 200 mit Endpunkt, Browser-Kennung (gekürzt
  auf 255 Zeichen), Anmelde- und letztem Erfolgszeitpunkt. Derselbe Endpunkt wird ersetzt, nicht verdoppelt.
  Fehlt oder falsch geformt ist etwas (keine absolute https-URL, Schlüssel nicht base64url oder in der falschen
  Länge), gibt es 422 mit Nutzertext.
- **Geräte:** `GET /api/v1/push/subscriptions` nennt die angemeldeten Geräte des Nutzers. `DELETE
  /api/v1/push/subscriptions` mit `{ endpoint }` meldet eines ab (204); ein Endpunkt, den es nicht (mehr) gibt oder
  der einem anderen Nutzer gehört, gilt als abgemeldet (204). Alles bezieht sich auf den angemeldeten Nutzer –
  Reisen kommen über den Schalter dazu.
- **Schalter je Reise:** `GET`/`PUT /api/v1/trips/{tripId}/notifications/settings` mit `{ "enabled": true | false }`.
  Fehlt die Einstellung, ist Push an. Lesen und ändern dürfen alle Teilnehmer der Reise – Betrachter genauso wie
  Bearbeiter; eine Reise, an der man nicht teilnimmt (oder die es nicht gibt), gilt als nicht gefunden (404).
  `enabled` fehlt → 422.
- **Testnachricht:** `POST /api/v1/push/test` schickt an alle Geräte des Nutzers (Haltbarkeit 60 Sekunden) und
  liefert `{ sent, failed }`.
- **Zustellung:** `DeadlineReminderHandler` legt den Eintrag an und reicht ihn an `PushDispatcher`, der ihn nach dem
  Commit außerhalb des Event-Relays auf einer virtuellen Thread-Aufgabe zustellt (ADR-0024): je Teilnehmer der Reise
  mit eingeschaltetem Schalter an alle seine Geräte. Die Nachricht ist nach RFC 8291 verschlüsselt
  (`aes128gcm`, ECDH P-256, HKDF, AES-128-GCM) und nach RFC 8292 signiert (VAPID, ES256-JWT); als Inhalt kommt
  Titel, Text, Kennung und Ziel der Reise mit. Haltbarkeit beim Push-Dienst: 24 Stunden (`ttl-seconds`).
  `push_deliveries` merkt je Eintrag und Endpunkt genau einen Versuch (Status `SENT`/`FAILED`/`GONE`, HTTP-Code,
  Kurztext) – ein wiederholtes Event sendet nicht doppelt. Ein Fehler eines Geräts betrifft nur dieses Gerät; nach
  404 oder 410 wird die Anmeldung entfernt. Fehlt der Schalter oder das Gerät, bleibt es beim Eintrag im Kanal.
- **Konfiguration:** `app.notifications.push.subject` (`APP_PUSH_SUBJECT`, Kontaktangabe im VAPID-JWT, Standard
  die Projekt-URL), `ttl-seconds` (86400) und `allow-insecure-endpoints` (false; nur der Integrationstest setzt
  das, um gegen einen lokalen Stub zu senden).
- **Löschen einer Reise:** Der Schalter je Reise verschwindet mit ihr.

**Frontend:** Der Bereich *Fristen* einer Reise hat unter der Erinnerung einen neuen Abschnitt *Push-Benachrichtigung*
(`PushSettings.vue`): *Dieses Gerät anmelden* bzw. *Dieses Gerät abmelden*, der Schalter *Push für diese Reise*
(„an/aus“, für Betrachter genauso), *Testnachricht senden* und die Liste der weiteren angemeldeten Geräte mit
*einzeln abmelden*. Ohne Support oder ohne HTTPS (z. B. im LAN) steht statt der Schalter ein Hinweis, was fehlt; eine
blockierte Berechtigung verweist auf die Seiten- und Browser-Einstellungen. `lib/push.ts` kümmert sich um Service Worker, Anmeldung am Push-Dienst und das Lesen der Schlüssel; der
Push-Teil des Service Workers ist `public/sw-push.js` (Anzeige der Mitteilung, Klick öffnet die Reise) und wird vom
erzeugten `sw.js` per `importScripts` geladen. Der Info-Kreis „Push-Benachrichtigung“ (#51) erklärt den Abschnitt.
Im Mock-Modus (`VITE_AUTH_MODE=mock`) antwortet der Mock mit festen Geräten und der Testnachricht.

**Architektur:** ADR-0024. Neues Schema: `notifications.push_subscriptions`, `push_deliveries`, `push_settings`,
`push_keys` (V1202). Keine neue Abhängigkeit – Verschlüsselung, Signatur und Schlüssel sind mit Bordmitteln
umgesetzt (`infrastructure/push`).

**Tests:** Backend `VapidSignerTest`, `WebPushEncryptorTest` (u. a. HKDF-Testvektor aus RFC 5869 und Entschlüsseln
mit den Schlüsseln der Gegenseite), `PushServiceTest` (14 Fälle, u. a. Schalter je Person, Betrachter, genau einmal,
ein Gerät hält die anderen nicht auf), `PushFlowLocalIT` (4 Abläufe gegen einen lokalen Push-Stub: anmelden/listen/
abmelden, ungültige Anmeldung, fällige Erinnerung kommt entschlüsselt auf dem Gerät an – mit Gegenprobe der
Verschlüsselung –, Testnachricht mit kurzer Haltbarkeit). Frontend `lib/push.test.ts`,
`components/PushSettings.test.ts`, `lib/swPush.test.ts` (Service-Worker-Skript gegen nachgebaute Ereignisse),
Mock-Tests in `mockApi.test.ts`, a11y-Seite `/trips/{id}/deadlines` mit geöffnetem Push-Info-Kreis.
