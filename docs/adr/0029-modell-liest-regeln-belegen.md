# 0029. Sprachmodell liest vor, feste Regeln belegen jeden Wert

- **Status:** Vorgeschlagen
- **Datum:** 2026-12-25
- **Entscheider:** DmnkEls

## Kontext

Nach [ADR-0028](0028-sprachmodell-nur-zum-zuordnen.md) finden Regeln alle Werte und das Modell zeigt nur darauf. Im
Test trug das nicht: Was die Regeln nicht kannten, konnte das Modell nicht wählen. Nur 7 von 33 Buchungen
stimmten in allen Feldern. In den Nachtläufen erfand das Modell Dinge, die keine Regel prüfte („Schuhschuhe“, „ruhig“
für fast jeden Ort, Gerichte ohne Vorlage).

Gemessen mit 26 Belegen (33 Buchungen), alles lokal: 10 echte (14 Buchungen) und 16 erfundene (19 Buchungen) für die
Arten, von denen es keine echten gab.

| Ansatz | ganz richtig |
|---|---|
| bisher: Regeln finden, Modell zeigt darauf | 7 |
| KItinerary (Regeln je Anbieter, KDE) | 1 |
| GLiNER2.5 multi (Textstellen markieren) | 0 |
| NuExtract3 (Modell nur für Auszüge) | 18–19 |
| **qwen3.5:4b liest, Regeln belegen** | **32** |

Kontrolle mit 15 neuen, erfundenen Belegen (21 Buchungen), die der Code noch nie gesehen hatte: 17 statt 6.

## Entscheidung

Ein Modell für alles (qwen3.5:4b). Es liest, wählt aus, ordnet zu oder übersetzt – **gezeigt wird nur, was eine feste
Regel belegt**:

| Aufgabe | Das Modell | Beleg |
|---|---|---|
| Buchung | liest die Werte je Buchungsart | `BookingEvidence`: steht genau so im Text, sonst leer |
| Speisekarte | übersetzt kurze Namen, die das Wörterbuch nicht selbst zusammensetzt, ordnet Rubriken zu | `DishWords`: alle bekannten Wörter kommen vor, keines ist dazugekommen; bei unbekannten zählt die Rückübersetzung. Angaben wie „vegan“ oder „glutenfrei“ nur, wenn die Karte sie nennt. Sonst stehen dort nur die bekannten Wörter oder das Original |
| Packliste | ordnet Aktivitäten Themen zu | `PackingCatalog`: Gegenstände und Gründe stehen fest |
| Steckbrief | übersetzt englische Auszüge | `TextTranslations`: gleiche Zahlen, ähnliche Länge, sonst kein Text; als übersetzt gekennzeichnet |
| Verhaltensregeln | wählt Nummern aus | `RuleSentences`: nur ganze Sätze aus Wikivoyage |

**Ortsnamen** brauchen kein Modell mehr: Wikidata, sonst feste Umschrift-Tabellen (`Romanizer`), sonst der Originalname.
Auf dem NAS antwortete das Modell nie, solange jemand wartete, und ob es chinesische Zeichen richtig liest, zeigt keine
Gegenprobe („金城楼“ heißt Kinjōrō, das Modell las „Jinchenglou“).

**Zweiter Blick:** Neben Flug, Hotel und Fähre übersieht das Modell gebuchte Touren, Eintritte und Kurse. Eine feste
Regel merkt das: Der erste Durchgang liefert nichts, obwohl ein Datum im Text steht, oder ein Tag mit Uhrzeit seit Beginn
der Reise gehört zu keinem Eintrag. Dann fragt der Code ein zweites Mal nur nach der Aktivität, mit kurzer Anweisung und
höchstens 500 Token Auszug. Was danach offen bleibt, nennt die Prüfansicht als Hinweis. Diese Form lag an 44 Beispielen
38-mal richtig und übersah keine Aktivität; die Art der Buchung zuerst abzufragen war schlechter (32 von 44).

Preise, Zeiten, Daten, Codes und Nummern übernimmt der Code immer aus der Quelle. Ein Ausfall ist kein Ergebnis: Der
Auftrag bleibt offen. Buchungen stehen weiterhin erst nach der Prüfung durch den Nutzer in der Reise.

## Alternativen (betrachtet)

- **KItinerary:** sehr genau, aber nur für Anbieter mit eigenem Regelwerk; fast keiner unserer Belege passt.
- **GLiNER2.5:** schnell, erkennt aber nicht, welches Datum der Check-in ist.
- **NuExtract3:** beste Alternative, aber schwächer und ein zweites Modell im knappen Speicher des NAS.
- **Modell liest das Bild selbst:** erfundene Ziffern wären nicht erkennbar; Tesseract bleibt der Weg zum Text.

## Konsequenzen

- Lieber eine Lücke als ein falscher Wert: Beim Prüfen bleiben manchmal Felder leer, Gerichte ohne Übersetzung.
- Neue Belegarten brauchen meist keine neue Regel mehr, weil das Modell den Aufbau selbst erkennt.
- Wörterbuch, Katalog und Prüfregeln sind Daten und Code im Repo, ohne Modell testbar.
- Von ADR-0028 gelten Betrieb, Nachtläufe und der Port `TextUnderstanding` weiter.
