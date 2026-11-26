# 0012. Kostenaufteilung centgenau

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Aufteilung mit Gleitkomma verlor Cent-Beträge.

## Entscheidung

BalanceCalculator rechnet in Cent, Rest wird deterministisch verteilt; Beteiligte liegen in expenses.expense_participants; Settlements minimieren Transfers.

## Konsequenzen

Summen stimmen immer; Migration V502 überführt CSV-Daten.
