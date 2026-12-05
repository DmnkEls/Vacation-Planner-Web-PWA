-- Nachtläufe mit Sprachmodell (#108): Auftrag und Ergebnis je Art und Gegenstand. Arten: SIGHT (Steckbrief eines
-- OSM-Orts, #112), RULES (Verhaltensregeln eines Landes aus Wikivoyage, #113), PACKING (Packvorschläge, #115; Gegenstand
-- ist ein Hash der Eingabe, nichts verweist auf eine Reise oder Person).
CREATE TABLE IF NOT EXISTS integrations.llm_note (
    kind         VARCHAR(20)              NOT NULL,
    subject      VARCHAR(80)              NOT NULL,
    input        TEXT                     NOT NULL, -- JSON, vom Code zusammengestellt und gekürzt
    status       VARCHAR(20)              NOT NULL, -- QUEUED, OK, EMPTY (Modell lieferte nichts Brauchbares)
    result       TEXT,                              -- JSON nach den Prüfregeln des Codes
    requested_at TIMESTAMP WITH TIME ZONE   NOT NULL,
    made_at      TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (kind, subject)
);

CREATE INDEX IF NOT EXISTS llm_note_due ON integrations.llm_note (status, requested_at);
