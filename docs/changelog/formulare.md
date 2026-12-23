# Formulare: erst das Nötige, Fehler am Feld

Umgesetzt nach Mockup 5 der UX-Analyse, nur im Frontend.

**Alle Formulare**
- Strecke, Unterkunft, Aktivität und Kosten fragen zuerst nur, was man zum Anlegen braucht. Der Rest steht unter „Weitere
  Angaben“ und ist beim Bearbeiten offen, wenn schon etwas darin steht.
- Jedes Eingabefeld hat einen sichtbaren Rahmen, auch außerhalb der Dialoge.
- Fehlt etwas, steht es am Feld und über dem Knopf („Eine Angabe fehlt noch: Von“). Alle fehlenden Angaben erscheinen auf
  einmal, der Fokus springt zur ersten, und Behobenes verschwindet beim Tippen.
- „Abbrechen“ steht links, der Titel in der Mitte, der Knopf fest am unteren Rand. Er heißt „Hinzufügen“ oder „Änderungen
  sichern“. Reise, Urlaubstage, Erinnerung und Vorlagen folgen demselben Aufbau.

**Strecke**
- „Womit?“ als Knöpfe: Auto, Bahn, Flug, hinter „Mehr …“ Schiff und Sonstiges.
- Ein Feld je Ort statt getrennter Felder für Adresse und Stadt, mit Vorschlägen für alle Verkehrsmittel außer Flug.
- Beim Auto berechnet die App die Ankunft aus der Fahrzeit; sie wandert mit der Abfahrt. Eine eigene Uhrzeit geht vor.
- „Mietwagen oder eigenes Auto?“ ist freiwillig.

**Unterkunft**
- Ort und Adresse sind ein Feld. Ein Vorschlag bringt Koordinaten mit; wer danach tippt, verwirft sie.

**Behoben**
- Die Adresssuche nannte bei Städten nur das Land („Portugal“ statt „Lagos, Portugal“) und bei Bahnhöfen und Häfen nur die
  Straße. Jetzt steht der Name da.
- Wer die Währung zurück auf die Reisewährung stellte, konnte wegen des alten, nicht mehr sichtbaren Kurses nicht speichern.
