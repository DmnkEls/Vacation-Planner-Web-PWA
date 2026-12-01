-- Web Push (#28): Anmeldung je Gerät, Einstellung je Reise und Nutzer, Zustellversuche je Eintrag.
-- Die Serie V12xx läuft out-of-order (siehe application.yml).
-- Flyway legt die Tabellen an, Hibernate prüft sie beim Start nur (ddl-auto=validate).

-- Ein Endpunkt des Push-Dienstes (Browser) gehört zu genau einem Nutzer; ein Gerät kann sich mit neuem Endpunkt
-- neu anmelden (der Browser wechselt den Endpunkt, wenn die Anwendungsschlüssel wechseln oder er es vergisst).
CREATE TABLE IF NOT EXISTS notifications.push_subscriptions (
    endpoint        VARCHAR(2048) PRIMARY KEY,
    user_id         UUID          NOT NULL,
    p256dh          VARCHAR(255)  NOT NULL,
    auth            VARCHAR(64)   NOT NULL,
    user_agent      VARCHAR(255),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    last_success_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS ix_push_subscriptions_user ON notifications.push_subscriptions (user_id);

-- Je Eintrag und Endpunkt höchstens ein Zustellversuch: ein wiederholtes Event (Outbox-Relay) sendet nicht doppelt.
CREATE TABLE IF NOT EXISTS notifications.push_deliveries (
    notification_id UUID          NOT NULL,
    endpoint        VARCHAR(2048) NOT NULL,
    status          VARCHAR(16)   NOT NULL,
    response_code   INT,
    detail          VARCHAR(500),
    sent_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    PRIMARY KEY (notification_id, endpoint)
);

-- Schalter je Reise und Nutzer. Fehlt die Zeile, ist die Zustellung an (Standardeinstellung).
CREATE TABLE IF NOT EXISTS notifications.push_settings (
    trip_id  UUID    NOT NULL,
    user_id  UUID    NOT NULL,
    enabled  BOOLEAN NOT NULL,
    PRIMARY KEY (trip_id, user_id)
);

-- Anwendungsschlüssel für Web Push (VAPID, RFC 8292). Werden beim ersten Zugriff erzeugt, genau eine Zeile.
CREATE TABLE IF NOT EXISTS notifications.push_keys (
    id           SMALLINT      PRIMARY KEY,
    public_key   VARCHAR(255)  NOT NULL,
    private_key  VARCHAR(255)  NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ck_push_keys_single CHECK (id = 1)
);
