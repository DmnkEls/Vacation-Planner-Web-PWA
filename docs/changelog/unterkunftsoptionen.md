# Unterkunfts-Optionen sammeln und vergleichen (#19)

Eine Reise sammelt jetzt **Unterkunfts-Optionen**: alles, was bei der Suche auf dem Tisch landet – Hotel,
Ferienwohnung, Hütte – mit Preis, Stornierfrist und Link zum Angebot. Alle Mitreisenden sehen dieselbe
Vergleichstabelle in der Reiserwährung; eine Option wird zum Favoriten, eine andere verworfen, und die, die es
am Ende ist, wird **gebucht**.

- **Sammeln:** `POST /api/v1/trips/{tripId}/accommodation-options` mit Name (Pflicht), Ort, Link zum Angebot,
  Preis (gesamt oder je Nacht), Nächten, Währung und – nur bei Fremdwährung – dem selbst erfassten Kurs,
  kostenlos stornierbar bis, Stornierbedingungen, Verpflegung und Notizen. `GET` lesen alle Teilnehmer,
  schreiben dürfen OWNER und EDITOR. Höchstens 50 Optionen je Reise (409). Eine Option einer anderen Reise gilt
  als nicht vorhanden (404).
- **Vergleichen in Reiserwährung:** Die Antwort trägt Preis je Nacht, Gesamtpreis und beide in Reiserwährung
  (`pricePerNight`, `priceTotal`, `…InTripCurrency`). Fremdwährung braucht einen erfassten Kurs – es wird kein
  Kurs nachgeladen (ADR-0015); fehlt er, kommt 422 („Für einen Preis in NOK fehlt der Kurs: 1 NOK = ? EUR.“).
  Für einen Preis in Reiserwährung ist der Kurs immer 1, ein abweichender Kurs wird abgelehnt.
- **Ändern und löschen:** `PUT …/accommodation-options/{optionId}` ersetzt die Details und behält Status und
  Anlagedatum; `DELETE` entfernt die Option für alle (204).
- **Status je Option:** im Blick, Favorit, verworfen, gebucht –
  `POST …/accommodation-options/{optionId}/status` mit `{ "status": "BOOKED" }`; jeder Wechsel ist erlaubt.
- **Gebucht ist Teil der Reise:** Eine gebuchte Option zählt als Unterkunft der Reise, die sich damit auf
  *Gebucht* stellen lässt (Port `TripBookingItems`, der dafür von `trips` nach `common` gezogen ist). Gebuchte
  Optionen lassen sich erst nach einem Statuswechsel löschen (sonst 409) – nach einer Stornierung etwa auf
  „verworfen“.
- **Fehlermeldungen bei ungültigen Eingaben:** Antworten mit 400 nennen jetzt die Meldungen der betroffenen
  Felder („Der Breitengrad muss zwischen -90 und 90 liegen.“) statt pauschal „Invalid request content.“ – für
  alle Endpunkte, nicht nur die neuen.

**Frontend:** Der neue Tab *Unterkunft* zeigt pro Reise eine Karte (Anzahl Optionen, Favoriten, günstigster
Gesamtpreis) und die Vergleichstabelle *Unterkunft · Je Nacht · Gesamt*, sortierbar nach Gesamtpreis, Preis je
Nacht, Stornierfrist oder Name – verworfene Optionen stehen zum Nachlesen zuletzt. *Option hinzufügen* und
*Bearbeiten* öffnen ein Formular mit Ortssuche (Koordinaten für #20), Preis je Nacht oder gesamt (die jeweils
andere Größe wird sofort mitgerechnet) und Kurs nur bei Fremdwährung. Im Detail stehen Link zum Angebot,
Preisrechnung, Status und Löschen; *Gebucht* und das Aufheben einer Buchung fragen kurz nach. Der neue Tab ist
die fünfte Stelle in der Reise-Navigation und passt bis 360 px Breite ohne Scrollen; axe meldet im hellen und
dunklen Modus keine Verstöße gegen WCAG 2.1 AA.

**Mock-API:** spiegelt alle Regeln für Entwicklung und Tests (`src/mock/mockApi.ts`); die Preisrechnung im
Frontend (`src/lib/accommodation.ts`) rechnet mit denselben Zahlen wie die Integrationstests.

## Nachtrag: Vergleichstabelle auf sehr schmalen Screens

Die Tabelle war auf 360 px mit einer fremdwährigen Option (z. B. „erfasst 8.900,00 NOK“) 8 px breiter als die
Karte und auf 320 px noch weiter – die Karte schnitt rechts ab. Jetzt liegt sie in einem Scroll-Rahmen
(`.cmp-scroll`): Unter 380 px rücken die Zellen enger, sodass sie bis 360 px ohne Scrollen passt; auf noch
schmaleren Screens scrollt die Tabelle seitlich in der Karte, statt Inhalt zu verlieren. Der Rahmen ist mit der
Tastatur erreichbar (`tabindex="0"`, `role="region"`, „Vergleichstabelle“) und zeigt einen Fokusring.
`scripts/a11y.mjs` prüft jetzt bei 320 und 360 px, dass keine Karte, Gruppe und kein Dialog breiter ist als ihr
Inhalt, und lässt axe in denselben Breiten laufen.
