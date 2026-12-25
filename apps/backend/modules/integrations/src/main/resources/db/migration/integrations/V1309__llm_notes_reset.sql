-- Packvorschläge, Steckbriefe und Verhaltensregeln entstehen jetzt aus Reisedaten, Wikipedia und Wikivoyage statt aus
-- freien Sätzen des Sprachmodells. Alte Ergebnisse enthalten erfundene Angaben und haben eine andere Form; die App
-- fordert sie beim nächsten Öffnen neu an.
DELETE FROM integrations.llm_note;
