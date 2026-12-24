# Seiten in der installierten App bleiben stehen

- In der installierten App unter Android ließ sich jede Seite um 56 px schieben, auch fast leere, und der Scrollbalken erschien.
  Ursache: Die Seite war mindestens `100dvh` hoch, und das Handy rechnete darin die Adresszeile mit, die es in der App nicht gibt.
- Die Seite hat keine Mindesthöhe mehr, sie ist so hoch wie ihr Inhalt. Das gilt für jede Bildschirmgröße und jedes Gerät.
- Passt eine Seite ganz, reagiert sie auf Hochschieben nicht mehr. Herunterziehen aktualisiert weiter. Ist die Tastatur offen
  oder die Seite vergrößert, lässt sie sich wie bisher schieben.
- Ein Test meldet, wenn wieder eine Mindesthöhe nach Bildschirmhöhe dazukommt.
