# Sprachmodell-Grundlage und Speisekarten nach Rubrik (#46, #111)

- Neue Schnittstelle `TextUnderstanding` im Backend: der einzige Ort, an dem Fachlogik ein Sprachmodell nutzt.
  Umgesetzt mit Spring AI 2.0 (Ollama, gemma3:4b); Modell über `APP_LLM_MODEL` tauschbar, ein anderer Anbieter
  über Spring AI; standardmäßig aus (`APP_LLM_ENABLED=false`).
- Nachts ordnet das Modell die per Regel gefundenen Preiszeilen einer Rubrik zu (Vorspeise, Hauptgericht, Beilage,
  Dessert, Getränk) und gibt jedem Gericht einen kurzen deutschen Namen. Preise und Währung kommen weiter aus der
  Regel; erfundene Zeilen, unbekannte Rubriken und Dopplungen verwirft der Code.
- Mit mindestens drei Hauptgerichten richtet sich die Preiskategorie nach deren Median.
- In der App: „Gerichte ansehen“ unter einem Restaurant, nach Rubrik, mit Originalname und dem Hinweis
  „maschinell übersetzt“.
- Einrichtung: eigener Portainer-Stack `vp-ollama` (`infra/docker/nas/ollama-stack.yml`), siehe Runbook.
