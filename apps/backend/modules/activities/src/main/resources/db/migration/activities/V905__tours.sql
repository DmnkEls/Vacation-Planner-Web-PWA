-- Touren (Kategorie TOUR): Startpunkt steht in der Aktivität selbst, hier der Endpunkt und die Stops in Reihenfolge.
-- Löscht die Aktivität, verschwinden Endpunkt und Stops mit ihr.
CREATE TABLE IF NOT EXISTS activities.tour (
    activity_id    UUID PRIMARY KEY REFERENCES activities.activity (id) ON DELETE CASCADE,
    end_place_name VARCHAR(200),
    end_latitude   NUMERIC(9, 6),
    end_longitude  NUMERIC(10, 6)
);

CREATE TABLE IF NOT EXISTS activities.tour_stop (
    activity_id UUID        NOT NULL REFERENCES activities.activity (id) ON DELETE CASCADE,
    position    INTEGER     NOT NULL CHECK (position >= 0),
    name        VARCHAR(200) NOT NULL,
    latitude    NUMERIC(9, 6),
    longitude   NUMERIC(10, 6),
    stop_time   TIME,
    note        VARCHAR(500),
    PRIMARY KEY (activity_id, position)
);
