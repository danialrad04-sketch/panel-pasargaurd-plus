"""Integration tests with synthetic SQLite orders and simulated TetraPay v1."""
import hashlib
import hmac
import json
import os
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
import test_subscription
import tetrapay
from test_subscription import ORIGIN, PAY, TOKEN

import main

service = test_subscription.service

ORDERS = "/v1/billing/orders"
PROVIDER_TOKEN = "mock-pay-01"
GUEST = {"X-Purchase-Token": "a" * 64}


@pytest.fixture
def gateway(service, monkeypatch):
    client, account = service
    monkeypatch.setenv("TETRAPAY_ENABLED", "true")
    monkeypatch.setenv("TETRAPAY_MODE", "live")
    monkeypatch.setenv("TETRAPAY_API_KEY", "synthetic-gateway-api-key")
    monkeypatch.setenv("TETRAPAY_WEBHOOK_SECRET", "whsec_synthetic-testing-key")
    monkeypatch.setattr(main.provisioning, "assert_available", lambda *args: None)
    held = {"status": "created", "creates": 0, "verifies": 0}

    def create(cfg, order_id, amount_rial, callback_url, webhook_url):
        held["creates"] += 1
        assert callback_url == PAY + main.TETRAPAY_RETURN_PATH
        assert webhook_url == PAY + main.TETRAPAY_WEBHOOK_PATH
        held.update(order_id=order_id, amount=str(amount_rial), payable_amount=str(amount_rial + 500))
        return {
            "token": PROVIDER_TOKEN,
            "payment_url": f"https://{tetrapay.PAYMENT_HOST[cfg.mode]}/pay/{PROVIDER_TOKEN}",
            "amount": held["amount"], "payable_amount": held["payable_amount"],
            "expires_at": (datetime.now(UTC) + timedelta(minutes=10)).isoformat(),
        }

    def verify(cfg, token):
        held["verifies"] += 1
        assert token == PROVIDER_TOKEN
        return payment_result(held)

    monkeypatch.setattr(tetrapay, "create", create)
    monkeypatch.setattr(tetrapay, "verify", verify)
    return client, account, held


def create_checkout(client, actor=TOKEN, key=None):
    plans = client.get("/v1/billing/plans", headers=actor)
    assert plans.status_code == 200
    plan = plans.json()["plans"][0]
    return client.post(ORDERS, headers={**actor, "Idempotency-Key": key or str(uuid4())}, json={
        "plan_id": plan["id"], "payment_method": "ONLINE_GATEWAY",
        "expected_price_toman": plan["price_toman"], "expected_offer_revision": plan["offer_revision"],
    })


def payment_result(held, **changes):
    return {
        "token": PROVIDER_TOKEN,
        "order_id": held["order_id"],
        "amount": held["amount"],
        "payable_amount": held["payable_amount"],
        "status": held["status"],
        "received_amount": held["payable_amount"] if held["status"] == "paid" else None,
        **changes,
    }


def send_event(client, event, *, invalid_signature=False, timestamp=None):
    payload = {"event": "payment.paid", "event_id": "test-notification-01", **event}
    raw = json.dumps(payload, separators=(",", ":")).encode()
    timestamp = int(time.time()) if timestamp is None else timestamp
    signature = hmac.new(tetrapay.config().webhook_secret.encode(), f"{timestamp}.".encode() + raw, hashlib.sha256)
    value = "0" * 64 if invalid_signature else signature.hexdigest()
    return client.post(main.TETRAPAY_WEBHOOK_PATH, content=raw, headers={
        "Content-Type": "application/json", "X-TetraPay-Event": "payment.paid",
        "X-TetraPay-Event-Id": payload["event_id"], "X-TetraPay-Signature": f"t={timestamp},v1={value}",
    })


