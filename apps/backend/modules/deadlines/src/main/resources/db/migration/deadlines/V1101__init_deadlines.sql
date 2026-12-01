-- Bounded Context „deadlines“ (#22): Was die Fristenliste sich selbst merkt – Häkchen, eingestellte
-- Erinnerungs-Abstände und die Buchhaltung der schon ausgelösten Erinnerungen. Die Fristen selbst bleiben bei
-- ihren Quellen (budget, accommodation, itinerary) und werden beim Lesen eingesammelt; deshalb gibt es hier
-- keinen Fremdschlüssel auf trips – das Löschen läuft über das Event TripDeleted wie im Budget.
-- Die Serie V11xx läuft out-of-order (siehe application.yml).
-- Flyway legt das Schema an, Hibernate prüft es beim Start nur (ddl-auto=validate).
CREATE SCHEMA IF NOT EXISTS deadlines;

CREATE TABLE IF NOT EXISTS deadlines.deadline_done (
    trip_id      UUID        NOT NULL,
    kind         VARCHAR(64) NOT NULL,
    reference_id UUID        NOT NULL,
    done_on      DATE        NOT NULL,
    done_by      UUID        NOT NULL,
    done_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, kind, reference_id)
);

CREATE TABLE IF NOT EXISTS deadlines.reminder_offsets (
    trip_id     UUID    NOT NULL,
    days_before INTEGER NOT NULL,
    PRIMARY KEY (trip_id, days_before),
    CONSTRAINT chk_deadlines_reminder_offsets_days CHECK (days_before BETWEEN 1 AND 365)
);

CREATE TABLE IF NOT EXISTS deadlines.reminder_sent (
    trip_id      UUID        NOT NULL,
    kind         VARCHAR(64) NOT NULL,
    reference_id UUID        NOT NULL,
    due_on       DATE        NOT NULL,
    days_before  INTEGER     NOT NULL,
    sent_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, kind, reference_id, due_on, days_before)
);
