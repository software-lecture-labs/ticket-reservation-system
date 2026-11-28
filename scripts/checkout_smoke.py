"""Member 4 (checkout and refund) integration checks; invoked by smoke_test.py against Payara and PostgreSQL."""
import concurrent.futures
from contextlib import contextmanager
import json
import re
import urllib.error
import urllib.request
import uuid


def check_checkout(base, owner, other, sql, expect):
    """owner and other are (AuthClient, logged-in user, CSRF token) tuples from smoke_test.test_account."""
    anonymous = type(owner[0])(base)

    def call(actor, path, payload=None, token="default"):
        client = type(actor[0])(base, actor[0].jar)
        return client.api(path, payload, actor[2] if token == "default" else token, "POST")

    def raw(actor, path, body, content_type="application/json"):
        client = type(actor[0])(base, actor[0].jar)
        request = urllib.request.Request(base + path, body, {"Content-Type": content_type, "X-CSRF-Token": actor[2]},
                                         method="POST")
        try:
            with client.http.open(request, timeout=30) as response:
                return response.status, response.read()
        except urllib.error.HTTPError as error:
            return error.code, error.read()

    def pay(actor, reservation, key):
        return call(actor, "/api/checkout", {"reservationId": reservation, "idempotencyKey": key})[:2]

    def refund(actor, payment, key):
        return call(actor, "/api/refunds", {"paymentId": payment, "idempotencyKey": key})[:2]

    @contextmanager
    def event(price="125.50", capacity=6):
        event_id = int(sql("INSERT INTO events(title,venue,starts_at,capacity,available_seats,ticket_price) "
                           f"VALUES ('Member 4 smoke','CI',now()+interval '7 days',{capacity},{capacity},{price}) "
                           "RETURNING id"))
        try:
            yield event_id
        finally:
            owned = f"(SELECT id FROM reservations WHERE event_id={event_id})"
            sql(f"DELETE FROM refunds WHERE payment_id IN (SELECT id FROM payments WHERE reservation_id IN {owned}); "
                f"DELETE FROM tickets WHERE reservation_id IN {owned}; "
                f"DELETE FROM payments WHERE reservation_id IN {owned}; "
                f"DELETE FROM reservations WHERE event_id={event_id}; DELETE FROM events WHERE id={event_id}")

    @contextmanager
    def failing_trigger(table, condition):
        name = "member4_" + uuid.uuid4().hex
        sql(f"CREATE FUNCTION {name}() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
            f"IF {condition} THEN RAISE EXCEPTION 'deliberate checkout failure'; END IF; RETURN NEW; END $$; "
            f"CREATE TRIGGER {name} BEFORE UPDATE ON {table} FOR EACH ROW EXECUTE FUNCTION {name}();")
        try:
            yield
        finally:
            sql(f"DROP TRIGGER {name} ON {table}; DROP FUNCTION {name}()")

    def book(event_id, quantity=1):
        status, body, _ = call(owner, "/api/reservations", {"eventId": event_id, "customerName": "Member 4",
                               "customerEmail": "member4@example.com", "quantity": quantity})
        expect(status == 201, "checkout fixture reservation created")
        return str(uuid.UUID(body["id"]))

    def status_of(reservation):
        return sql(f"SELECT status FROM reservations WHERE id='{uuid.UUID(reservation)}'")

    def rows(table, reservation):
        if table == "refunds":
            return sql("SELECT count(*) FROM refunds f JOIN payments p ON p.id=f.payment_id "
                       f"WHERE p.reservation_id='{uuid.UUID(reservation)}'")
        return sql(f"SELECT count(*) FROM {table} WHERE reservation_id='{uuid.UUID(reservation)}'")

    def inventory(event_id, available, allocated):
        return sql(f"SELECT e.available_seats={available} AND "
                   f"(SELECT count(*) FROM event_seats s WHERE s.event_id=e.id AND s.reservation_id IS NOT NULL)={allocated} "
                   f"FROM events e WHERE e.id={event_id}") == "t"

    with event() as event_id:
        reservation = book(event_id, 2)
        payload = {"reservationId": reservation, "idempotencyKey": "order-1"}

        # Access control and request validation; nothing may be written.
        expect(anonymous.api("/api/checkout", payload, method="POST")[0] == 401, "anonymous cannot check out")
        expect(anonymous.api("/api/refunds", {"paymentId": reservation, "idempotencyKey": "k"}, method="POST")[0] == 401,
               "anonymous cannot request refunds")
        for token in (None, "invalid", other[2]):
            expect(call(owner, "/api/checkout", payload, token)[0] == 403, "checkout requires the session CSRF token")
        expect(pay(other, reservation, "order-1")[0] == 403, "another account cannot pay the reservation")
        expect(pay(owner, str(uuid.uuid4()), "order-1")[0] == 404, "paying a missing reservation returns 404")
        for path in ("/api/checkout", "/api/refunds"):
            field = "reservationId" if path.endswith("checkout") else "paymentId"
            invalid = [{}, {field: "abc", "idempotencyKey": "k"}, {field: reservation},
                       {field: reservation, "idempotencyKey": "  "}, {field: reservation, "idempotencyKey": "x" * 256}]
            codes = [call(owner, path, item)[:2] for item in invalid]
            expect(all(code == 400 and body["code"] for code, body in codes),
                   f"invalid {path} fields return a JSON 400")
            for body in (b"{not json", b"", b"[]", b"null"):
                code, answer = raw(owner, path, body)
                expect(code == 400 and json.loads(answer)["code"], f"malformed {path} body {body!r} returns a JSON 400")
            expect(raw(owner, path, b"x", "text/plain")[0] == 415, f"{path} accepts only JSON")
        expect(rows("payments", reservation) == "0", "rejected requests create no payment")

        # Successful checkout and idempotent replay.
        status, paid, headers = call(owner, "/api/checkout", payload)
        expect(status == 200 and paid["status"] == "APPROVED" and paid["completed"] is True
               and re.fullmatch("[0-9a-f]{32}", paid["ticket"]["code"]), "checkout approves the payment and returns a ticket")
        expect("no-store" in headers.get("Cache-Control", ""), "ticket responses are not cached")
        expect(status_of(reservation) == "CONFIRMED" and inventory(event_id, 4, 2),
               "paid reservation is confirmed and keeps its seats")
        expect(sql(f"SELECT amount FROM payments WHERE reservation_id='{reservation}'") == "251.00",
               "charged amount comes from the stored reservation total")
        status, replay = pay(owner, reservation, "order-1")
        expect(status == 200 and replay == paid, "same key replays the same payment and ticket")
        expect(rows("payments", reservation) == "1" and rows("tickets", reservation) == "1",
               "replay creates no second payment or ticket")
        expect(pay(owner, reservation, "order-2")[0] == 409, "a paid reservation cannot be paid again")
        second = book(event_id)
        expect(pay(owner, second, "order-1")[0] == 409, "an idempotency key cannot move to another reservation")

        # Refund only after the owner cancels.
        payment = paid["paymentId"]
        expect(refund(owner, payment, "refund-1")[0] == 409 and rows("refunds", reservation) == "0",
               "refund before cancellation is refused without calling the provider")
        status, cancelled, _ = call(owner, f"/api/reservations/{reservation}/cancel")
        expect(status == 200 and cancelled["status"] == "REFUND_PENDING", "paid cancellation waits for the refund")
        expect(refund(other, payment, "refund-1")[0] == 403, "another account cannot request the refund")
        status, refunded = refund(owner, payment, "refund-1")
        expect(status == 200 and refunded["status"] == "COMPLETED" and refunded["completed"] is True,
               "refund completes")
        expect(status_of(reservation) == "REFUNDED" and inventory(event_id, 5, 1), "refund releases the seats once")
        expect(sql(f"SELECT invalidated_at IS NOT NULL FROM tickets WHERE reservation_id='{reservation}'") == "t",
               "refund invalidates the ticket")
        expect(refund(owner, payment, "refund-1") == (200, refunded) and rows("refunds", reservation) == "1"
               and inventory(event_id, 5, 1), "same refund key replays without a second refund")
        expect(refund(owner, payment, "refund-2")[0] == 409, "a refunded payment cannot be refunded again")
        status, after = pay(owner, reservation, "order-1")
        expect(status == 200 and after["completed"] is False and not after.get("ticket"),
               "checkout replay after the refund exposes no ticket")

    with event() as event_id:
        # Concurrent duplicates: one payment, one ticket, no server error.
        reservation = book(event_id)
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
            results = list(executor.map(lambda _: pay(owner, reservation, "same-key"), range(4)))
        expect(all(code == 200 for code, _ in results) and len({body["paymentId"] for _, body in results}) == 1,
               "concurrent duplicate checkouts return one payment")
        expect(rows("payments", reservation) == "1" and rows("tickets", reservation) == "1"
               and status_of(reservation) == "CONFIRMED", "concurrent duplicates charge and ticket once")

        reservation = book(event_id)
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
            codes = list(executor.map(lambda key: pay(owner, reservation, key)[0], ("left", "right")))
        expect(sorted(codes) == [200, 409] and rows("payments", reservation) == "1",
               "concurrent different keys start only one payment")

        reservation = book(event_id)
        sql(f"UPDATE reservations SET created_at=now()-interval '20 minutes', expires_at=now()-interval '1 second' "
            f"WHERE id='{reservation}'")
        expect(pay(owner, reservation, "late")[0] == 409 and rows("payments", reservation) == "0",
               "an expired hold cannot be charged")

        reservation = book(event_id)
        expect(call(owner, f"/api/reservations/{reservation}/cancel")[0] == 200, "unpaid hold is cancelled")
        expect(pay(owner, reservation, "cancelled")[0] == 409, "a cancelled reservation cannot be charged")

    with event(price="0") as event_id:
        reservation = book(event_id)
        status, free = pay(owner, reservation, "free")
        expect(status == 200 and free["completed"] is True, "a free reservation is confirmed with a ticket")
        expect(call(owner, f"/api/reservations/{reservation}/cancel")[1]["status"] == "REFUND_PENDING",
               "a confirmed free reservation can be cancelled")
        status, body = refund(owner, free["paymentId"], "free-refund")
        expect(status == 200 and body["completed"] is True and status_of(reservation) == "REFUNDED"
               and inventory(event_id, 6, 0), "a free ticket refund releases the seat")

    with event() as event_id:
        # The charge succeeds but confirmation cannot be stored: the charge is compensated.
        reservation = book(event_id)
        with failing_trigger("reservations", f"NEW.event_id={event_id} AND NEW.status='CONFIRMED'"):
            status, body = pay(owner, reservation, "compensate")
        expect(status == 200 and body["status"] == "COMPENSATION_REQUIRED" and body["completed"] is False,
               "a charge that cannot be confirmed is reported for compensation")
        expect(status_of(reservation) == "ACTIVE" and rows("tickets", reservation) == "0",
               "failed confirmation leaves no ticket or partial reservation state")
        expect(sql("SELECT f.type || ':' || f.status FROM refunds f JOIN payments p ON p.id=f.payment_id "
                   f"WHERE p.reservation_id='{reservation}'") == "COMPENSATION:COMPLETED",
               "compensation refund is recorded and completed")
        expect(pay(owner, reservation, "compensate")[1]["status"] == "COMPENSATION_REQUIRED"
               and rows("payments", reservation) == "1" and rows("refunds", reservation) == "1",
               "replay does not charge or compensate twice")

        # The provider approves the refund but local completion fails: the same request finishes it later.
        reservation = book(event_id)
        payment = pay(owner, reservation, "retry-checkout")[1]["paymentId"]
        expect(call(owner, f"/api/reservations/{reservation}/cancel")[0] == 200, "cancellation requests the refund")
        with failing_trigger("event_seats", f"OLD.event_id={event_id} AND OLD.reservation_id IS NOT NULL "
                                            "AND NEW.reservation_id IS NULL"):
            status, body = refund(owner, payment, "retry-refund")
        expect(status == 200 and body["status"] == "PROVIDER_APPROVED" and body["completed"] is False,
               "failed local completion keeps the provider approval")
        expect(status_of(reservation) == "REFUND_PENDING"
               and sql(f"SELECT invalidated_at IS NULL FROM tickets WHERE reservation_id='{reservation}'") == "t",
               "failed completion rolls back reservation and ticket together")
        status, body = refund(owner, payment, "retry-refund")
        expect(status == 200 and body["status"] == "COMPLETED" and status_of(reservation) == "REFUNDED"
               and rows("refunds", reservation) == "1", "the same request completes the refund without a new one")
    print("Member 4 application-server integration checks passed.", flush=True)
