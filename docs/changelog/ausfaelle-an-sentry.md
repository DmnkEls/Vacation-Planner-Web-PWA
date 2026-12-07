# Wiederholte Ausfälle externer Dienste an Sentry

- Einzelne Fehler bei Overpass, Open-Meteo, Wikimedia oder dem Sprachmodell bleiben Warnungen im Log.
- Scheitern drei Aufrufe eines Dienstes hintereinander, schreibt das Backend einen Fehler (`[outage] … nicht
  erreichbar`) – der landet in Sentry. Bei anhaltendem Ausfall höchstens einmal pro Stunde; nach dem nächsten Erfolg
  steht „wieder erreichbar“ im Log.