def test_gateway_capability_and_owned_idempotent_start(gateway, monkeypatch):
    client, _, held = gateway
    assert client.get("/v1/billing/plans", headers=TOKEN).json()["payment_methods"] == ["CARD_TO_CARD", "ONLINE_GATEWAY"]
    key = str(uuid4())
    created = create_checkout(client, key=key)
    assert created.status_code == 200
    order = created.json()
    assert order["final_price_toman"] == order["base_price_toman"] > 0
    assert order["destination_card"]["card_number"] == ""
    assert create_checkout(client, key=key).json() == order
    path = f"{ORDERS}/{order['id']}/gateway"
    attacker = {"X-Subscription-Token": "someoneelse"}
    assert client.post(path, headers=attacker).status_code == 404
    assert client.post(path + "/verify", headers=attacker).status_code == 404

    staged = client.post(path, headers=TOKEN)
    assert staged.status_code == 200
    assert staged.json() == {"payment_url": f"https://tetrapay.online/pay/{PROVIDER_TOKEN}"}
    assert held["amount"] == str(order["base_price_toman"] * 10)
    assert client.post(path, headers=TOKEN).json() == staged.json()
    assert PROVIDER_TOKEN not in client.get(f"{ORDERS}/{order['id']}", headers=TOKEN).text
    assert held["creates"] == 1

    monkeypatch.setenv("TETRAPAY_ENABLED", "false")
    assert client.get("/v1/billing/plans", headers=TOKEN).json()["payment_methods"] == ["CARD_TO_CARD"]
    assert create_checkout(client).status_code == 503
    assert create_checkout(client, key=key).status_code == 200
    assert client.post(path, headers=TOKEN).status_code == 200

    held["status"] = "paid"
    paid = client.post(path + "/verify", headers=TOKEN)
    assert paid.status_code == 200
    assert paid.json()["status"] == "APPROVED"


def test_callback_ignores_url_status_and_signed_payment_settles_once(gateway):
    client, _, held = gateway
    order = create_checkout(client).json()
    path = f"{ORDERS}/{order['id']}"
    assert client.post(path + "/gateway", headers=TOKEN).status_code == 200
    # A browser's paid query parameter cannot change the approved status.
    returned = client.get(main.TETRAPAY_RETURN_PATH, params={"token": PROVIDER_TOKEN, "status": "paid"})
    assert returned.status_code == 200
    assert returned.headers["cache-control"] == "no-store"
    assert f"pasarguardvpn://payment/callback?order_id={order['id']}" in returned.text
    assert PROVIDER_TOKEN not in returned.text
    assert client.get(path, headers=TOKEN).json()["status"] == "AWAITING_RECEIPT"
    held["status"] = "paid"

    assert send_event(client, payment_result(held), invalid_signature=True).status_code == 401
    assert send_event(client, payment_result(held), timestamp=int(time.time()) - 301).status_code == 401
    assert send_event(client, payment_result(held, amount="1")).status_code == 409
    assert send_event(client, payment_result(held, currency="USD")).status_code == 409
    assert send_event(client, payment_result(held, received_amount=held["amount"], partial=True)).status_code == 409
    assert client.get(path, headers=TOKEN).json()["status"] == "AWAITING_RECEIPT"

    with main.transaction() as db:
        # A paid receipt can be delivered after the browser link expires.
        db.execute("UPDATE orders SET expires=? WHERE id=?", (main.now() - 1, order["id"]))
        db.execute("UPDATE tetrapay_payments SET verify_after=0 WHERE order_id=?", (order["id"],))
    with ThreadPoolExecutor(max_workers=2) as executor:
        verify = executor.submit(client.post, path + "/gateway/verify", headers=TOKEN)
        webhook = executor.submit(send_event, client, payment_result(held))
        assert verify.result().status_code == 200
        assert webhook.result().status_code == 204
    assert send_event(client, payment_result(held)).status_code == 204
    paid = client.get(path, headers=TOKEN).json()
    assert paid["status"] == "APPROVED"
    assert paid["activation_status"] == "PENDING"
    assert paid["final_price_toman"] == paid["base_price_toman"]
    with main.transaction(write=False) as db:
        assert db.execute("SELECT COUNT(*) FROM provisioning_jobs WHERE order_id=?", (order["id"],)).fetchone()[0] == 1
        assert db.execute("SELECT COUNT(*) FROM decisions WHERE order_id=?", (order["id"],)).fetchone()[0] == 1


