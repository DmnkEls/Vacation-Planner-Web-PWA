-- Anzeigenamen (aus dem Token gespiegelt) und Einladungslinks.
CREATE TABLE IF NOT EXISTS collaboration.user_profiles (
    user_id      UUID PRIMARY KEY,
    display_name VARCHAR(200) NOT NULL,
    email        VARCHAR(320),
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS collaboration.invitations (
    token      VARCHAR(64) PRIMARY KEY,
    trip_id    UUID NOT NULL,
    role       VARCHAR(32) NOT NULL,
    created_by UUID NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_invitations_trip ON collaboration.invitations (trip_id);
