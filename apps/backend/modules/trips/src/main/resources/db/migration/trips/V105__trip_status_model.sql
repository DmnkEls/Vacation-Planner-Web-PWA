-- Statusmodell für Reisen (#15): Idee → reserviert → festgelegt → gebucht → archiviert.
-- Bestehende Reisen werden zugeordnet: Entwurf (DRAFT) wird IDEA, veröffentlicht (PUBLISHED) wird PLANNED.
-- Läuft out-of-order (siehe application.yml), weil andere Module schon höhere Versionsnummern haben.
UPDATE trips.trips SET status = 'IDEA'    WHERE status = 'DRAFT';
UPDATE trips.trips SET status = 'PLANNED' WHERE status = 'PUBLISHED';

ALTER TABLE trips.trips
    ADD CONSTRAINT chk_trips_status CHECK (status IN ('IDEA', 'RESERVED', 'PLANNED', 'BOOKED', 'ARCHIVED'));
