-- #71: Die Zahlungsbedingung an der Reise ist seit V1002 in den Kostenpositionen (budget.cost_items)
-- abgebildet; kein Modul liest oder schreibt die fünf Spalten an trips.trips noch. Dieser Schritt entfernt
-- sie und damit den letzten Weg, wieder Daten dort abzulegen.
--
-- Nummer 1004 im budget-Block statt 107 im trips-Block: Auf einer frischen Datenbank läuft Flyway in der
-- Reihenfolge der Versionsnummern – V107 läge vor V1002, das die Spalten noch braucht. Als 1004 läuft die
-- Abwahl überall nach der Übernahme: frisch (1002 → 1004), auf einem älteren Stand mit bereits ausgeführter
-- V1002 (out-of-order ist aktiv) und dort, wo V1002 noch aussteht (1002 → 1004 in einem Zug).
-- V1002 selbst bleibt unverändert – eine angepasste Datei würde auf bestehenden Datenbanken am Checksumme
-- scheitern. Dort, wo die Übernahme schon gelaufen ist, findet V1004 nichts mehr, was zu übernehmen wäre.
ALTER TABLE trips.trips
    DROP COLUMN IF EXISTS deposit_amount,
    DROP COLUMN IF EXISTS deposit_percent,
    DROP COLUMN IF EXISTS deposit_due_date,
    DROP COLUMN IF EXISTS balance_amount,
    DROP COLUMN IF EXISTS balance_due_date;
