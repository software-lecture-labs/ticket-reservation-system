-- Migration upgrade test data (V9 -> V10).
-- Run only against an isolated test database.

BEGIN;

-- Test user
INSERT INTO users (id, email, password_hash, role)
VALUES (
    '00000000-0000-4000-8000-000000000001',
    'migration-test@example.com',
    'migration-test-placeholder',
    'USER'
)
ON CONFLICT (id) DO NOTHING;

-- Paid and free event reservations
INSERT INTO reservations (
    id, event_id, customer_name, customer_email,
    quantity, total_price, status, created_at,
    user_id, payment_reference
)
VALUES
(
    '00000000-0000-4000-8000-000000000101',
    1, 'Migration Test', 'migration-test@example.com',
    1, 350.00, 'REFUNDED', CURRENT_TIMESTAMP,
    '00000000-0000-4000-8000-000000000001',
    'migration-payment-001'
),
(
    '00000000-0000-4000-8000-000000000102',
    3, 'Migration Test', 'migration-test@example.com',
    1, 0.00, 'CONFIRMED', CURRENT_TIMESTAMP,
    '00000000-0000-4000-8000-000000000001',
    'migration-payment-002'
);

-- Reservation seats
INSERT INTO reservation_seats (
    reservation_id, seat_position, seat_number
)
VALUES
('00000000-0000-4000-8000-000000000101', 0, 1),
('00000000-0000-4000-8000-000000000102', 0, 1);

UPDATE event_seats
SET reservation_id = '00000000-0000-4000-8000-000000000102'
WHERE event_id = 3 AND seat_number = 1;

UPDATE events
SET available_seats = available_seats - 1
WHERE id = 3;

-- Payment records
INSERT INTO payments (
    id, reservation_id, owner_id, idempotency_key,
    amount, currency, status, provider_reference,
    created_at, updated_at
)
VALUES
(
    '00000000-0000-4000-8000-000000000201',
    '00000000-0000-4000-8000-000000000101',
    '00000000-0000-4000-8000-000000000001',
    'migration-payment-key-001',
    350.00, 'TRY', 'APPROVED',
    'migration-payment-001',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '00000000-0000-4000-8000-000000000202',
    '00000000-0000-4000-8000-000000000102',
    '00000000-0000-4000-8000-000000000001',
    'migration-payment-key-002',
    0.00, 'TRY', 'APPROVED',
    'migration-payment-002',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

-- Ticket records
INSERT INTO tickets (
    id, payment_id, reservation_id,
    code, issued_at, invalidated_at
)
VALUES
(
    '00000000-0000-4000-8000-000000000301',
    '00000000-0000-4000-8000-000000000201',
    '00000000-0000-4000-8000-000000000101',
    '00000000000000000000000000000001',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '00000000-0000-4000-8000-000000000302',
    '00000000-0000-4000-8000-000000000202',
    '00000000-0000-4000-8000-000000000102',
    '00000000000000000000000000000002',
    CURRENT_TIMESTAMP, NULL
);

-- Existing paid refund
INSERT INTO refunds (
    id, payment_id, requested_by_user_id,
    idempotency_key, type, amount, status,
    provider_reference, created_at, updated_at
)
VALUES (
    '00000000-0000-4000-8000-000000000401',
    '00000000-0000-4000-8000-000000000201',
    '00000000-0000-4000-8000-000000000001',
    'migration-refund-key-001',
    'NORMAL', 350.00, 'COMPLETED',
    'migration-refund-001',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

COMMIT;