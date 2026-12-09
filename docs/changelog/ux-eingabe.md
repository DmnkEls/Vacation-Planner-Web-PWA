# Schneller eintragen und Fehler leichter zurücknehmen

Rein im Frontend; Backend, API und Compose bleiben unverändert.

- **Löschen mit „Rückgängig“:** Ausgaben und Packlisten-Einträge verschwinden sofort; auf dem Server wird erst nach
  6 Sekunden gelöscht. „Rückgängig“ im Hinweis unten bringt den Eintrag zurück, dann wurde nichts gesendet. Beim Verlassen
  oder Schließen der App geht ein wartendes Löschen sofort raus; schlägt es fehl, kommt der Eintrag mit Hinweis zurück.
  Die Rückfrage bei Ausgaben entfällt.
- **Wischen:** In der Packliste hakt Wischen nach rechts ab, nach links löscht (mit „Rückgängig“); bei Ausgaben löscht Wischen
  nach links. Die Knöpfe bleiben. Vom linken Rand aus (System-Geste „zurück“) und beim Scrollen reagiert nichts.
- **Speichern bleibt sichtbar:** In langen Dialogen klebt der Speichern-Knopf am unteren Rand, auch bei offener Tastatur.
- **Erstes Feld ist fokussiert** beim Anlegen einer Ausgabe, Kostenposition, Aktivität und Unterkunft (nicht beim
  Bearbeiten).
- **Währung aus dem Land:** Wählt man eine Unterkunft in der Namenssuche, setzt die App die Währung des Landes (zum Beispiel
  Schweiz → CHF), solange noch kein Betrag und keine andere Währung eingetragen ist.
- **Packvorschläge ohne Doppelte:** Was unter anderem Namen schon auf der Liste steht (Reiseapotheke = Medizinische
  Notfallausrüstung, Sonnenmilch = Sonnencreme …), und gleiche Vorschläge untereinander werden ausgeblendet.
- **Kleinere Dinge:** Lange Unterkunftsnamen im Vergleich auf drei Zeilen gekürzt; Fristen zeigen einen Pfeil als Hinweis,
  dass man sie antippen kann; Leerzustände bei Kostenpositionen und Packliste sagen, was zu tun ist.

Schon vorhanden und unverändert: Namenssuche für Unterkünfte (#150), Zahlentastatur in Betragsfeldern, Teilen-Knopf
für Einladungslinks, Offline-Hinweis, eigene Lade-Animation (deshalb keine Ladeplatzhalter).