def test_sandbox_pays_without_real_fulfillment_and_pending_expires(gateway, monkeypatch):
    client, _, held = gateway
    monkeypatch.setenv("TETRAPAY_MODE", "sandbox")
    order = create_checkout(client, actor=GUEST).json()
    path = f"{ORDERS}/{order['id']}"
    assert order["gateway_sandbox"] and not order["new_subscription"]
    assert client.post(path + "/gateway", headers=GUEST).status_code == 200
    held["status"] = "pending"
    assert client.post(path + "/gateway/verify", headers=GUEST).json()["status"] == "PENDING_REVIEW"
    assert create_checkout(client, actor=GUEST).status_code == 429
    with main.transaction() as db:
        db.execute("UPDATE orders SET expires=? WHERE id=?", (main.now() - 1, order["id"]))
    assert create_checkout(client, actor=GUEST).status_code == 200
    held["status"] = "paid"
    assert send_event(client, payment_result(held)).status_code == 401
    assert send_event(client, payment_result(held, sandbox=True)).status_code == 204
    assert client.get(path, headers=GUEST).json()["status"] == "APPROVED"
    assert client.post(path + "/transfer-ticket", headers=GUEST).status_code == 404
    with main.transaction(write=False) as db:
        assert db.execute("SELECT COUNT(*) FROM provisioning_jobs").fetchone()[0] == 0
        assert db.execute("SELECT COUNT(*) FROM wallet_entries").fetchone()[0] == 0
        assert db.execute("SELECT decision FROM decisions").fetchone()[0] == "TETRAPAY_TEST_PAID"


def test_manual_card_operations_cannot_settle_gateway_orders(gateway):
    client, _, held = gateway
    order = create_checkout(client).json()
    path = f"{ORDERS}/{order['id']}"
    assert client.post(path + "/gateway", headers=TOKEN).status_code == 200
    held["status"] = "pending"
    assert client.post(path + "/gateway/verify", headers=TOKEN).json()["status"] == "PENDING_REVIEW"
    assert client.post(path + "/receipt", headers=TOKEN, data={"tracking_number": "102030"}).status_code == 409
    assert client.get("/admin/api/tetrapay/status").status_code == 401
    assert client.post("/admin/login", headers=ORIGIN, follow_redirects=False, data={
        "username": "admin", "password": os.environ["ADMIN_PASSWORD"],
    }).status_code == 303
    assert client.get("/admin/api/tetrapay/status").json() == {
        "configured": True, "enabled": True, "mode": "live", "website": PAY,
        "callback_url": PAY + main.TETRAPAY_RETURN_PATH, "webhook_url": PAY + main.TETRAPAY_WEBHOOK_PATH}
    assert client.get("/admin/api/orders", params={"status": "PENDING_REVIEW", "payment_method": "CARD_TO_CARD"}).json()["total"] == 0
    assert client.post(f"/admin/orders/{order['id']}", headers=ORIGIN, data={"decision": "APPROVED"}).status_code == 409
    assert client.get(path, headers=TOKEN).json()["status"] == "PENDING_REVIEW"


def test_gateway_catalog_and_checkout_can_operate_without_destination_card(gateway, monkeypatch):
    client, _, _ = gateway
    monkeypatch.delenv("DESTINATION_CARD")
    catalog = client.get("/v1/billing/plans", headers=TOKEN)
    assert catalog.status_code == 200
    assert catalog.json()["payment_methods"] == ["ONLINE_GATEWAY"]
    plan_id = catalog.json()["plans"][0]["id"]
    assert client.post(ORDERS, headers={**TOKEN, "Idempotency-Key": str(uuid4())}, json={
        "plan_id": plan_id, "payment_method": "CARD_TO_CARD",
    }).status_code == 503
    assert create_checkout(client).status_code == 200
    monkeypatch.setenv("TETRAPAY_ENABLED", "false")
    assert client.get("/v1/billing/plans", headers=TOKEN).status_code == 503


