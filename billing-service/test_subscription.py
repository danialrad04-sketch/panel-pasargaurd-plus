"""Run from billing-service using pytest with httpx and the service dependencies."""
import hashlib
import io
import os
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from PIL import Image

import main

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE / "panel-addon"))
import attach

PAY = "https://payment.test"
PANEL = "https://panel.test:8443"
TOKEN = {"X-Subscription-Token": "synthetic123"}
ORIGIN = {"Origin": PAY, "Accept": "application/json"}


@pytest.fixture
def service(tmp_path, monkeypatch):
    for key in ("ADMIN_PASSWORD", "SMS_WEBHOOK_SECRET", "BILLING_KEY"):
        monkeypatch.setenv(key, uuid4().hex)
    monkeypatch.delenv("PANEL_PUBLIC_URL", raising=False)
    monkeypatch.setenv("PANEL_URL", PANEL)
    monkeypatch.setenv("BILLING_PUBLIC_URL", PAY)
    monkeypatch.setenv("BILLING_DB", str(tmp_path / "test.db"))
    monkeypatch.setenv("BILLING_PLANS", str(HERE.parent / "android-client/app/src/main/assets/plans_config.json"))
    monkeypatch.setenv("DESTINATION_CARD", "0" * 16)
    monkeypatch.setenv("SMS_ACCOUNT", "")
    main.initialize()
    account = {"username": "demo", "status": "expired", "data_limit": 100, "used_traffic": 50}
    monkeypatch.setattr(main, "provision_config", lambda: ("test", [1]))
    monkeypatch.setattr(main.provisioning, "renewal_account", lambda name, config: account.copy())

    def update(path, key, *, method, payload):
        assert method == "PUT" and path.endswith("/demo")
        account.update(payload)

    monkeypatch.setattr(main.provisioning, "panel_request", update)

    class Panel:
        def open(self, request, timeout):
            assert request.full_url.startswith(PANEL + "/sub/")
            name = "demo" if "/synthetic123/" in request.full_url else "other"
            return io.BytesIO(main.json.dumps({"username": name}).encode())

    monkeypatch.setattr(main, "build_opener", lambda *_: Panel())
    return TestClient(main.app, base_url=PAY), account


def test_template():
    html = "<body>original\r\n</body>"
    result = attach.render(html, PAY)
    assert attach.render(result, PAY) == result
    assert attach.render(result, None) == html
    assert PAY not in attach.render(result, "https://another.test")
    for url in ["http://test", "https://x/evil", 'https://x"']:
        with pytest.raises(ValueError):
            attach.render(html, url)


def test_embedding(service, monkeypatch):
    client, _ = service
    for route in ["/", "/customer", "/admin/login"]:
        assert "frame-ancestors 'none'" in client.get(route).headers["content-security-policy"]
    response = client.get("/subscription")
    assert f"frame-ancestors {PANEL};" in response.headers["content-security-policy"]
    assert f'content="{PANEL}"' in response.text
    assert response.headers["cache-control"] == "no-store"
    monkeypatch.setenv("PANEL_PUBLIC_URL", "https://another.test:443")
    assert 'content="https://another.test"' in client.get("/subscription").text
    monkeypatch.setenv("PANEL_PUBLIC_URL", "https://x; script-src *")
    assert client.get("/subscription").status_code == 503
    assert client.get("/v1/billing/plans", headers={**TOKEN, "X-Require-Customer": "1"}).status_code == 401


