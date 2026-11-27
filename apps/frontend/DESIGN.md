# Design System — Vacation Planner

Orientiert an den Apple Human Interface Guidelines: System-Schrift, gruppierte Listen, dezente
Materialien, Systemfarben, Hell/Dunkel automatisch. Alle Tokens und Bausteine liegen in `src/style.css`.

## Farben (Hell / Dunkel)
| Token | Hell | Dunkel | Verwendung |
|---|---|---|---|
| `canvas` | `#f2f2f7` | `#000000` | Seitenhintergrund |
| `surface` | `#ffffff` | `#1c1c1e` | Gruppen/Karten |
| `ink` / `muted` | `#1c1c1e` / `#6e6e73` | `#f5f5f7` / `#98989f` | Text |
| `accent` | `#007aff` | `#0a84ff` | Aktionen, Auswahl |
| `danger` / `success` | `#ff3b30` / `#34c759` | `#ff453a` / `#30d158` | Fehler, Guthaben/Erfolg |

## Typografie
System-Schrift (`-apple-system` → SF auf Apple-Geräten). Large Title 34/700, Zeilen 17, Zusatz 13.
Beträge und Daten mit `.num` (tabellarische Ziffern).

## Bausteine
`.group` + `.row` (gruppierte Liste), `.field` (Eingabe in der Zeile), `.btn-primary|tinted|danger|plain`,
`.chip` (Status-Varianten `chip-reserved` / `chip-accent` / `chip-booked` / `chip-archived`, siehe
`lib/tripStatus.ts`), `.chip-btn` (Filter-Chips), `.progress`, `.seg` (Segmented Control), `Sheet.vue`
(Bottom-Sheet/Dialog), `ConfirmSheet.vue`.

## Regeln
- Bedienelemente mindestens 44 px hoch; Felder haben ein `aria-label` oder ein sichtbares Label.
- Aktionen, die der Nutzer nicht darf, werden nicht angezeigt (Rolle aus `tripDetail`-Store).
- Jede Aktion läuft über `useAction` (Ladezustand, Fehlertext, Doppelklick-Schutz).
- Beträge: `formatMoney(…, trip.currency)`; Eingabe: `parseAmount` (Komma erlaubt). Daten: `formatDate`.
- Destruktives (Löschen, Entfernen) fragt in einem Sheet nach.
- Der Status einer Reise wechselt über das Trip-Menü (Sheet); Schritte zurück und Archivieren fragen nach,
  der Zeitraum einer gebuchten Reise ebenfalls (`lib/tripStatus.ts`).
- Bewegung nur zweckdienlich und bei „Bewegung reduzieren" abgeschaltet.

## Entwickeln ohne Backend
`VITE_AUTH_MODE=mock npm run dev` startet die App mit Beispieldaten (Trip „Portugal 2027" als Owner,
„Wochenende in Wien" als Betrachter). CI erzeugt daraus pro PR Screenshots (Artefakt `ui-screenshots`).

## Bekannte Schulden
- Schriftgrößen in px statt rem (Dynamic Type); Kontrastprüfung (axe) und Tests noch offen.
- Wetter und Ausgabe löschen: Backend bietet es (noch) nicht passend an.
