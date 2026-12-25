# KI-Ergebnisse: Das Modell liest, feste Regeln belegen

Getestet mit echten und erfundenen Belegen, mit Reisen und Restaurant-Websites, verbessert und noch einmal getestet
([ADR-0029](../adr/0029-modell-liest-regeln-belegen.md)).

- **Buchungen einlesen:** Das Sprachmodell liest den Beleg jetzt selbst. Danach muss jeder Wert im Text stehen, sonst
  bleibt das Feld leer und fällt beim Prüfen auf.
  - Von 33 Buchungen aus 10 echten und 16 erfundenen Belegen stimmen 32 in allen Feldern (vorher 7), bei 21 Buchungen aus
    neuen, erfundenen Belegen auf Anhieb 17 (vorher 6).
  - Mails, HTML-Dateien, Fotos und Scans werden besser zu Text. Flugzeilen liest zusätzlich ein Leser ohne Modell.
  - Touren, Eintritte und Kurse erkennt die App auch auf kurzen Bildschirmfotos und neben Flug oder Hotel: Fehlt etwas,
    fragt sie ein zweites Mal nur nach der Aktivität. In 26 neuen, erfundenen Belegen fand sie auf Anhieb 23 von 27
    Aktivitäten, nach den Korrekturen 26. Eine Bootstour ist keine Fähre mehr, und die Uhr des Handys zählt nicht als
    Beginn.
  - Werbung und Rechnungen ohne Reise ergeben keine Buchung mehr.
- **Speisekarten:**
  - Name, Beschreibung und Preis gehören jetzt zusammen, auch in PDFs mit Spalten, bei umbrochenen Namen und auf Karten
    ohne Währungszeichen. Mehr Karten in weiteren Sprachen werden erkannt.
  - Preise pro Kilo, 100 g, Glas oder Person nennen die Einheit und zählen nicht beim typischen Preis, wenn sie nach
    Gewicht gehen.
  - Ein Küchenwörterbuch mit über 1.500 Begriffen in sieben Sprachen prüft jede Übersetzung. Häufige Namen übersetzt es
    ohne Modell („Garnalen in kerrie saus“ → „Garnelen in Currysoße“), japanische setzt es selbst zusammen
    („くじら汁“ → „Suppe mit Walfleisch“).
  - Landesgerichte bekommen eine kurze Erklärung, z. B. „Prego (kleines Steak, oft im Brötchen)“.
  - „Vegan“, „vegetarisch“, „glutenfrei“, „laktosefrei“, „halal“ und „koscher“ stehen nur da, wenn die Karte es sagt.
  - Was unsicher ist, bleibt im Original stehen oder zeigt nur die sicheren Wörter („Kuchen, Heidelbeeren“).
  - Adressen, die inzwischen jemand anderem gehören (z. B. einem Online-Casino), ergeben keine Karte mehr.
- **Orte und Restaurants:** Die Kurzinfo steht nicht mehr doppelt da, und die Zeile darüber heißt richtig „Restaurant
  mit chinesischer Küche“ und „1 Sprache“.
- **Packliste:** Vorschläge kommen aus einem festen Katalog passend zu Land, Wetter, Dauer und Aktivitäten, das Modell
  ordnet nur die Aktivitäten zu. Das Wetter gilt für den Ort der Unterkunft statt für die Mitte des Reiseziels.
- **Steckbriefe:** Beschreibungen sind wörtlich aus der deutschen Wikipedia. Nur wenn es bloß einen englischen Artikel
  gibt, übersetzt das Modell – dann steht es dabei. Merkmale und Dauer folgen festen Regeln.
- **Verhaltensregeln:** ganze Sätze aus Wikivoyage, das Modell wählt nur die wichtigsten aus.
- **Ortsnamen** in fremder Schrift kommen jetzt sofort und ohne Modell: aus Wikidata, sonst nach festen Tabellen für
  japanische Silben, Griechisch, Kyrillisch, Koreanisch und Georgisch. Sonst bleibt der Originalname.
- **Prüfansicht:** Sie findet jede Angabe im Beleg wieder, auch Preise wie „1.234,50 €“, Zeiten wie „14 Uhr“,
  fremdsprachige Monate und Flughäfen, die nur als Ort dastehen. Der Beleg öffnet gleich beim Flug oder Hotel. Neue
  Hinweise: Termine im Beleg ohne Eintrag, Plätze auf einer Warteliste und Stornos in sieben Sprachen.
- **Fotos** brauchen beim Lesen viel weniger Arbeitsspeicher. Bricht ein Beleg die Auswertung zweimal ab, versucht die
  App es nicht endlos weiter.
- **Ausfälle** des Sprachmodells oder von Wikipedia zählen nicht mehr als „nichts gefunden“, die App versucht es später
  erneut, auch wenn Wikidata nur kurz überlastet ist. Abrufe bei Wikimedia nennen jetzt eine gültige Kennung und
  werden nicht mehr nach zehn Anfragen gesperrt.
- **Mit dem Update** werden gespeicherte Speisekarten, Steckbriefe, Packvorschläge und Regeln verworfen (Migrationen
  V1308 und V1309). Speisekarten entstehen in den nächsten Nächten neu, alles andere beim nächsten Öffnen. Reisen und
  Buchungen bleiben unverändert.
