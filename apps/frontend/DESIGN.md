# Design System — Vacation Planner

Orientiert an den Apple Human Interface Guidelines: System-Schrift, gruppierte Listen, dezente
Materialien, Systemfarben, Hell/Dunkel automatisch. Alle Tokens und Bausteine liegen in `src/style.css`.

## Farben (Hell / Dunkel)
| Token | Hell | Dunkel | Verwendung |
|---|---|---|---|
| `canvas` | `#f2f2f7` | `#000000` | Seitenhintergrund |
| `surface` | `#ffffff` | `#1c1c1e` | Gruppen/Karten |
| `ink` / `muted` | `#1c1c1e` / `#6e6e73` | `#f5f5f7` / `#98989f` | Text |
| `--c-field-line` | `#88888d` | `#6c6c71` | Rahmen der Eingabefelder, mindestens 3:1 zum Grund |
| `accent` | `#007aff` | `#0a84ff` | Aktionen, Auswahl |
| `danger` / `success` | `#ff3b30` / `#34c759` | `#ff453a` / `#30d158` | Fehler, Guthaben/Erfolg |

Die Leiste unter der App (Android) hat keine eigene Farbe: `theme_color` fehlt im Manifest absichtlich, weil Android dort nur eine Farbe
für hell und dunkel kennt (`vite.config.ts`). Die Statusleiste färben die beiden `theme-color`-Angaben in `index.html`;
solange das Startbild läuft, gilt eine dritte in dessen Farbe.

## Logo, Startbild und Ladeanzeige
Das Logo ist ein Koffer voll Meer: Kachel in Koralle `#ff6a4d`, Rahmen `#f7f9fd`, darin Sand, Sonne und zwei Wellen. Ohne Kachel
(Ladeanzeige) ist der Rahmen in Koralle.
- **Symbole:** `scripts/icons.mjs` zeichnet alle Dateien neu, auch das Seitensymbol der Anmeldeseite (Keycloak). `badge-96.png` ist die
  einfarbige Form für die Statusleiste. Sieht das Symbol anders aus, bekommen `app-*.png` neue Namen: Chrome erkennt ein
  geändertes Symbol installierter Apps nur an der Adresse im Manifest.
- **Koffer zum Bewegen:** `.suitcase` in `src/style.css`, genutzt vom Startbild und von der Ladeanzeige. Es bewegen sich nur `transform`,
  `rotate` und `opacity`, je Element höchstens eine Animation pro Eigenschaft. So läuft alles weiter, während die App lädt.
- **Anmeldeseite:** Keycloak bekommt nur Texte und Styles (`infra/docker/keycloak-image/theme/vacation`), keine eigenen
  Vorlagen. Der Koffer schwimmt dort im Meer, hell mit Sonne, dunkel mit Mond. Die Szene steht in `loginTitleHtml`, gezeichnet
  wird sie in `vacation.css`. Am Handy bekommt sie den Platz, den das Formular übrig lässt. Herein schwimmt der Koffer nur
  beim Öffnen der Anmeldung, nicht nach einem Tippfehler.
- **Startbild** (`index.html`, `lib/splash.ts`): Der Koffer fällt ins Bild (1,4 s) und schaukelt, bis die erste Seite steht. Dann
  spült eine Welle die App frei, in 1,2 s oder nach langem Warten in 0,9 s. Für die Anmeldung lädt die App beim Öffnen einmal
  neu; `public/start.js` setzt das Startbild dort fort, statt es von vorn zu beginnen. Bei „Bewegung reduzieren“ steht der
  Koffer still und die App erscheint ohne Welle.
- **Ladeanzeige** (`RouteLoader.vue`): 130 px für ganze Seiten, 32 px (`size="sm"`) in Listen. Sie erscheint nach 0,15 s, damit sie bei
  kurzen Ladezeiten nicht aufblitzt.

## Typografie
System-Schrift (`-apple-system` → SF auf Apple-Geräten). Large Title am Computer 34/700, am Handy 22 bis 27 je
nach Breite, damit er mit Pfeil und Knöpfen in eine Zeile passt; Zeilen 17, Zusatz 13.
Beträge und Daten mit `.num` (tabellarische Ziffern).

