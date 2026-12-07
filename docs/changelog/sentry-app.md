# Fehlerberichte auch aus der App (ADR-0027)

- Die App meldet Abstürze und Serverfehler (ab HTTP 500, z. B. „502“ während eines Neustarts) an Sentry – im selben
  Projekt wie das Backend, erkennbar am Tag `part=app`. Eigenes Projekt möglich über `FRONTEND_SENTRY_DSN` im Backend.
- Kein neues Build-Argument: Der Schlüssel kommt beim Start vom Backend (`/api/v1/client-config`, ohne Anmeldung).
- Datenschutz: keine IP, keine Kopfzeilen, keine Eingaben oder Konsolentexte; IDs in Pfaden werden ersetzt.
- Das SDK lädt nur, wenn ein Schlüssel gesetzt ist; die Content-Security-Policy erlaubt dafür Sentrys Eingang.
