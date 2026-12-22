# Flugstatus (#159)

Flüge mit Flugnummer zeigen Verspätung, Ausfall und Umleitung – in der Streckenliste und im Detail, mit eingetragener
und aktueller Zeit nebeneinander. Bei einer Änderung kommt eine Benachrichtigung samt Push aufs Gerät.

- **Quelle:** OAG Flight Info API, kostenloser Tarif (1000 Abfragen im Monat, keine Kreditkarte). Der Schlüssel steht
  nur in der Umgebung (`OAG_API_KEY` als Portainer-Variable → `APP_FLIGHTS_OAG_KEY`). Ohne Schlüssel fragt die App nichts ab.
- **Abfragetakt:** über 12 h vor Abflug alle 6 h, 3–12 h alle 2 h, darunter alle 30 min, in der Luft alle 60 min; Ende
  2 h nach Ankunft, bei Landung oder Ausfall. Der Anbieter kennt Flüge ab etwa 48 h vor Abflug.
- **Obergrenze:** `app.flights.monthly-limit` (Standard 800) je Kalendermonat, atomar in `integrations.flight_quota`
  gezählt; bei HTTP 429 pausiert die Abfrage 30 min.
- **Meldung ausgelöst:** Abflug ≥ 15 min verschoben, Ankunft ≥ 30 min verschoben, Ausfall, Umleitung, „wieder planmäßig“.
  Wird eine Verspätung ab 15 min erst nach dem Abflug bekannt und war noch nichts gemeldet, kommt sie einmal.
  Jede Änderung meldet das Ereignis `FlightStatusChanged` einmal (Outbox → Benachrichtigung `FLIGHT_STATUS` → Push,
  Link `/trips/{id}/routes`).
- **API:** `GET /api/v1/trips/{tripId}/flight-status` (alle Teilnehmer). Die Zeiten der Strecke selbst bleiben unverändert.
- **Offen:** Wortlaut der Ausfall-/Umleitungs-Status des Anbieters ist nicht an echten Fällen geprüft.