## Bausteine
`.group` + `.row` (gruppierte Liste), `.field` (Eingabefeld mit Rahmen; `field-plain` ohne Rahmen für eine Eingabe als Listenzeile),
`.pick-btn` (Auswahl aus wenigen Möglichkeiten, gewählt über `aria-pressed`), `.btn-primary|tinted|danger|plain`,
`.chip` (Status-Varianten `chip-reserved` / `chip-accent` / `chip-booked` / `chip-archived`, siehe
`lib/tripStatus.ts`; `chip-danger` für Probleme, z. B. einen ausgefallenen Flug), `.chip-btn` (Filter-Chips), `.info-tip` (Info-Kreis, siehe unten), `.progress`, `SegmentedTabs.vue`
(Reiter `.seg` für gleichrangige Ansichten einer Seite; mit `scroll` als Leiste zum Wischen für viele Reiter, z. B. Reisetage), `Sheet.vue` (Bottom-Sheet/Dialog), `ConfirmSheet.vue`, `.btn-round` (runder Knopf neben dem großen
Titel, 44 px: „+“ und „•••“; immer mit `aria-label`), `RowChevron.vue` (Pfeil am Ende einer Zeile, die weiterführt),
`PageHead.vue` (Kopf einer Seite: Zurück-Pfeil, Titel, Knöpfe in einer Zeile), `.tile` (Kachel, zwei nebeneinander)
mit `TileBody.vue` (Titel, Stand, Symbol rechts).

## Kurze Seiten
Am Handy soll eine Seite möglichst auf einen Bildschirm passen. Maß ist die installierte App auf einem iPhone 15
(393 × 793 px, unten 34 px für die Home-Leiste) mit den Beispieldaten; `scripts/a11y.mjs` meldet Seiten, die darüber hinausgehen.
Lange Listen dürfen scrollen.
- **Kopf in einer Zeile** (`PageHead.vue`, in einer Reise `TripLayout.vue`): links der Pfeil zurück (`BackLink.vue`, das Ziel steht im
  gesprochenen Namen), daneben Titel und höchstens zwei runde Knöpfe. Keine eigene Zeile für „Zurück“ oder für „Hinzufügen“.
- **Seltenes hinter eine Zeile:** Einstellungen, Vorschläge und Erklärungen öffnen ein Sheet oder stehen im Info-Kreis. Die Zeile nennt rechts
  den Stand („7 und 2 Tage vorher“). Erledigtes ist eine aufklappbare Zeile.
- **Reiter statt untereinander,** wenn Blöcke gleichrangig sind (Strecken ab vier Einträgen, Urlaubstage, Welt, Fristen, Kalender). Am Computer
  dürfen dieselben Blöcke ohne Reiter nebeneinander stehen (Fristen).
- **Fristen** (`DeadlineList.vue`): links der Tag, daneben Titel und Betrag, darunter Reise und Abstand, rechts höchstens ein Knopf. Rot sind
  nur überfällige Zahlungen; vergangene Flüge, Check-ins und Stornofristen verschwinden. Ab acht Zeilen (Computer zehn) steht der Rest
  hinter „weitere anzeigen“.
- **Karte und Globus** füllen den Rest des Bildschirms (`lib/useFillHeight.ts`), keine Prozenthöhen.
- **Keine Mindesthöhe für die Seite,** auch nicht `100dvh`: Manche Android-Handys rechnen darin eine Adresszeile mit, die es in der
  installierten App nicht gibt. Die Seite ist so hoch wie ihr Inhalt. Braucht etwas den Rest des Bildschirms, dann `useFillHeight.ts`.
- Passt eine Seite ganz, bleibt sie in der installierten App beim Wischen stehen (`lib/useFitsScreen.ts`, `html.fits`). Unter Android
  aktualisiert Herunterziehen weiter; ist die Tastatur offen oder die Seite vergrößert, lässt sie sich schieben.

## Formulare
Jedes Formular in einem Sheet ist gleich aufgebaut: `<Sheet form>` („Abbrechen“ links, Titel in der Mitte), darin `FormBody.vue`,
darin je Angabe ein `FormField.vue`.