def test_private_gateway_settings(gateway):
    client, _, _ = gateway
    path = "/admin/api/tetrapay/settings"
    settings = {"mode": "live", "enabled": True, "api_key": "tp_live_synthetic-not-real",
                "webhook_secret": "whsec_synthetic-testing-secret"}
    assert client.put(path, headers=ORIGIN, json=settings).status_code == 401
    client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    assert client.put(path, json=settings).status_code == 403
    invalid = client.put(path, headers=ORIGIN, json=dict(settings, api_key="invalid"))
    assert invalid.status_code == 422 and settings["webhook_secret"] not in invalid.text
    assert client.put(path, headers=ORIGIN, json=settings).status_code == 204
    with main.transaction(write=False) as db:
        data = db.execute("SELECT payload FROM tetrapay_settings").fetchone()[0]
    status = client.get("/admin/api/tetrapay/status")
    for key in ["api_key", "webhook_secret"]:
        assert settings[key].encode() not in data and settings[key] not in status.text
    order = create_checkout(client).json()
    assert client.put(path, headers=ORIGIN, json=dict(settings, mode="sandbox")).status_code == 409
    assert client.put(path, headers=ORIGIN, json=dict(settings, api_key="", webhook_secret="", enabled=False)).status_code == 204
    assert main.gateway_config() == tetrapay.Config("live", settings["api_key"], settings["webhook_secret"], False)
    assert "ONLINE_GATEWAY" not in client.get("/v1/billing/plans", headers=TOKEN).json()["payment_methods"]
    assert client.post(f"{ORDERS}/{order['id']}/gateway", headers=TOKEN).status_code == 200


def test_sandbox_marker_cannot_settle_live_order(gateway, monkeypatch):
    client, _, held = gateway
    order = create_checkout(client).json()
    path = f"{ORDERS}/{order['id']}"
    assert client.post(path + "/gateway", headers=TOKEN).status_code == 200
    held["status"] = "paid"
    monkeypatch.setattr(tetrapay, "verify", lambda *_: payment_result(held, sandbox=True))
    assert client.post(path + "/gateway/verify", headers=TOKEN).status_code == 409
    assert client.get(path, headers=TOKEN).json()["status"] == "AWAITING_RECEIPT"


def test_scheduled_checks_survive_restart_and_settle_once(gateway, monkeypatch):
    client, _, held = gateway
    order_id = create_checkout(client).json()["id"]
    path = f"{ORDERS}/{order_id}"
    assert client.post(path + "/gateway", headers=TOKEN).status_code == 200
    assert client.get(path, headers=TOKEN).json()["verification_state"] == "GATEWAY_WAIT"
    endpoint = "/admin/api/verification"
    assert client.get(endpoint).status_code == 401
    assert client.post(f"{endpoint}/{order_id}/check", headers=ORIGIN).status_code == 401
    assert client.post("/admin/login", headers=ORIGIN, follow_redirects=False, data={
        "username": "admin", "password": os.environ["ADMIN_PASSWORD"],
    }).status_code == 303
    assert client.put(endpoint, json={"enabled": False}).status_code == 403
    assert client.put(endpoint, headers=ORIGIN, json={"enabled": False}).status_code == 204
    start = main.now()
    monkeypatch.setattr(main, "now", lambda: start + 35_000)
    main.initialize()
    main.process_verification_job()
    assert held["verifies"] == 0
    assert client.get(path, headers=TOKEN).json()["verification_state"] == "ON_DEMAND"
    assert client.put(endpoint, headers=ORIGIN, json={"enabled": True}).status_code == 204
    held["status"] = "pending"
    with ThreadPoolExecutor(max_workers=3) as pool:
        list(pool.map(lambda _: main.process_verification_job(), range(3)))
    assert held["verifies"] == 1
    assert client.get(path, headers=TOKEN).json()["status"] == "PENDING_REVIEW"
    dashboard = client.get(endpoint).json()
    assert dashboard["total"] == 1 and dashboard["queue"][0]["attempts"] == 1
    assert PROVIDER_TOKEN not in json.dumps(dashboard)
    assert client.post(f"{endpoint}/{order_id}/check", headers=ORIGIN).status_code == 429
    held["status"] = "paid"
    start += 31_000
    main.process_verification_job()
    approved = client.get(path, headers=TOKEN).json()
    assert approved["status"] == "APPROVED" and approved["verification_state"] == "GATEWAY_CONFIRMED"
    assert send_event(client, payment_result(held)).status_code == 204
    assert client.get(endpoint).json()["online_approved"] == 1
    assert client.get(endpoint).json()["total"] == 0
    with main.transaction(write=False) as db:
        assert db.execute("SELECT COUNT(*) FROM provisioning_jobs WHERE order_id=?", (order_id,)).fetchone()[0] == 1