def test_renewal(service):
    client, account = service
    url = "/v1/billing/orders"
    plan = client.get("/v1/billing/plans", headers=TOKEN).json()["plans"][0]
    headers = {**TOKEN, "Idempotency-Key": str(uuid4())}
    body = {"plan_id": plan["id"], "final_price_toman": 1}
    order = client.post(url, headers=headers, json=body).json()
    assert order["final_price_toman"] == plan["price_toman"]
    assert client.post(url, headers=headers, json=body).json() == order
    assert client.post(url, headers=headers, json={"plan_id": "changed"}).status_code == 409
    target = url + "/" + order["id"]
    assert client.get(target, headers={"X-Subscription-Token": "someoneelse"}).status_code == 404
    receipt = target + "/receipt"
    assert client.post(receipt, headers=TOKEN, files={"receipt_image": b"invalid"}).status_code == 400
    image = io.BytesIO()
    Image.new("RGB", (10, 10)).save(image, "JPEG")
    for _ in range(2):
        result = client.post(receipt, headers=TOKEN, files={"receipt_image": image.getvalue()})
        assert result.json()["status"] == "PENDING_REVIEW"
    review = "/admin/orders/" + order["id"]

    def approve(_):
        return client.post(review, headers=ORIGIN, data={"decision": "APPROVED"}).status_code

    assert approve(None) == 401
    client.post("/admin/login", headers=ORIGIN, data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    with ThreadPoolExecutor(2) as pool:
        assert sorted(pool.map(approve, range(2))) == [204, 409]
    assert client.get(target, headers=TOKEN).json()["activation_status"] == "PENDING"
    main.process_provisioning_job()
    main.process_provisioning_job()
    assert account["status"] == "active" and account["expire"]
    assert account["data_limit"] == 100 + plan["data_limit_gb"] * 1024**3
    assert client.get(target, headers=TOKEN).json()["activation_status"] == "READY"


def test_wallet_price_and_owner(service):
    client, _ = service
    password = "test-customer-password"
    with main.transaction() as db:
        db.execute("INSERT INTO customer_accounts VALUES (?, ?, ?, ?)",
                   ("demo", "demo@gmail.com", main.customer_accounts.password_hash(password), main.now()))
        db.execute("INSERT INTO orders VALUES ('old','demo','old',42,'APPROVED',1,2,'{}')")
        db.execute("INSERT INTO customer_refunds VALUES ('old','demo',1,2,1,10000000,3)")
        db.execute("INSERT INTO wallet_entries VALUES ('old','demo',10000000,3)")
    login = client.post("/v1/customer/login", headers=ORIGIN, json={"email": "demo@gmail.com", "password": password})
    assert login.status_code == 204
    url = "/v1/billing/orders"
    plan = client.get("/v1/billing/plans").json()["plans"][0]
    headers = {**ORIGIN, **TOKEN, "Idempotency-Key": str(uuid4()), "X-Require-Customer": "1"}
    body = {"plan_id": plan["id"], "payment_method": "WALLET", "expected_price_toman": 1}
    assert client.post(url, headers=headers, json=body).json()["detail"] == "PRICE_CHANGED"
    body["expected_price_toman"] = plan["price_toman"]
    assert client.post(url, headers={**headers, "Origin": PANEL}, json=body).status_code == 403
    order = client.post(url, headers=headers, json=body).json()
    assert order["activation_status"] == "PENDING"
    assert client.post(url, headers=headers, json=body).json() == order
    headers["X-Subscription-Token"] = "another"
    assert client.post(url, headers=headers, json=body).status_code == 409
    assert client.get("/v1/customer/wallet").json()["balance_toman"] == 10000000 - plan["price_toman"]


def test_storefront_settings_follow_admin_changes_without_changing_plans(service):
    client, _ = service
    plans_url = "/v1/billing/plans"
    admin_url = "/admin/api/android-storefront"
    before = client.get(plans_url, headers=TOKEN)
    assert before.status_code == 200
    defaults = before.json()["storefront"]
    assert defaults == main.StorefrontConfig().model_dump()
    plans = before.json()["plans"]
    featured = plans[0]["id"]
    settings = {
        **defaults,
        "title_fa": "  فروشگاه تمدید  ",
        "title_en": "Renewal shop",
        "layout": "GRID",
        "featured_plan_id": featured,
        "show_unit_prices": False,
        "show_compare": False,
        "faq": [{
            "question_fa": "تمدید چگونه انجام می‌شود؟",
            "question_en": "How does renewal work?",
            "answer_fa": "پس از تأیید پرداخت، تمدید انجام می‌شود.",
            "answer_en": "Renewal follows payment confirmation.",
        }],
    }
    assert client.get(admin_url).status_code == 401
    assert client.put(admin_url, headers=ORIGIN, json=settings).status_code == 401
    login = client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                        data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    assert login.status_code == 303
    assert client.put(admin_url, headers={**ORIGIN, "Origin": PANEL}, json=settings).status_code == 403
    assert client.put(admin_url, headers=ORIGIN, json={**settings, "layout": "unknown"}).status_code == 422
    assert client.put(admin_url, headers=ORIGIN, json={**settings, "show_compare": "false"}).status_code == 422
    assert client.put(admin_url, headers=ORIGIN, json={**settings, "faq": settings["faq"] * 9}).status_code == 422
    unavailable = client.put(admin_url, headers=ORIGIN, json={**settings, "featured_plan_id": "unavailable"})
    assert (unavailable.status_code, unavailable.json()["detail"]) == (422, "STOREFRONT_PLAN_NOT_OFFERED")
    assert client.get(admin_url).json() == defaults
    assert client.put(admin_url, headers=ORIGIN, json=settings).status_code == 204
    settings["title_fa"] = settings["title_fa"].strip()
    # Startup on an existing database leaves the saved storefront intact.
    main.initialize()
    assert client.get(admin_url).json() == settings
    public = client.get(plans_url, headers=TOKEN)
    assert public.headers["cache-control"] == "no-store"
    assert public.json() == {**before.json(), "storefront": settings}
    with main.transaction(write=False) as db:
        assert db.execute("SELECT action FROM admin_activity").fetchall()[-1]["action"] == "ANDROID_STOREFRONT_UPDATED"

    hidden = {**plans[0], "visible": False}
    del hidden["id"]
    assert client.put(f"/admin/api/catalog/{featured}", headers=ORIGIN, json=hidden).status_code == 204
    public = client.get(plans_url, headers=TOKEN).json()
    assert public["storefront"]["featured_plan_id"] is None
    assert featured not in [plan["id"] for plan in public["plans"]]
    assert f"/customer?plan={featured}" not in client.get("/").text
    assert client.get(admin_url).json()["featured_plan_id"] == featured


def test_card_order_rejects_stale_price_and_preserves_a_replay(service):
    client, _ = service
    orders_url = "/v1/billing/orders"
    plan = client.get("/v1/billing/plans", headers=TOKEN).json()["plans"][0]
    body = {"plan_id": plan["id"], "expected_price_toman": plan["price_toman"]}
    headers = {**TOKEN, "Idempotency-Key": str(uuid4())}
    created = client.post(orders_url, headers=headers, json=body)
    assert created.status_code == 200
    login = client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                        data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    assert login.status_code == 303
    update = {**plan, "price_toman": plan["price_toman"] + 2000, "old_price_toman": None}
    del update["id"]
    assert client.put(f"/admin/api/catalog/{plan['id']}", headers=ORIGIN, json=update).status_code == 204
    assert client.post(orders_url, headers=headers, json=body).json() == created.json()

    headers["Idempotency-Key"] = str(uuid4())
    stale = client.post(orders_url, headers=headers, json=body)
    assert (stale.status_code, stale.json()["detail"]) == (409, "PRICE_CHANGED")
    assert len(client.get(orders_url, headers=TOKEN).json()["orders"]) == 1
    updated = client.post(orders_url, headers=headers, json={**body, "expected_price_toman": update["price_toman"]})
    assert updated.status_code == 200
    assert updated.json()["base_price_toman"] == update["price_toman"]


def test_card_order_rejects_stale_terms_at_the_same_price(service):
    client, _ = service
    plans_url = "/v1/billing/plans"
    original = client.get(plans_url, headers=TOKEN).json()["plans"][0]
    login = client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                        data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    assert login.status_code == 303
    update = {**original, "duration_days": original["duration_days"] + 10}
    for key in ("id", "offer_revision"):
        del update[key]
    assert client.put(f"/admin/api/catalog/{original['id']}", headers=ORIGIN, json=update).status_code == 204

    current = client.get(plans_url, headers=TOKEN).json()["plans"][0]
    assert current["offer_revision"] != original["offer_revision"]
    headers = {**TOKEN, "Idempotency-Key": str(uuid4())}
    body = {"plan_id": original["id"], "expected_price_toman": original["price_toman"],
            "expected_offer_revision": original["offer_revision"]}
    stale = client.post("/v1/billing/orders", headers=headers, json=body)
    assert (stale.status_code, stale.json()["detail"]) == (409, "OFFER_CHANGED")
    assert client.get("/v1/billing/orders", headers=TOKEN).json()["orders"] == []
    accepted = client.post("/v1/billing/orders", headers=headers,
                           json={**body, "expected_offer_revision": current["offer_revision"]})
    assert accepted.status_code == 200


@pytest.mark.parametrize("route", ["/", "/renew", "/subscription", "/customer"])
def test_customer_page_asset_versions(service, route):
    client, _ = service
    page = client.get(route)
    assert page.headers["cache-control"] == "no-store"
    names = ["checkout.css", "customer.css", "checkout.gateway.js", "customer.js"] if route == "/customer" else ["checkout.css", "checkout.gateway.js", "checkout.js"]
    if route == "/":
        names = ["store.css", "store.js"]
    for name in names:
        revision = hashlib.sha256((HERE / "web" / name).read_bytes()).hexdigest()[:16]
        url = f"/{name}?v={revision}"
        assert f'"{url}"' in page.text
        assert f'"/{name}"' not in page.text
        asset = client.get(url)
        assert asset.headers["cache-control"] == "no-store"
        assert hashlib.sha256(asset.content).hexdigest()[:16] == revision


def test_public_store(service):
    client, _ = service
    page = client.get("/")
    assert page.status_code == 200 and "۰" in page.text
    assert "0" * 16 not in page.text
    assert "/customer?plan=renew_1m_50g" in page.text
    card = main.store_card(dict(id="a&b", title_fa="<script>", duration_days=30, price_toman=100,
                                features_fa=["<img>"]), True)
    assert "<script>" not in card and "<img>" not in card and "?plan=a%26b" in card
