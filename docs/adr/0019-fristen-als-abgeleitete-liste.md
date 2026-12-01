# 0019. Fristen als abgeleitete Liste über einen gemeinsamen Port

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Die Fristenliste (#22) zeigt alles, was bis zu einem Tag erledigt sein muss: An- und Restzahlung, Ende der
kostenlosen Stornierung, Check-in, Boarding. Die Termine entstehen in drei Fachmodulen (`budget`, `accommodation`,
`itinerary`) und ändern sich dort laufend – eine Zahlung wird bezahlt, eine gebuchte Unterkunft bekommt neue
Daten, eine Strecke wird verschoben. Die Architekturregel verbietet den Modulen, sich gegenseitig zu kennen.
Gespeichert werden muss nur, was der Nutzer dazu beiträgt: das Häkchen, die Erinnerungs-Abstände und welche
Erinnerung schon ausgelöst wurde.

## Entscheidung

1. **Fristen werden abgeleitet, nicht gespeichert.** Jedes Fachmodul mit Terminen implementiert den Port
   `TripDeadlines` (in `common`) und liefert seine Termine als `TripDeadline` (Art, fachliche Id, Titel, Datum,
   Betrag in Reiserwährung, Erledigt-Datum). Das Modul `deadlines` fragt bei jedem Lesen alle Implementierungen
   ab und rechnet den Stand für heute aus (offen / erledigt / verpasst). Eine Änderung an der Quelle ist sofort
   die Änderung der Frist – ohne Synchronisation.
2. **Identität einer Frist** ist das Tripel `(tripId, kind, referenceId)` mit der fachlichen Id des Objekts
   (Zahlungs-Id, Options-Id der Unterkunft, Strecken-Id) – wie in ADR-0018 ein loser Bezug ohne Fremdschlüssel.
3. **Gespeichert wird nur der Nutzerzustand** (Schema `deadlines`): Häkchen je Frist, Erinnerungs-Abstände je
   Reise (Standard 7 und 2 Tage vorher, einstellbar), Buchhaltung der ausgelösten Erinnerungen.
4. **Erledigt hat zwei Quellen.** Was das Fachmodul selbst erledigt (eine bezahlte Zahlung), gilt als erledigt
   und kann in der Fristenliste nicht zurückgenommen werden (422); das Häkchen gibt es nur für Termine, die
   das Fachmodul nicht selbst abschließt.
5. **Erinnerungen** rechnet ein täglicher Lauf aus (eine Abfrage aller Reisen statt einer Tabelle mit
   Zuständen). Erinnerungen für fällige Abstände werden über die Outbox als `DeadlineReminderDue` genau einmal
   ausgelöst (Buchhaltung in derselben Transaktion); das Modul `notifications` wandelt sie in einen Eintrag.
6. **Die Übersicht über alle Reisen bündelt der Server** je Reise (Reisen ohne Fristen fehlen) und sortiert nach
   der frühesten offenen Frist; gelesen werden nur die eigenen Reisen.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| A (gewählt): Ableitung über Port, nur Nutzerzustand speichern | Eine Quelle der Wahrheit, keine Synchronisation, keine veralteten Fristen; Fachmodule bleiben entkoppelt | Jedes Lesen fragt alle Module ab; die Erinnerung braucht einen Lauf über alle Reisen – bei privaten Reiselängen (einige Dutzend Reisen) irrelevant |
| B: Fristen als eigene Entität, per Events synchronisiert | Direkte Abfrage, Indizes | Zweite Kopie der Wahrheit: verpasste Events, Duplikate, Löschungen müssen nachgezogen werden; jede Regel muss zweimal leben |
| C: Im Frontend aus den Fach-Endpunkten zusammensetzen | Kein neues Modul | Drei bis vier Requests je Ansicht, Sortierung und Status je Client; keine serverseitige Erinnerung möglich |
| D: Fremdschlüssel der Fristen auf die Fachobjekte | Datenbank garantiert Konsistenz | Verletzt die Modulgrenze; Fristen ohne Fachobjekt nicht abbildbar |

## Konsequenzen

- **Positiv:** Ändert sich eine Zahlung, Unterkunft oder Strecke, ändert sich die Frist ohne weiteren Schritt;
  `deadlines` importiert kein Fachmodul; die Erinnerung ist exactly-once auch bei Absturz.
- **Negativ / Risiken:** Ein Fachobjekt, das gelöscht wird, verliert sein Häkchen mit (die Id existiert nicht
  mehr) – gewollt. Die Liste zeigt nur Termine der Module, die den Port implementieren; neue Quellen müssen
  den Port umsetzen.
- **Folgen:** Migration-Serie V11xx; `ArchitectureRulesTest` prüft, dass `deadlines` nur `common` kennt;
  Web-Push-Zustellung folgt mit #28; IT-Abdeckung durch `DeadlinesFlowLocalIT`.

## Referenzen

- Issue #22, Epic #14
- ADR-0018 (lose Bezüge), ADR-0009 (Outbox), ADR-0014 (Events prozessintern)
- `apps/backend/modules/deadlines/README.md`, `docs/changelog/fristen.md`
