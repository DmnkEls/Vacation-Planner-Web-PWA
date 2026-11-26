# 0011. Fehlerformat ProblemDetail

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Fehler waren uneinheitlich.

## Entscheidung

Zentraler GlobalExceptionHandler mit RFC 9457 ProblemDetail: 404/403/401, 422 bei Domänenverletzung, 409 bei Zustands- und Datenkonflikten. Optimistisches Locking (@Version) folgt später.

## Konsequenzen

Einheitliches Format für das Frontend.
