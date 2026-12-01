-- Urlaubstage (#33): Kontingent und Arbeitswoche je Person und Jahr, eigene Urlaubstage und Sperrtage.
-- Die Serie V14xx läuft out-of-order (siehe application.yml).
-- Flyway legt die Tabellen an, Hibernate prüft sie beim Start nur (ddl-auto=validate).

-- Was eine Person im Jahr nehmen darf und nach welchem Raster gezählt wird. Fehlt die Zeile, gilt der Standard
-- (30 Urlaubstage, Montag bis Freitag, bundesweite Feiertage) – die Anwendung zeigt das dann als Hinweis.
CREATE TABLE IF NOT EXISTS leave.leave_settings (
    user_id         UUID          NOT NULL,
    year            INT           NOT NULL,
    allowance_days  INT           NOT NULL,
    working_days    VARCHAR(14)   NOT NULL,
    subdivision     VARCHAR(8),
    PRIMARY KEY (user_id, year),
    CONSTRAINT ck_leave_settings_year CHECK (year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_leave_settings_allowance CHECK (allowance_days BETWEEN 0 AND 366)
);

-- Ein selbst eingetragener Tag: ein Urlaubstag ohne Reise oder ein Sperrtag (z. B. Betriebsschluss), an dem die
-- Empfehlung keinen Block legt. Je Person und Tag höchstens ein Eintrag.
CREATE TABLE IF NOT EXISTS leave.leave_entries (
    id          UUID          PRIMARY KEY,
    user_id     UUID          NOT NULL,
    entry_date  DATE          NOT NULL,
    kind        VARCHAR(16)   NOT NULL,
    note        VARCHAR(500),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_leave_entries_user_day UNIQUE (user_id, entry_date),
    CONSTRAINT ck_leave_entries_kind CHECK (kind IN ('LEAVE', 'BLOCKED'))
);
