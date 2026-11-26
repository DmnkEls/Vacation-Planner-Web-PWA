-- Konsistenzregeln in der Datenbank absichern. NOT VALID: Altdaten blockieren die Migration nicht.
ALTER TABLE savings.savings_plans
    ADD CONSTRAINT chk_savings_target_positive CHECK (target_amount > 0) NOT VALID;
ALTER TABLE savings.savings_plans
    ADD CONSTRAINT chk_savings_saved_not_negative CHECK (saved_amount >= 0) NOT VALID;
ALTER TABLE savings.savings_plans
    ADD CONSTRAINT chk_savings_currency CHECK (currency ~ '^[A-Z]{3}$') NOT VALID;
