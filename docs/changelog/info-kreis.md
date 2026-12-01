# Info-Kreise mit Kurz-Erklärungen (#51)

Einige Begriffe in der Oberfläche erschließen sich nicht von selbst: Was bedeutet der Betrag rechts neben
einer Kostenposition, was zählt als „bezahlt“, was steht hinter „pro Monat“? Dafür gibt es jetzt ein
einheitliches Muster: einen kleinen **Info-Kreis** neben dem Begriff. Beim Überfahren mit der Maus, beim
Anspringen mit der Tastatur oder beim Antippen erscheint darunter eine Kurz-Erklärung von ein bis drei Sätzen.
Der Kreis ersetzt keine klare Beschriftung – er erklärt nur Hintergrund: Regeln, warum, wie gerechnet wird.

- **Baustein:** `components/InfoTip.vue` – echter Button mit `aria-label="Erklärung zu …"`, der Text ist über
  `aria-describedby` verknüpft, dazu `aria-expanded` und kein `title`. Die Erklärung steht im Fluss unter dem
  Begriff, innerhalb der Karte, und schwebt nie über einem Rand. Sichtbar 22 px, Trefferfläche 44 × 44 px über
  `::before` wie bei `.chip-btn`, Akzentfarbe in Hell und Dunkel. Es ist immer nur ein Kreis offen
  (`lib/infoTip.ts`); Esc und Antippen außerhalb schließen, Esc lässt ein darüberliegendes Sheet offen.
- **Texte:** alle Erklärungen an einem Ort in `lib/helpTexts.ts`, deutsch, ohne Fachjargon. Ein Test prüft ein
  bis drei vollständige Sätze je Begriff.
- **Stellen:** Kosten (Reisekosten, bezahlt, noch offen, Davon gebucht und geschätzt, Kostenpositionen,
  „Als bezahlt markieren“, im Formular Geschätzt, Gebucht, Kurs, Gebucht von, Zahlungen und „bezahlt“, Dein
  Saldo, So gleicht ihr aus, Ausgaben), Übersicht (Zielbetrag, pro Monat, Anstehende Zahlungen samt Aktion),
  Unterkunft (Status, Preis „gesamt“ oder „je Nacht“, Kurs), Personen (Einladungslink, Rollen) und die
  Offline-Meldungen. Steht ein Kreis bei einem Feld, bekommt das Label ein `for` und das Feld eine `id` –
  sonst würde die Erklärung Teil des Feldnamens.
- **Geprüft:** 12 Vitest-Tests für das Öffnen (Fokus, Maus, Antippen), das Schließen (Verlassen mit
  Verzögerung, Esc, Antippen außerhalb), die aria-Verknüpfung und „nur ein Kreis offen“ – darunter einer,
  der das Antippen auf einem Touchscreen nachstellt: Der Browser meldet nach einem Antippen „Maus verlässt“,
  der Text muss trotzdem offen bleiben. Diese Tests laufen in
  `happy-dom` (neue Entwickler-Abhängigkeit, nicht Teil der App). `scripts/a11y.mjs` prüft zusätzlich das
  Kostenformular und die Kosten-Seite mit geöffnetem Kreis, `scripts/screenshots.mjs` liefert
  `trip-costs-infotip` in Hell und Dunkel auf Telefon und Desktop.
- **Doku:** `apps/frontend/DESIGN.md` hat einen Abschnitt „Info-Kreis“ (Anwendung, Optik, Verhalten, Technik,
  Textregeln).
- **Nacharbeit aus dem Review (PR #54):**
  - Die Offline-Meldungen tragen `role="status"` nicht mehr am ganzen Kasten, sondern am Statustext in einem
    eigenen `<span>` – der Kreis steht daneben. Sonst hätten Screenreader die Erklärung beim Öffnen als
    Statusmeldung vorgelesen und bei jeder Statusänderung auch den Knopf.
  - Die Trefferfläche des Kreises ist ein Quadrat von mindestens 44 × 44 px: `::before` ohne `border-radius`
    und mit `inset: -13px`. Ein Kreis von 44 px Durchmesser ließ die Ecken des 44-px-Quadrats ins Leere greifen,
    und -11 px am Padding-Box (22 px minus Rahmen) ergaben sogar nur 42 × 42 px.
  - `scripts/a11y.mjs` prüft beides: die Ecke der Trefferfläche muss den Knopf treffen, und in der Status-Region
    darf kein Kreis stehen (neuer Eintrag „Offline-Status mit Info-Kreis“).