def test_scheduled_failure_retries_but_partial_payment_needs_review(gateway, monkeypatch):
    client, _, held = gateway
    order_id = create_checkout(client).json()["id"]
    path = f"{ORDERS}/{order_id}"
    client.post(path + "/gateway", headers=TOKEN).raise_for_status()
    current = main.now() + 31_000
    monkeypatch.setattr(main, "now", lambda: current)

    def offline(*args):
        raise tetrapay.TetraPayError("test outage")

    monkeypatch.setattr(tetrapay, "verify", offline)
    main.process_verification_job()
    assert client.get(path, headers=TOKEN).json()["verification_state"] == "GATEWAY_RETRY"
    current += 31_000
    held["status"] = "paid"
    monkeypatch.setattr(tetrapay, "verify", lambda *_: payment_result(held, partial=True))
    main.process_verification_job()
    order = client.get(path, headers=TOKEN).json()
    assert order["verification_state"] == "REVIEW" and order["status"] != "APPROVED"
    current += 120_000
    with main.transaction(write=False) as db:
        assert main.payment_checks.due(db, current) is None
        assert not db.execute("SELECT 1 FROM provisioning_jobs").fetchone()


def test_unresolved_outage_stays_visible_until_verified(gateway, monkeypatch):
    client, _, held = gateway
    order_id = create_checkout(client).json()["id"]
    path = f"{ORDERS}/{order_id}"
    client.post(path + "/gateway", headers=TOKEN).raise_for_status()
    current = main.now() + 31_000
    monkeypatch.setattr(main, "now", lambda: current)

    def offline(*args):
        raise tetrapay.TetraPayError("test outage")

    monkeypatch.setattr(tetrapay, "verify", offline)
    main.process_verification_job()
    current += 30 * main.MINUTE_MS
    assert client.post("/admin/login", headers=ORIGIN, follow_redirects=False, data={
        "username": "admin", "password": os.environ["ADMIN_PASSWORD"],
    }).status_code == 303
    endpoint = "/admin/api/verification"
    assert client.get(endpoint).json()["reviews"] == 1
    monkeypatch.setattr(tetrapay, "verify", lambda *_: payment_result(held))
    held["status"] = "paid"
    assert client.post(f"{endpoint}/{order_id}/check", headers=ORIGIN).status_code == 204
    assert client.get(endpoint).json()["total"] == 0
    assert client.get(path, headers=TOKEN).json()["status"] == "APPROVED"


def test_bank_notification_not_receipt_supplies_confirmation(service, monkeypatch):
    client, _ = service
    monkeypatch.setenv("SMS_FORMAT", "account")
    monkeypatch.setenv("SMS_ACCOUNT", "1234")
    plan = client.get("/v1/billing/plans", headers=TOKEN).json()["plans"][0]
    order = client.post(ORDERS, headers={**TOKEN, "Idempotency-Key": str(uuid4())},
                        json={"plan_id": plan["id"]}).json()
    assert order["verification_state"] == "BANK_WAIT"
    path = f"{ORDERS}/{order['id']}"
    receipt = client.post(path + "/receipt", headers=TOKEN, data={"tracking_number": "123456"})
    assert receipt.json()["status"] == "PENDING_REVIEW"
    webhook = "/web/shop/payments/card-deposit/webhook"
    headers = {"X-Webhook-Secret": os.environ["SMS_WEBHOOK_SECRET"]}
    text = f"حساب: 1234\nواریز: {order['final_price_toman'] * 10} ریال"
    assert client.post(webhook, json={"text": text}).status_code == 401
    assert client.post(webhook, headers=headers, json={"text": text}).json()["result"] == "matched"
    assert client.post(webhook, headers=headers, json={"text": text}).json()["result"] == "duplicate"
    assert client.get(path, headers=TOKEN).json()["verification_state"] == "BANK_CONFIRMED"
