-- Art der Autostrecke (Mietwagen oder eigenes Auto); nur bei Verkehrsart CAR gesetzt
ALTER TABLE itinerary.routes ADD COLUMN IF NOT EXISTS car_kind VARCHAR(10);
ALTER TABLE itinerary.routes ADD CONSTRAINT chk_rte_car_kind CHECK (car_kind IS NULL OR car_kind IN ('RENTAL', 'OWN'));