- **Reihenfolge:** Zuerst nur, was man zum Anlegen braucht. Alles andere steht in `MoreFields.vue` unter „Weitere Angaben“; die
  zweite Zeile sagt, was darin ist. Beim Bearbeiten ist der Bereich offen, wenn schon etwas darin steht.
- **Beschriftung:** über dem Feld, 14 px halbfett. Freiwillige Angaben im oberen Teil bekommen `optional`. Kommt ein Name doppelt
  vor („Uhrzeit“), nennt `full-label` ihn eindeutig („Uhrzeit der Abfahrt“).
- **Ort:** ein Feld für Adresse, Stadt, Bahnhof oder Hafen (`AddressSearch.vue`). Freitext geht immer; ein gewählter Vorschlag
  bringt Koordinaten mit und zeigt einen Haken. Wer danach tippt, verwirft sie.
- **Fehler** (`lib/formErrors.ts`, `lib/useFormErrors.ts`): Eine Prüffunktion nennt alle Fehler mit ihrem Feld, fehlende
  Pflichtangaben zuerst und alle auf einmal. Gezeigt werden sie erst nach dem Absenden: am Feld die Meldung, über dem Knopf
  die Zusammenfassung („Eine Angabe fehlt noch: Von“). Der Fokus springt zum ersten Feld, ein zugeklappter Bereich öffnet
  sich. Behobenes verschwindet sofort. Meldungen des Servers stehen über dem Knopf.
- **Knopf:** klebt mit der Zusammenfassung am unteren Rand. Er heißt „Hinzufügen“ oder „Änderungen sichern“ und bleibt antippbar,
  damit die Prüfung sagen kann, was fehlt. Nur bei einem einzigen Pflichtfeld darf er stattdessen gesperrt sein.

