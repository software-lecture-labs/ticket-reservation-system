
#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")/.."

# Isolated test environment
export DB_PORT=55435
export APP_PORT=18083

PROJECT="ticket-migration-auto-$$"
TEMP_DIR=$(mktemp -d)

compose() {
    docker compose -p "$PROJECT" "$@"
}

sql() {
    compose exec -T db sh -c \
        'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' \
        sh "$@"
}

cleanup() {
    compose down -v --remove-orphans
    rm -rf "$TEMP_DIR"
}

trap cleanup EXIT

dump_data() {
    compose exec -T db sh -c \
        'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --data-only --no-owner --no-privileges --exclude-table=public.flyway_schema_history' |
        grep -vE '^\\(restrict|unrestrict) '
}

assert_version() {
    local expected="$1"
    local actual

    actual=$(sql -Atc \
        "SELECT version FROM flyway_schema_history
         WHERE success = true
         ORDER BY installed_rank DESC LIMIT 1;")

    if [ "$actual" != "$expected" ]; then
        echo "FAIL: Expected version $expected, got $actual"
        exit 1
    fi
}

test_refund() {
    local amount="$1"
    local expected="$2"

    if sql > "$TEMP_DIR/refund.log" 2>&1 <<SQL
BEGIN;

INSERT INTO refunds (
    id, payment_id, requested_by_user_id,
    idempotency_key, type, amount, status,
    created_at, updated_at
)
VALUES (
    '00000000-0000-4000-8000-000000000402',
    '00000000-0000-4000-8000-000000000202',
    '00000000-0000-4000-8000-000000000001',
    'migration-refund-key-002',
    'NORMAL', $amount, 'PENDING',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

ROLLBACK;
SQL
    then
        if [ "$expected" != "accepted" ]; then
            echo "FAIL: Refund $amount should be rejected"
            exit 1
        fi
    else
        if [ "$expected" != "rejected" ] ||
           ! grep -q 'violates check constraint "refunds_amount_range"' \
               "$TEMP_DIR/refund.log"; then
            cat "$TEMP_DIR/refund.log"
            echo "FAIL: Unexpected refund test result"
            exit 1
        fi
    fi

    echo "PASS: Refund $amount $expected"
}

echo "=== 1. Clean database setup ==="

compose up -d --wait db
compose run --rm flyway -target=9 migrate

assert_version 9

echo "PASS: Clean installation to V9"

echo "=== 2. Insert migration test data ==="

sql < docker/tests/migration_test_data.sql

echo "PASS: Test data inserted"

echo "=== 3. V9 refund validation ==="

test_refund 0.00 rejected

echo "=== 4. Upgrade from V9 to V10 ==="

dump_data > "$TEMP_DIR/before.sql"

compose run --rm flyway migrate

assert_version 10

dump_data > "$TEMP_DIR/after.sql"

diff -u "$TEMP_DIR/before.sql" "$TEMP_DIR/after.sql"

echo "PASS: V10 upgrade preserved existing data"

echo "=== 5. V10 refund validation ==="

test_refund 0.00 accepted
test_refund -10.00 rejected

echo "=== 6. Migration repeatability ==="

compose run --rm flyway migrate

assert_version 10

dump_data > "$TEMP_DIR/repeated.sql"

diff -u "$TEMP_DIR/after.sql" "$TEMP_DIR/repeated.sql"

echo "PASS: Repeated migration preserved data"

echo "=== 7. Database persistence ==="

compose down
compose up -d --wait db

assert_version 10

dump_data > "$TEMP_DIR/restarted.sql"

diff -u "$TEMP_DIR/after.sql" "$TEMP_DIR/restarted.sql"

echo "PASS: Data preserved after restart"

echo "======================================"
echo "ALL MIGRATION TESTS PASSED"
echo "======================================"
