-- „Erledigt“ je Aktivität, geteilt zwischen allen Reisenden (#222, Teil 2). Wer etwas gepackt oder erledigt
-- hat, zeigt es der anderen Person auch. Ein Eintrag = erledigt; „wieder offen“ löscht ihn.
CREATE TABLE IF NOT EXISTS activities.done_marks (
    activity_id UUID        PRIMARY KEY,
    trip_id     UUID        NOT NULL,
    done_by     UUID        NOT NULL,
    done_at     TIMESTAMPTZ NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_activities_done_marks_trip ON activities.done_marks (trip_id);
