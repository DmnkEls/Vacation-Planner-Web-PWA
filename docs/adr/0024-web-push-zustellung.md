# 0024. Web Push: Zustellung außerhalb des Event-Relays, genau einmal je Eintrag und Gerät, Schlüssel im Datenbestand

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #28 will Erinnerungen an Fristen (#22) als Push-Nachricht auf das Handy und den Laptop bringen, auch wenn die
Anwendung gerade nicht offen ist. Der Eintrag selbst steht seit #22 im Benachrichtigungskanal der Reise; zu klären
war, wie er an die Geräte kommt:

- Web Push (RFC 8030) braucht je Gerät eine **Anmeldung** (Endpunkt des Push-Dienstes im Browser, zwei Schlüssel) und
  einen **Anwendungsschlüssel** (VAPID, RFC 8292), mit dem der Server sich gegenüber Mozilla, Google und Apple
  ausweist. Der Nachrichteninhalt ist dabei **verschlüsselt** (RFC 8291) – der Push-Dienst sieht nur, *dass* etwas
  zugestellt wird, nicht *was*.
- Senden geschieht im Netz und dauert oder scheitert: Ein Gerät ist offline (der Dienst hält die Nachricht vor),
  der Browser hat die Anmeldung vergessen (Endpunkt antwortet 404/410), ein Dienst ist nicht erreichbar.
- Das Event-Relays liefert die Outbox-Events **nacheinander** zu (ADR-0014). Ein Senden innerhalb dieses Laufs
  würde jeden langsamen Push-Dienst zu einem Stopp für alle anderen Events machen.
- Die Erinnerung ist eine Nachricht an **Personen**, die Einstellung „Push für diese Reise" eine je **Reise** –
  Betrachter dürfen keine Fristen ändern, wollen aber trotzdem erinnert werden.

## Entscheidung

1. **Das Senden läuft außerhalb des Event-Relays.** `DeadlineReminderHandler` legt den Eintrag an und reicht ihn an
   `PushDispatcher`; der stellt ihn nach dem Commit auf einer virtuellen Thread-Aufgabe zu. Fehler beim Senden
   werden protokolliert, nicht geworfen: Das Event gilt als verarbeitet, der Eintrag steht im Kanal der Reise.
   Der Executor endet mit der Anwendung (`@PreDestroy`).
2. **Genau einmal je Eintrag und Gerät.** `push_deliveries` hat den Schlüssel (Eintrag, Endpunkt) und merkt jeden
   Versuch mit Status, HTTP-Code und Kurztext. Ein wiederholtes Event (Outbox-Relay nach Absturz) sendet nicht
   doppelt. Der Fehler eines Geräts bleibt bei diesem Gerät – die anderen Geräte derselben und anderer Personen
   bekommen ihre Nachricht; ein Endpunkt, der 404 oder 410 antwortet, wird abgemeldet, und zwar so, dass zwei
   Läufe, die dasselbe verschwundene Gerät abmelden, sich nicht beißen (Löschen direkt in der Tabelle).
3. **Anwendungsschlüssel gehören zum Datenbestand.** Sie werden beim ersten Zugriff erzeugen und in
   `notifications.push_keys` gespeichert (genau eine Zeile; starten zwei Instanzen gleichzeitig, gewinnt eine, die
   andere liest die gespeicherten Schlüssel). Nicht aus der Konfiguration, weil ein Wechsel der Schlüssel alle
   Anmeldungen ungültig macht – ein frischer Schlüssel aus einer Umgebungsvariable würde bei jedem Neustart ohne
   Backup alle Geräte stillschweigend abmelden. Das Backup der Datenbank schließt die Schlüssel ein.
4. **Verschlüsselung und Signatur mit Bordmitteln.** `WebPushEncryptor` (ECDH P-256, HKDF, AES-128-GCM,
   `aes128gcm`), `VapidSigner` (ES256-JWT) und `EcKeys` setzen RFC 8291/8292 direkt um; das Modul bekommt keine
   weitere Abhängigkeit. Endpunkte müssen `https` sein und dürfen nicht auf lokale Ziele zeigen – nur Tests
   (`app.notifications.push.allow-insecure-endpoints=true`, im Integrationstest) dürfen das.
