-- Buchung importieren (#114): Aufträge aus geteilten Bestätigungen und die daraus angelegten Einträge „zu prüfen“.
CREATE TABLE IF NOT EXISTS integrations.booking_import (
    id          UUID                     PRIMARY KEY,
    user_id     UUID                     NOT NULL,
    trip_id     UUID,                              -- vorgegeben oder gefunden
    status      VARCHAR(20)              NOT NULL, -- QUEUED, DONE, NEEDS_TRIP, FAILED
    file_name   VARCHAR(200),
    media_type  VARCHAR(100),
    content     BYTEA,                             -- die Datei; nach der Auswertung gelöscht
    shared_text TEXT,                              -- geteilter oder eingefügter Text
    text        TEXT,                              -- erkannter Text, bleibt zum Nachsehen
    source      VARCHAR(10),                       -- TEXT, PDF, SCAN
    draft       TEXT,                              -- erkannte Buchung (JSON), für die Zuordnung zu einer Reise
    result      TEXT,                              -- angelegte Einträge (JSON)
    message     VARCHAR(500),
    created_at  TIMESTAMP WITH TIME ZONE   NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS booking_import_user ON integrations.booking_import (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS booking_import_queue ON integrations.booking_import (status, created_at);

CREATE TABLE IF NOT EXISTS integrations.booking_review (
    kind       VARCHAR(10)              NOT NULL, -- ROUTE, STAY
    item_id    UUID                     NOT NULL,
    trip_id    UUID                     NOT NULL,
    import_id  UUID                     NOT NULL,
    source     VARCHAR(10)              NOT NULL,
    summary    VARCHAR(300)             NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE   NOT NULL,
    PRIMARY KEY (kind, item_id)
);
CREATE INDEX IF NOT EXISTS booking_review_trip ON integrations.booking_review (trip_id);
