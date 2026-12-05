# Wetter morgens, mittags, abends (#128)

- In „Wetter je Reisetag“ lässt sich ein Tag antippen; darunter stehen morgens (6–11 Uhr), mittags (11–17 Uhr) und
  abends (17–22 Uhr) mit Symbol, Temperatur und Regenwahrscheinlichkeit – in Ortszeit.
- Das Backend holt dafür die Stundenwerte in derselben Open-Meteo-Anfrage und fasst sie zusammen (Temperatur
  gemittelt, ungünstigstes Wetter, höchste Regenwahrscheinlichkeit).
- Nur innerhalb der Vorhersage (rund 16 Tage); weiter entfernte Reisen zeigen weiter das typische Wetter.
