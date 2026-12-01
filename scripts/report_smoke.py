
"""Member 6 reporting integration tests for a disposable Compose database."""

import argparse
from contextlib import ExitStack, contextmanager
from decimal import Decimal
import uuid

from smoke_test import AuthClient, expect, sql, test_account


FROM = "2020-01-01T00:00:00Z"
TO = "2100-01-01T00:00:00Z"
EVENT_START = "2040-06-15T12:00:00Z"


def report_path(start=FROM, end=TO):
    return f"/api/reports?from={start}&to={end}"


def money(value):
    return Decimal(str(value))


@contextmanager
def report_event():
    event_id = int(sql(
        "INSERT INTO events "
        "(title, venue, starts_at, capacity, available_seats, ticket_price) "
        f"VALUES ('Member 6 report smoke', 'CI', '{EVENT_START}', "
        "10, 10, 125.50) RETURNING id"
    ))

    try:
        yield event_id
    finally:
        owned = (
            f"(SELECT id FROM reservations WHERE event_id={event_id})"
        )

        sql(
            "BEGIN; "
            "DELETE FROM refunds WHERE payment_id IN "
            f"(SELECT id FROM payments WHERE reservation_id IN {owned}); "
            f"DELETE FROM tickets WHERE reservation_id IN {owned}; "
            f"DELETE FROM payments WHERE reservation_id IN {owned}; "
            f"DELETE FROM reservations WHERE event_id={event_id}; "
            f"DELETE FROM events WHERE id={event_id}; "
            "COMMIT;"
        )