## Navigation
- **Tab-Leiste unten** (`components/TabBar.vue`, `lib/tabs.ts`, #84): Reisen · Welt · Jetzt · Kalender · Mehr. Material
  wie die Navigationsleiste (`.tab-bar`), 49 px plus Safe Area, aktiver Tab in der Akzentfarbe mit
  `aria-current="page"`. Fehlt auf Anmeldung und Einladung. Sheets liegen darüber (`z-50`).
- **Seitenleiste ab 1024 px** (`components/SideBar.vue`, #90): ersetzt die Tab-Leiste (`lg:hidden`) und
  enthält deshalb jeden Tab. Oben der Name der App (die Navigationsleiste entfällt), dann die Bereiche, darunter die nicht
  archivierten Reisen (viele scrollen für sich), „Verwalten“ mit „Mehr“ und unten Name und „Abmelden“. In einer Reise ist
  „Reisen“ blau und die offene Reise grau (`.side-item.current`). Inhalt rechts daneben, höchstens 42 rem; Routen mit
  `meta.wide` (alles unter `/trips/…` außer „Heute“, dazu Fristen und Kalender) nutzen die ganze Breite.
- **Kalender** (`views/CalendarView.vue`): Reiter „Monat“ und „Jahr“ (`?ansicht=jahr`). Das Jahr (`components/YearPlanner.vue`) zeigt
  eine Zeile je Monat mit den Reisen als Balken. Der Name steht im Balken, sonst daneben (`nameSpots` in `lib/calendar.ts`).
- **Mehr** (`views/MoreView.vue`): Urlaubstage, Packlisten-Vorlagen und das Profil mit „Abmelden“ (inkl.
  Rückfrage bei ungesendeten Änderungen, `composables/useSignOut.ts`). Diese Seiten markieren den Tab „Mehr“ und
  haben links vom Titel einen Pfeil zurück zu „Mehr“ (`BackLink.vue`); am Computer entfällt er, wenn die Seite einen eigenen Eintrag in der
  Seitenleiste hat.
- **Meine Adresse** (`views/HomeAddressView.vue`, `lib/addressSearch.ts`): ein Suchfeld ohne Knopf, Vorschläge kommen nach einer Tipp-Pause,
  ein Tipp speichert auf dem Gerät. Treffer ohne Straße oder Hausnummer tragen „nur Ort“ oder „ohne Hausnummer“.
- **Titel im Browser** (`lib/pageTitle.ts`): „Kosten · Portugal 2027“, sonst `meta.title` der Route. Neue Routen brauchen
  einen Titel. Unbekannte Adressen zeigen `NotFoundView.vue`.
- Die Navigationsleiste oben trägt keine Aktionen mehr; Aktionen stehen neben dem großen Titel der Seite.
- **Reisen** (`views/TripsView.vue`, `lib/tripOrder.ts`): gegliedert statt gefiltert. Die laufende oder nächste feste
  Reise steht als Karte oben (Countdown, nächster Schritt), darunter „Geplant“, „Ideen“ und eingeklappt „Vergangene
  Reisen“. Jede Reise steht genau einmal da.
- **Reise** (`views/TripLayout.vue` für den Kopf, `views/TripOverview.vue` für den Inhalt): erst „Als Nächstes“
  (`lib/nextSteps.ts`), dann die Bereiche als Kacheln mit ihrem Stand (`lib/tripSections.ts`). „Wetter“ und „Sparplan“ sind
  ebenfalls Kacheln und öffnen ein Sheet; Flüge stehen unter „Strecken“. Eine Idee beginnt mit ihren Zeiträumen, eine laufende Reise mit „Heute“. „+“ öffnet `TripAddSheet.vue`; ein
  Formular auf einer Unterseite öffnet `?neu=1` (`lib/useOpenNew.ts`). Unterseiten haben einen kompakten Kopf:
  Pfeil zurück zur Übersicht, der Bereich als Titel, daneben „+“ und das Reise-Menü.
- **Kacheln:** Jede hat ihr eigenes Symbol, rechts und ohne Fläche dahinter; links nähme es den Titeln zu viel Platz. Neben dem
  Symbol bleiben auf einem 360 px breiten Handy etwa 16 Zeichen. Der Stand ist deshalb kurz: „Hinflug 26. Feb.“ (Uhrzeit erst
  am Reisetag), „nächste 13. Jan.“, „600 von 1.500 €“. Unter 352 px entfällt das Symbol.
- **Nichts verrutscht:** Was in der Übersicht einmal zu sehen ist, bleibt an seinem Platz, sonst trifft ein Tipp daneben.
  Alles erscheint zusammen. Dauern die Antworten länger als 0,4 s, steht dort der letzte bekannte Stand aus dem Speicher,
  und „Als Nächstes“ behält dessen Höhe: Weitere Schritte warten hinter „Alle anzeigen“. Ohne gespeicherten Stand läuft die
  Ladeanzeige; nach 3 s kommen die Kacheln allein, und die Schritte folgen bei diesem Besuch darunter.
- **Reise am Computer** (ab 1024 px, `lib/useWide.ts`): Der Kopf mit dem Reisenamen bleibt auf allen Seiten stehen, darunter
  die Übersicht und alle Bereiche als Reiter (`.seg-nav`, Links mit `aria-current`). Der Inhalt steht in zwei Spalten,
  höchstens 68 rem (`.trip-frame`). `.cols`: links das Wichtige, rechts Ergänzendes. `.cols-side`: links Überblick und Aktionen,
  rechts die Liste. Die Reihenfolge im DOM ist die vom Handy. Die Übersicht zeigt rechts eine Vorschau der Karte
  (`TripMapCard.vue`) und die Kosten statt der Kacheln. Die Karte selbst füllt die ganze Breite, Route und Details liegen
  als Feld links darauf, am Handy als Blatt am unteren Rand. Was nur in einer Breite vorkommt, steuert `useWide`; Abstände und Spalten regelt CSS.
- **Kosten** (`views/TripCosts.vue`, `lib/costView.ts`): drei Reiter. „Geplant“ (`CostsPlanned.vue`) zeigt die Summe mit Balken, darunter
  Offenes nach Fälligkeit und Bezahltes; „Ausgaben“ (`CostsExpenses.vue`) und „Ausgleich“ (`CostsSettlement.vue`) stehen daneben.
  Der Reiter steht als `?ansicht=` in der Adresse, ohne Eintrag im Verlauf; ohne Angabe beginnt eine laufende Reise mit
  „Ausgaben“. Zeilen öffnen das Detail (`CostItemSheet.vue`, `ExpenseSheet.vue`); „Bezahlt“, „Bearbeiten“ und „Löschen“
  stehen nur dort. „+“ legt an, was der Reiter zeigt.
- **Aktivitäten** (`views/TripActivities.vue`): oben die Reisetage als Leiste, darunter sofort der Plan des Tages (`DayPlan.vue`): was eine
  Uhrzeit hat unter „Fester Plan“, alles andere unter „Ideen für diesen Tag“. Ein Punkt markiert Tage mit Programm. Der Tag steht als
  `?date=` in der Adresse, ohne Eintrag im Verlauf. Zeilen öffnen das Detail (`ActivitySheet.vue`) mit „Bearbeiten“ und „Löschen“.
- **Import** gibt es nur in der Übersicht der Reise: hochladen über „+“, der Stand und das Prüfen unter „Als Nächstes“. Unterseiten
  tragen keinen eigenen Block dafür.
- **Buchung importieren** (`views/ImportView.vue`): oben „Datei wählen“ und „Text einfügen“, darunter Zeilen für „Wird ausgewertet“,
  „Zu prüfen“ und „Zuletzt“. Eine gewählte Datei lädt sofort hoch, die Reise wählt man beim Prüfen. Einzelheiten, Fehlergrund und
  „Nochmal versuchen“ stehen im Fenster zur Zeile, die Erklärung im Info-Kreis und auf der noch leeren Seite.
- **Sortieren durch Ziehen** (`lib/dragSort.ts`): Die Zeile hat rechts einen Griff (`.drag-handle`), nur dort zieht der Finger statt zu
  scrollen. Der Griff ist für Vorleseprogramme verborgen; dafür stehen „Nach oben“ und „Nach unten“ im Detail des Eintrags.
- **Knöpfe im Kopf einer Unterseite** setzt die Seite per `<Teleport defer to="#trip-head-actions">` neben das Reise-Menü.
- **Jetzt** (`views/NowView.vue`, `lib/agenda.ts`): Während einer Reise geht es direkt in den Tagesplan. Sonst steht dort,
  was über alle Reisen bis dahin ansteht, nach Monat.
- **Aufgaben als Zeile:** Der Titel sagt, was zu tun ist („300,00 € an den Veranstalter“), die zweite Zeile bis wann und
  wofür. Rechts steht höchstens eine Aktion in der Akzentfarbe; sonst führt die ganze Zeile weiter und trägt einen Pfeil.

## Info-Kreis
`.info-tip` (`components/InfoTip.vue`) steht neben Begriffen, die sich nicht von selbst erschließen. Er
ersetzt keine klare Beschriftung, sondern erklärt nur Hintergrund: Regeln, warum, wie gerechnet wird.

- **Anwendung:** `<InfoTip term="costsSplit" />` neben den Begriff, in einer Zeile, die umbricht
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
- **Verhalten:** Desktop öffnet, sobald sich die Maus auf dem Kreis bewegt (ein ruhender Zeiger nach einem
  Seitenwechsel öffnet nicht), und beim Anspringen mit der Tastatur. Der Text bleibt offen, solange Maus oder Fokus
  auf Kreis oder Text stehen; 180 ms nach dem Verlassen schließt er. Touch: Antippen öffnet und schließt. Esc und
  Antippen außerhalb schließen, das Antippen erst 180 ms nach dem Loslassen: Sonst rutscht der Inhalt unter dem Finger
  weg und der Tipp trifft daneben. Esc schließt nur den Kreis, ein darüberliegendes Sheet bleibt offen. Es ist immer
  nur ein Kreis offen (`lib/infoTip.ts`).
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
- Was mit einem Tipp gespeichert ist („Als bezahlt markieren“), bietet danach „Rückgängig“ an (`offerUndo`).
- **Sheets:** Escape, Tippen daneben, „Abbrechen“ und die Zurück-Taste schließen; nach einer Eingabe im Formular fragt
  das Sheet vorher nach. Eigene Bedienelemente ohne `input`-Ereignis melden ihre Änderung als `change` (Beispiel
  `DateField.vue`) oder tragen `aria-pressed`. Reine Ansichten bekommen `view` und schließen mit „Schließen“.
- Der Name eines Bedienelements enthält seinen sichtbaren Text (Sprachsteuerung). Ergänzungen kommen als `sr-only`
  in den Knopf, nicht als `aria-label`, das den Inhalt ersetzt. `scripts/a11y.mjs` prüft das.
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
