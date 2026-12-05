# Wetter-Schätzung je Tag aus Vorjahren (#130)

- Tage ohne Vorhersage (mehr als rund 16 Tage voraus) zeigen jetzt je Tag eine Schätzung: derselbe Kalendertag der
  letzten drei Jahre, je ±3 Tage – Temperatur gemittelt, häufigste Wetterlage, Regen als „an x % der Tage“.
- Schätzungen sind klar markiert: „Ø“ vor der Temperatur, gestrichelter Rahmen, gedämpftes Symbol, Legende unter
  der Leiste und „Schätzung, keine Vorhersage“ beim gewählten Tag; Screenreader lesen „Schätzung aus Vorjahren“.
- Morgens/mittags/abends (#128) gibt es auch als Schätzung aus den Stundenwerten der Vorjahre.
- Rückt ein Tag ins Vorhersagefenster, ersetzt die Vorhersage die Schätzung automatisch.
- Backend: `GET /api/v1/weather/estimate?lat=&lon=&start=&end=` (höchstens 62 Tage, 1 Tag Cache).
