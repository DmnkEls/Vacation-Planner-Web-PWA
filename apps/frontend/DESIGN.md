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
`lib/tripStatus.ts`; `chip-danger` für Verpasstes, z. B. in der Fristenliste), `.chip-btn` (Filter-Chips), `.info-tip` (Info-Kreis, siehe unten), `.progress`, `.seg`
(Segmented Control), `Sheet.vue` (Bottom-Sheet/Dialog), `ConfirmSheet.vue`.

## Navigation
- **Tab-Leiste unten** (`components/TabBar.vue`, `lib/tabs.ts`, #84): Trips · Kalender · Fristen · Mehr. Material
  wie die Navigationsleiste (`.tab-bar`), 49 px plus Safe Area, aktiver Tab in der Akzentfarbe mit
  `aria-current="page"`. Fehlt auf Anmeldung und Einladung. Sheets liegen darüber (`z-50`).
- **Seitenleiste ab 1024 px** (`components/SideBar.vue`, #90): ersetzt die Tab-Leiste (`lg:hidden`). Oben die
  Bereiche, darunter die nicht archivierten Reisen (aktive hervorgehoben), unten Name und „Abmelden“. Inhalt
  rechts daneben, weiter höchstens 42 rem breit.
- **Mehr** (`views/MoreView.vue`): Urlaubstage, Packlisten-Vorlagen und das Profil mit „Abmelden“ (inkl.
  Rückfrage bei ungesendeten Änderungen, `composables/useSignOut.ts`). Diese Seiten markieren den Tab „Mehr“.
- Die Navigationsleiste oben trägt keine Aktionen mehr; Aktionen stehen neben dem großen Titel der Seite.
- **Reise** (`views/TripLayout.vue`, `lib/tripSections.ts`, #85): Die Übersicht zeigt den Kopf (Titel, Ort,
  Zeitraum, Status) einmal und darunter die Bereiche als Liste mit Drill-down. Unterseiten haben einen
  kompakten Kopf: „‹ Reisename“ zurück zur Übersicht, der Bereich als großer Titel, daneben das Trip-Menü.

## Info-Kreis
`.info-tip` (`components/InfoTip.vue`) steht neben Begriffen, die sich nicht von selbst erschließen. Er
ersetzt keine klare Beschriftung, sondern erklärt nur Hintergrund: Regeln, warum, wie gerechnet wird.

- **Anwendung:** `<InfoTip term="costsTotal" />` neben den Begriff, in einer Zeile, die umbricht
  (`flex flex-wrap items-center`), damit der Text darunter räumt. Nicht in eine klickbare Zeile setzen (kein
  Button im Button), nicht in kürzendem Text (`truncate`) und nicht in eine Live-Region (`role="status"`,
  `aria-live`): Screenreader würden die Erklärung beim Öffnen als Statusmeldung vorlesen. Der Statustext bekommt
  dann ein eigenes `<span role="status">`, der Kreis steht daneben (Offline-Meldungen in `App.vue`).
  Alle Begriffe und Texte stehen in `lib/helpTexts.ts`; ein Kreis je Stelle.
- **Optik:** sichtbarer Kreis von 22 px mit kursivem „i“, in der Akzentfarbe (`--c-accent-text`), gleich in
  Hell und Dunkel – damit er als Bedienelement erkennbar ist. Trefferfläche mindestens 44 × 44 px über ein
  quadratisches `::before` mit `inset: -13px` (wie bei `.chip-btn`; ein rundes `::before` hätte die Ecken des
  44-px-Quadrats ausgespart, und -11 px am Padding-Box ergaben nur 42 × 42 px). Der Text steht im Fluss unter dem Begriff (innerhalb der Karte, auf leichter Füllfläche), nie
  schwebend über einem Rand – so wird auf schmalen Screens nichts abgeschnitten.
- **Verhalten:** Desktop öffnet beim Überfahren mit der Maus und beim Anspringen mit der Tastatur, und bleibt
  offen, solange Maus oder Fokus auf Kreis oder Text stehen; 180 ms nach dem Verlassen schließt er. Touch:
  Antippen öffnet und schließt. Esc und Antippen außerhalb schließen; Esc schließt nur den Kreis, ein
  darüberliegendes Sheet bleibt offen. Es ist immer nur ein Kreis offen (`lib/infoTip.ts`).
- **Technik:** echter `button` mit `aria-label="Erklärung zu <Begriff>"`. Der Text liegt in einem Element mit
  fester Id und ist über `aria-describedby` und `aria-controls` verknüpft, dazu `aria-expanded`. Kein `title`-Attribut (auf Touch
  nicht erreichbar, nicht formatierbar). Steht der Kreis bei einem Feld, bleibt das Label draußen: das Feld
  bekommt `id`, das Label `for` – sonst würde die Erklärung Teil des Feldnamens.
- **Textregeln:** deutsch, ein bis drei Sätze, keine Fachbegriffe. Der Text sagt, was der Begriff bedeutet und
  wie damit gerechnet wird. Was sich direkt sagen lässt, wird umbeschriftet statt erklärt.

## Regeln
- Bedienelemente mindestens 44 px hoch; Felder haben ein `aria-label` oder ein sichtbares Label.
- Aktionen, die der Nutzer nicht darf, werden nicht angezeigt (Rolle aus `tripDetail`-Store).
- Jede Aktion läuft über `useAction` (Ladezustand, Fehlertext, Doppelklick-Schutz).
- Beträge: `formatMoney(…, trip.currency)`; Eingabe: `parseAmount` (Komma erlaubt). Daten: `formatDate`.
- Destruktives (Löschen, Entfernen) fragt in einem Sheet nach.
- Der Status einer Reise wechselt über das Trip-Menü (Sheet); Schritte zurück und Archivieren fragen nach,
  der Zeitraum einer gebuchten Reise ebenfalls (`lib/tripStatus.ts`).
- Bewegung nur zweckdienlich und bei „Bewegung reduzieren" abgeschaltet.
- Tabellen in Karten liegen in einem Scroll-Rahmen (`.cmp-scroll`): passt die Tabelle auf sehr schmalen Screens
  nicht, scrollt sie seitlich, statt dass `.card` rechts abschneidet. Kein `whitespace-nowrap` auf Zellen, die
  Beträge tragen – es erhöht die Mindestbreite. `scripts/a11y.mjs` prüft den Überlauf bei 320 und 360 px und
  lässt axe in denselben Breiten laufen. Ein Scroll-Rahmen ist mit der Tastatur erreichbar (`tabindex="0"`,
  `role="region"`, `aria-label`) und zeigt dann einen Fokusring – bei randlosen Rahmen in der Karte nach innen.
  Ein `select` in einer Zeile behält seine natürliche Breite (`shrink-0`); der Text daneben bricht um, statt den
  Wert abzuschneiden.

## Entwickeln ohne Backend
`VITE_AUTH_MODE=mock npm run dev` startet die App mit Beispieldaten (Trip „Portugal 2027" als Owner,
„Wochenende in Wien" als Betrachter). CI erzeugt daraus nach jedem Merge auf `main` Screenshots und prüft a11y (Branch `ci-screenshots`); bei PRs entfällt das, weil es auf dem NAS rund 15 Minuten kostet. Lokal: `node scripts/screenshots.mjs` gegen `vite preview`.

## Bekannte Schulden
- Schriftgrößen in px statt rem (Dynamic Type); Kontrastprüfung (axe) und Tests noch offen.
- Wetter und Ausgabe löschen: Backend bietet es (noch) nicht passend an.