def check_reports(base, owner, admin):
    anonymous = AuthClient(base)
    client, user, token = owner
    administrator = admin[0]

    path = report_path()

    # Authorization
    expect(
        anonymous.api(path)[0] == 401,
        "anonymous cannot access reports"
    )

    expect(
        client.api(path)[0] == 403,
        "normal user cannot access reports"
    )

    status, before, headers = administrator.api(path)

    expect(status == 200, "administrator can access reports")

    expect(
        "no-store" in headers.get("Cache-Control", ""),
        "report responses are not cached"
    )

    # Date validation
    invalid_paths = (
        "/api/reports",
        report_path("abc", TO),
        report_path(TO, FROM),
        report_path(FROM, FROM),
    )

    for invalid in invalid_paths:
        status, body, _ = administrator.api(invalid)

        expect(
            status == 400 and body["code"] == "VALIDATION",
            f"invalid date range rejected: {invalid}"
        )

    def post(path, payload=None):
        return client.api(path, payload, token, "POST")

    with report_event() as event_id:

        def book():
            status, body, _ = post(
                "/api/reservations",
                {
                    "eventId": event_id,
                    "customerName": "Member 6",
                    "customerEmail": "report@example.com",
                    "quantity": 1,
                }
            )

            expect(status == 201, "report reservation created")
            return str(uuid.UUID(body["id"]))

        def pay(reservation):
            status, body, _ = post(
                "/api/checkout",
                {
                    "reservationId": reservation,
                    "idempotencyKey": uuid.uuid4().hex,
                }
            )

            expect(
                status == 200
                and body["status"] == "APPROVED"
                and body["completed"] is True,
                "report payment approved"
            )

            return str(uuid.UUID(body["paymentId"]))

        def cancel(reservation, expected_status):
            status, body, _ = post(
                f"/api/reservations/{reservation}/cancel"
            )

            expect(
                status == 200
                and body["status"] == expected_status,
                f"reservation becomes {expected_status}"
            )

        # Confirmed reservation
        confirmed = book()
        pay(confirmed)

        # Cancelled unpaid reservation
        cancelled = book()
        cancel(cancelled, "CANCELLED")

        # Completed refund
        refunded = book()
        refunded_payment = pay(refunded)
        cancel(refunded, "REFUND_PENDING")

        status, body, _ = post(
            "/api/refunds",
            {
                "paymentId": refunded_payment,
                "idempotencyKey": uuid.uuid4().hex,
            }
        )

        expect(
            status == 200 and body["status"] == "COMPLETED",
            "report refund completed"
        )

        # Pending refund
        pending = book()
        pending_payment = pay(pending)
        cancel(pending, "REFUND_PENDING")

        refund_id = uuid.uuid4()
        refund_key = uuid.uuid4().hex
        user_id = uuid.UUID(user["id"])

        sql(
            "INSERT INTO refunds "
            "(id, payment_id, requested_by_user_id, "
            "idempotency_key, type, amount, status, "
            "created_at, updated_at) "
            f"VALUES ('{refund_id}', '{pending_payment}', "
            f"'{user_id}', '{refund_key}', "
            "'NORMAL', 125.50, 'PENDING', now(), now())"
        )

        status, after, _ = administrator.api(path)

        expect(status == 200, "populated report responds")

        # Event occupancy
        event = next(
            item for item in after["events"]
            if item["eventId"] == event_id
        )

        expect(
            event["capacity"] == 10
            and event["occupiedSeats"] == 2
            and event["availableSeats"] == 8
            and money(event["occupancyRate"]) == Decimal("20.00"),
            "event occupancy is correct"
        )

        # Reservation counts
        expected_counts = {
            "total": 4,
            "active": 0,
            "confirmed": 1,
            "cancelled": 1,
            "expired": 0,
            "refundPending": 1,
            "refunded": 1,
        }

        for field, expected in expected_counts.items():
            difference = (
                after["reservations"][field]
                - before["reservations"][field]
            )

            expect(
                difference == expected,
                f"reservation report: {field} = {expected}"
            )

        # Revenue calculations
        expected_revenue = {
            "grossRevenue": Decimal("376.50"),
            "refundedAmount": Decimal("125.50"),
            "netRevenue": Decimal("251.00"),
        }

        for field, expected in expected_revenue.items():
            difference = (
                money(after["revenue"][field])
                - money(before["revenue"][field])
            )

            expect(
                difference == expected,
                f"revenue report: {field} = {expected}"
            )

        expect(
            after["revenue"]["currency"] == "TRY",
            "report currency is TRY"
        )

        # Event date boundaries
        status, included, _ = administrator.api(
            report_path(
                EVENT_START,
                "2040-06-16T12:00:00Z"
            )
        )

        expect(
            status == 200
            and any(
                item["eventId"] == event_id
                for item in included["events"]
            ),
            "event at start boundary is included"
        )

        status, excluded, _ = administrator.api(
            report_path(
                "2040-06-14T12:00:00Z",
                EVENT_START
            )
        )

        expect(
            status == 200
            and all(
                item["eventId"] != event_id
                for item in excluded["events"]
            ),
            "event at end boundary is excluded"
        )

        # Empty report
        status, empty, _ = administrator.api(
            report_path(
                "1900-01-01T00:00:00Z",
                "1900-02-01T00:00:00Z"
            )
        )

        expect(
            status == 200
            and empty["events"] == []
            and all(
                value == 0
                for value in empty["reservations"].values()
            )
            and all(
                money(empty["revenue"][field]) == Decimal("0")
                for field in expected_revenue
            ),
            "empty report returns zero values"
        )

    # Verify that temporary reporting data was removed.
    status, cleaned, _ = administrator.api(path)

    expect(
        status == 200
        and cleaned["reservations"] == before["reservations"]
        and cleaned["revenue"] == before["revenue"]
        and all(
            item["eventId"] != event_id
            for item in cleaned["events"]
        ),
        "report fixtures cleaned successfully"
    )

    print("Member 6 reporting integration checks passed.", flush=True)


def run(base):
    status, body, _ = AuthClient(base).api("/api/health")

    expect(
        status == 200 and body["status"] == "UP",
        "application is ready for reporting tests"
    )

    with ExitStack() as stack:
        owner = stack.enter_context(test_account(base, "USER"))
        admin = stack.enter_context(test_account(base, "ADMIN"))

        check_reports(base, owner, admin)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--base-url",
        default="http://localhost:8080"
    )

    arguments = parser.parse_args()
    run(arguments.base_url.rstrip("/"))
