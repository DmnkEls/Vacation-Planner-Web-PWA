-- Packlisten-Vorlagen (#50): eine Vorlage gehört einer Person, hat Einträge in fester Reihenfolge und wird
-- beim Anhängen in die Packliste einer Reise kopiert – es bleibt keine Verbindung zwischen beiden (ADR-0026).
-- Die Serie V6xx läuft out-of-order (siehe application.yml).
-- Flyway legt die Tabellen an, Hibernate prüft sie beim Start nur (ddl-auto=validate).

CREATE TABLE IF NOT EXISTS packing.templates (
    id       UUID        PRIMARY KEY,
    owner_id UUID        NOT NULL,
    name     VARCHAR(80) NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_packing_templates_owner ON packing.templates (owner_id);

CREATE TABLE IF NOT EXISTS packing.template_items (
    id          UUID         PRIMARY KEY,
    template_id UUID         NOT NULL REFERENCES packing.templates (id) ON DELETE CASCADE,
    text        VARCHAR(255) NOT NULL,
    position    INT          NOT NULL,
    CONSTRAINT ck_packing_template_items_position CHECK (position >= 0)
);
CREATE INDEX IF NOT EXISTS ix_packing_template_items_template ON packing.template_items (template_id);

-- Einstellung „Standard für neue Reisen“: welche Vorlagen eine neue Reise des Nutzers mitbringt, in dieser Folge.
-- Mit der Vorlage verschwindet auch der Eintrag (CASCADE); die Reihenfolge eines einzelnen Löschens bleibt erhalten.
CREATE TABLE IF NOT EXISTS packing.template_defaults (
    user_id     UUID NOT NULL,
    template_id UUID NOT NULL REFERENCES packing.templates (id) ON DELETE CASCADE,
    position    INT  NOT NULL,
    PRIMARY KEY (user_id, template_id)
);