5. **Ein Schalter je Reise und Person.** `push_settings` (Reise, Nutzer) speichert nur *aus*; fehlt die Zeile,
   ist Push an. Lesen und ändern dürfen alle Teilnehmer der Reise (Betrachter eingeschlossen), fremde Reisen
   gelten als nicht gefunden. Geräte, Schlüssel und Testnachricht hängen allein am angemeldeten Nutzer
   (`/api/v1/push/…`), nicht an einer Reise.
6. **Der Push-Teil des Service Workers ist ein eigenes, statisches Skript.** vite-plugin-pwa erzeugt weiter
   `sw.js` (Offline-Ablage); `importScripts('/sw-push.js')` hängt `public/sw-push.js` an, das `push`-Ereignis
   (Mitteilung mit Titel, Text und Ziel) und den Klick darauf (offenes Fenster zur Reise bringen, sonst neues)
   behandelt. So bleibt die erzeugte Offline-Konfiguration unangetastet, und der Push-Teil ist ohne Build
   lesbar und testbar.
7. **Haltbarkeit und Test.** Nachrichten hält der Push-Dienst bis zu 24 Stunden vor
   (`app.notifications.push.ttl-seconds`), die Testnachricht nur 60 Sekunden. `POST /api/v1/push/test` schickt an
   alle angemeldeten Geräte des Nutzers und nennt die Zahl der erfolgreichen und gescheiterten Versuche.

## Alternativen

- **Senden im Event-Relay (synchron im Handler).** Einfachster Code, aber ein nicht antwortender Push-Dienst
  blockiert die Zustellung aller folgenden Events – Kosten, Aktivitäten, alles. Da die Erinnerung ohnehin nicht
  zeitkritisch ist (täglicher Lauf), ist „später, außerhalb" die richtige Reihenfolge.
- **Anwendungsschlüssel aus der Konfiguration.** Üblich bei statischen Setups, verlangt aber, dass jede
  Umgebung den Schlüssel konsistent pflegt und Back-ups ihn einschließen; vergisst man ihn, melden sich alle
  Geräte neu an – ohne dass es jemand merkt. Im Datenbestand ist er dort, wo die Anmeldungen sind.
- **Bibliothek für Web Push.** Hätte Verschlüsselung und Signatur geliefert, aber einen Fremdcode-Pfad mit
  eigenem Update-Takt für rund 570 Zeilen Standard. Die RFCs sind präzise, die Testfälle (HKDF-Testvektor aus
  RFC 5869, Entschlüsseln mit den Schlüsseln der Gegenseite, Aufbau des Signatur-Kopfs) liegen bei.
- **`injectManifest` mit eigenem Service Worker.** Ein eigener Worker würde Push und Offline in einer Datei
  halten; vite-plugin-pwa verlangt dann einen Quell-Worker, den man selbst mit Workbox baut. `importScripts`
  erreicht dasselbe, ohne die erzeugte Offline-Ablage anzufassen.

## Folgen

- Der Benachrichtigungskanal der Reise bleibt die Wahrheit: Push ist ein Zustellweg, kein eigener Eintrag.
  In-App-Anzeige und E-Mail bauen auf demselben Eintrag auf.
- Der Server kennt von jedem Gerät nur den Endpunkt des Push-Dienstes, die beiden Schlüssel und eine
  gekürzte Browser-Kennung – kein Gerätename, kein Standort.
- Die Zustellung ist **nicht garantiert** (Gerät lange offline, Dienst verworfen): Die Fristenliste bleibt
  die verlässliche Ansicht; die Testnachricht zeigt, ob ein Gerät erreichbar ist.
- Wiederholte Events erzeugen keinen doppelten Push, sehr wohl aber ggf. einen zweiten Eintrag im Kanal, wenn
  die Inbox das Event nicht erkennt – das ist Bestand von #22 (eventId eindeutig).
- Dokumentation: `docs/changelog/web-push.md`, Modul-README `notifications`.
