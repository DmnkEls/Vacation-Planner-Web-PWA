# KI-Ergebnisse: Speisekarten, Buchungen, Packliste

- **Speisekarten:** Steht der Preis auf der Webseite in einem eigenen Kasten, gehört jetzt der Name des Gerichts dazu.
  Bisher sah das Sprachmodell nur „6,95 €“ und erfand ein Gericht. Preise ohne Namen bekommt es nicht mehr.
- **Gespeicherte Speisekarten** werden mit dem Update verworfen und in den nächsten Nächten neu gelesen (Migration V1308).
- **Buchungen einlesen:**
  - Mehrere Beträge in einer Zeile werden alle gelesen. Ein als Gesamtpreis beschrifteter Betrag gilt immer.
  - Uhrzeiten wie „14h30“ und „15 Uhr“, Monate auf Französisch, Spanisch, Italienisch und Portugiesisch.
  - Nummern wie „Commande n° …“, „Localizador“, „Codice di prenotazione“ und Nummern mit Punkten.
  - Eine Fahrt mit Zugnummer ist immer eine Zugfahrt; eine fehlende Zugnummer wird aus dem Text ergänzt.
- **Packliste:** nur noch Gegenstände, kurze Gründe, keine mitten im Wort abgeschnittenen Sätze.
- **Steckbriefe:** Die Rubrik der App („Tempel, Kirche, Schrein“) landet nicht mehr als Bezeichnung im Text.
