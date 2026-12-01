# 0025. Urlaubstage: Kontingent je Person und Jahr, Verplantes aus Reisen abgeleitet, Blöcke als reine Berechnung über einen Tageskalender

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #33 will die Frage beantworten: *Wie viele Urlaubstage habe ich noch – und wann nehme ich sie am besten?*
Dazu gehören ein Kontingent je Person und Jahr, eine Arbeitswoche (Teilzeit, freie Wochentage), die Feiertage der
Region, ein Blick darauf, was schon verplant ist, und Vorschläge für zusammenhängende Blöcke, die Wochenenden,
Feiertage und Brückentage ausnutzen. Zusätzlich soll jede Reise zeigen, was ihre möglichen Zeiträume (#17) an
Urlaubstagen kosten – damit man beim Festlegen (#18) das sparsamste Fenster wählt.

Zu klären war:

- **Woher kommt „verplant"?** Reisen mit festem Zeitraum stehen im Modul `trips`. Eine zweite Buchung derselben Tage
  im Urlaubstage-Modul würde auseinanderlaufen, sobald eine Reise verschoben oder gelöscht wird.
- **Was ist tatsächlich Nutzerzustand?** Nur das Kontingent mit Arbeitswoche und Region sowie Tage, die *nicht* über
  eine Reise entstehen: ein Urlaubstag ohne Reise, ein Sperrtag (Betriebsschluss, Projektabschluss), an dem kein
  Vorschlag liegen darf.
- **Wessen Einstellungen gelten bei einer Reise?** Reisen sind geteilt; das Kontingent und die eigenen Einträge
  einer Person sind privat.
- **Wie empfiehlt man?** Ausgangspunkt ist ein Kalender über den Horizont, in dem jeder Tag weiß, ob er Arbeitstag,
  Feiertag, Wochenende, verplant oder gesperrt ist. Daraus lassen sich Blöcke vollständig aufzählen.

## Entscheidung

1. **Eigenes Modul `leave` (Schema `leave`, Serie V14xx) mit zwei Tabellen.** `leave_settings` (Nutzer, Jahr →
   Urlaubstage, Arbeitstage als ISO-Wochentage 1–7, Feiertagsregion) und `leave_entries` (Nutzer, Tag → `LEAVE` oder
   `BLOCKED`, Hinweis bis 500 Zeichen; ein Tag je Person höchstens einmal). Fehlt die Einstellung, gilt der Standard
   (30 Urlaubstage, Montag bis Freitag, nur bundesweite Feiertage) und die Antwort trägt einen Hinweis, damit die
   Oberfläche zur Einstellung führt.
2. **Verplant wird abgeleitet, nicht gespeichert.** `LeaveService` fragt den common-Port `TripFacts` um zwei
   Methoden: `fixedTripsOf(userId)` liefert alle Reisen mit festem Zeitraum, sofern ihr Status nicht `IDEA` ist
   (reserviert, festgelegt, gebucht, archiviert); diese Tage gelten als genommen. `outlineOf(tripId)` liefert Titel,
   festen Zeitraum und mögliche Zeiträume einer einzelnen Reise. Verschiebt oder löscht man die Reise, stimmt das
   Kontingent sofort wieder – ohne Event, ohne Doppelhaltung.
3. **Urlaubskosten einer Reise werden mit den Einstellungen des Betrachters gerechnet.** `GET /api/v1/leave/trips/{id}`
   braucht nur das Leserecht auf die Reise (sonst 404) und nennt je möglichem Zeitraum die Urlaubstage, den
   günstigsten und – bei festem Zeitraum – dessen Kosten. Kontingent, eigene Einträge und Rest der anderen
   Teilnehmer bleiben unsichtbar; ihre Zahlen wären ohnehin nicht vergleichbar (andere Region, andere Arbeitswoche).
4. **Feiertage kommen aus `integrations`.** `HolidayService` lädt die Feiertage eines Zeitraums über Jollyday
   (Bundesländer nach ISO-3166-2-Kurzcode, leer = nur bundesweite) und meldet, ob Daten verfügbar waren. Ohne
   Daten (kein Netz im Offline-Fall des Tests) rechnet die Empfehlung ohne Feiertage weiter und sagt das in einem
   Hinweis.
5. **Die Empfehlung ist eine reine Berechnung ohne Spring und Persistenz.** `DayCalendar` baut aus Horizont,
   Arbeitswoche, Feiertagen, Sperrtagen und verplanten Tagen einen Vektor je Tag; `LeaveBlockRecommender` arbeitet
   nur noch darauf:
   - *Rangliste* (ein Block, bis zu 8 Alternativen): alle zusammenhängenden Blöcke bis zur gewünschten Zahl an
     Urlaubstagen, geordnet nach den meisten freien Tagen, dann den wenigsten Urlaubstagen, dann den meisten
     genutzten Feiertagen, dann dem frühesten Beginn; Alternativen überlappen nicht.
   - *Aufteilung* (2 bis 4 Blöcke): eine dynamische Programmierung über (Blockzahl, Kalenderende, verbrauchte
     Urlaubstage) maximiert die freien Tage und bei Gleichstand die Ersparnis – der Gewinn je Block ist
     `freie Tage · 4096 − Urlaubstage`, damit die Ordnung der Rangliste erhalten bleibt.
   - Ein Block über den Jahreswechsel zieht Urlaubstage aus beiden Jahren; was ein Jahr noch übrig hat, begrenzt
     die Suche. Sperrtage und verplante Tage beenden einen Block.
   Der Horizont reicht für ein künftiges Jahr vom 1. Januar, im laufenden Jahr ab heute, jeweils bis zum Ende des
   Folgejahres.
6. **Der Rest folgt den bestehenden Regeln.** Jahreswechsel 2000–2100, Kontingent 0–366, mindestens ein Arbeitstag,
   Blöcke 1 bis 4; ungültige Eingaben geben 422 mit Nutzertext, das Löschen eines Eintrags 204 wie überall.

## Alternativen

- **Urlaubstage als Buchung mit eigener Tabelle, auch für Reisen.** Hätte eine Historie über gelöschte Reisen
  gegeben, aber jede Verschiebung hätte eine Korrektur erfordert – ein Event-Fluss zwischen `trips` und `leave` für
  einen Wert, der aus dem Stand folgt. Die Ableitung ist billiger und kann nicht auseinanderlaufen.
- **Urlaubstage im Reise-Datenmodell (Feld `leaveDays` je Reise).** Verleitet dazu, was die Reise „kostet", von Hand
  zu pflegen; die Kosten hängen aber von Arbeitswoche und Region der Person ab, nicht von der Reise.
- **Empfehlung im Frontend.** Die Feiertage lädt ohnehin das Backend (#17), und die Kosten je Zeitraum brauchen
  denselben Kalender. Zwei Implementierungen derselben Ordnung wären zwei Wahrheiten; das Frontend bekommt sie
  fertig und zeigt sie nur.
- **Bibliothek für Feiertage im Modul selbst.** Jollyday ist schon über `integrations` im Einsatz; ein zweiter
  Zugang von `leave` aus würde die Modulgrenze verwischen. `leave` kennt nur den Port.

## Folgen

- Das Modul `leave` hängt an `common` (Ports, Security) und `integrations` (Feiertage), nicht an `trips`; die
  Architektur-Regeln prüfen das.
- Die Empfehlung ist deterministisch und mit festen Feiertagskalendern testbar (`LeaveBlockRecommenderTest` mit den
  Beispielen aus dem Issue: 5 Urlaubstage um den Jahreswechsel 2027/28 ergeben 9 freie Tage; ein Brückentag am 7. Mai
  verbindet Himmelfahrt mit dem Wochenende).
- Heilige Drei Könige, Fronleichnam, Allerheiligen & Co. sind Regionsfrage: Die Tests nutzen die Feiertage, die
  Jollyday tatsächlich liefert, nicht ein gemischtes Set.
- Urlaubstage bleiben ein Planungswerkzeug: Ein eingetragener Urlaubstag ersetzt keine Abwesenheit im Unternehmen,
  und was der Arbeitgeber anerkennt, ist Verhandlungssache – hier gibt es dafür keine Gewähr.
- Dokumentation: `docs/changelog/urlaubstage.md`, Modul-README `leave`.
