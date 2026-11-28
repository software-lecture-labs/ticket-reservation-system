-- Ücretsiz biletin iadesi de iade kaydı oluşturur; 008'deki "tutar sıfırdan büyük" kuralı gevşetilir.
BEGIN;

ALTER TABLE refunds
    DROP CONSTRAINT refunds_amount_range,
    ADD CONSTRAINT refunds_amount_range
        CHECK (amount >= 0 AND amount <= 99999999999.99);

COMMIT;
