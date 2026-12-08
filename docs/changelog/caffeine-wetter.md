# Wetter und Klima: Caffeine statt selbstgebauter Maps

Wetter, Tagesvorhersage, Klimawerte und Wetterschätzung nutzen jetzt Caffeine (`com.github.ben-manes.caffeine`, Version aus dem Spring-Boot-BOM) statt je einer eigenen `ConcurrentHashMap`:

- **Feste Obergrenze mit Verdrängung**: statt „bei 500 Einträgen alles leeren“ fliegen die am längsten ungenutzten Einträge raus. Das Klima war vorher gar nicht begrenzt.
- **Ein Laden je Schlüssel**: Fragen mehrere Nutzer (oder das Vorabholen) gleichzeitig dasselbe Ziel ab, ruft nur eine Anfrage Open-Meteo, die anderen warten auf das Ergebnis. Bei Klima und Wetterschätzung sind das mehrere Archivabfragen je Fall.
- Unverändert: Frischezeiten (Wetter 15 min, Tagesvorhersage 15 min, Klima und Schätzung 1 Tag), „Aktualisieren“ und der letzte Stand bei Ausfall (Tagesvorhersage).
- Die Frische prüfen Klima, Schätzung und Tagesvorhersage weiter über die injizierte Uhr, deshalb bleiben die Tests mit Testuhr gültig.
- Nicht umgestellt: Overpass-Treffer (bleiben in der Datenbank, überleben Neustarts), Feiertage (kleiner, dauerhafter Cache).
