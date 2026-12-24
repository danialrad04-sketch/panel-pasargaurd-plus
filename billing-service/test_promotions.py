"""Synthetic prices, billing lifecycle and mobile storefront coverage."""
import os
import shutil
from uuid import uuid4

import pytest

from test_subscription import ORIGIN, PAY, TOKEN, main

pytest_plugins = ["test_subscription"]

API = "/admin/api/promotions"


def login(client):
    response = client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                           data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    assert response.status_code == 303
    return response.cookies[main.ADMIN_COOKIE]


def test_prices_and_sales(service, monkeypatch):
    client, _ = service
    assert client.get(API).status_code == 401
    login(client)
    current = main.now()
    monkeypatch.setattr(main, "now", lambda: current)
    plan = client.get(API).json()["plans"][0]
    offer = dict(plan_id=plan["id"], revision=plan["revision"], title_fa="ویژه", title_en="Sale",
                 price_toman=plan["price"] - 2000, start_ms=current + 1, end_ms=current + 1000)
    assert client.post(API, json=offer).status_code == 403
    assert client.post(API, headers=ORIGIN, json=dict(offer, revision="a"*64)).status_code == 409
    assert client.post(API, headers=ORIGIN, json=dict(offer, price_toman=plan["price"])).status_code == 422
    promo = client.post(API, headers=ORIGIN, json=offer).json()["id"]
    assert client.post(API, headers=ORIGIN, json=offer).json()["detail"] == "PROMO_OVERLAP"
    assert client.get(API).json()["campaigns"][0]["status"] == "scheduled"

    def first():
        return client.get("/v1/billing/plans", headers=TOKEN).json()["plans"][0]

    assert first()["price_toman"] == plan["price"]
    current += 1
    discounted = first()
    assert discounted["price_toman"] == offer["price_toman"]
    assert discounted["old_price_toman"] == plan["price"]
    assert discounted["campaign_id"] == promo
    catalog = client.get("/admin/api/catalog").json()
    assert catalog["plans"][0]["price_toman"] == plan["price"]
    assert catalog["current_prices"][plan["id"]] == offer["price_toman"]
    assert catalog["amount_capacity"][str(offer["price_toman"])] == 1000
    assert f'data-price="{offer["price_toman"]}"' in client.get("/").text
    order_url = "/v1/billing/orders"
    headers = {**TOKEN, "Idempotency-Key": str(uuid4())}
    body = dict(plan_id=plan["id"], expected_price_toman=discounted["price_toman"],
                expected_offer_revision=discounted["offer_revision"])
    response = client.post(order_url, headers=headers, json=body)
    assert response.status_code == 200
    current = offer["end_ms"]
    assert first()["price_toman"] == plan["price"]
    assert client.post(order_url, headers=headers, json=body).json() == response.json()
    headers["Idempotency-Key"] = str(uuid4())
    assert client.post(order_url, headers=headers, json=body).json()["detail"] == "PRICE_CHANGED"
    with main.transaction() as db:
        main.decide(db, response.json()["id"], "APPROVED", "ADMIN_MATCHED")
    report = client.get(API + "?days=7").json()
    assert report["campaigns"][0]["status"] == "ended"
    assert len(report["sales"]) == 1
    row = report["sales"][0]
    assert row["promo"] == promo and row["paid"] == 1 and row["orders"] == 1
    assert row["value_toman"] == offer["price_toman"] and row["savings_toman"] == 2000


def test_manage_and_compare_on_mobile(service):
    playwright = pytest.importorskip("playwright.sync_api")
    client, _ = service
    cookie = login(client)
    client.cookies.clear()
    errors = []

    def serve(route):
        req = route.request
        assert req.url.startswith(PAY + "/")
        result = client.request(req.method, req.url, headers=req.all_headers(), content=req.post_data_buffer,
                                follow_redirects=False)
        client.cookies.clear()
        route.fulfill(status=result.status_code, headers=dict(result.headers), body=result.content)

    with playwright.sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which("chromium"))
        page = browser.new_page(viewport={"width": 390, "height": 800})
        page.route("**/*", serve)
        page.set_default_timeout(5000)
        page.on("pageerror", lambda error: errors.append(str(error)))
        page.context.add_cookies([{"name": main.ADMIN_COOKIE, "value": cookie, "url": PAY, "secure": True}])
        page.goto(PAY + "/admin#promotions")
        page.locator("#promo-submit:enabled").wait_for()
        page.locator("#promo-presets button").first.click()
        page.click("#promo-submit")
        page.locator('#promo-list [data-status="active"]').wait_for()
        page.goto(PAY + "/")
        page.locator("#finder").wait_for()
        assert page.locator("article[data-end]:not([data-end='0'])").count() == 1
        page.fill("#budget", "۱٬۰۰۰")
        page.locator("#no-plans").wait_for()
        page.click("#reset")
        page.locator(".card-tools button:first-child").first.click()
        page.reload()
        page.click("#saved")
        assert page.locator("article:visible").count() == 1
        page.click("#reset")
        compare = page.locator(".card-tools button:last-child")
        compare.nth(0).click()
        compare.nth(1).click()
        page.click("#compare-open")
        assert page.locator("#comparison table a").count() == 2
        assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth")
        page.goto(PAY + "/admin#promotions")
        page.once("dialog", lambda dialog: dialog.accept())
        page.click("#promo-list article button")
        page.locator('#promo-list [data-status="cancelled"]').wait_for()
        assert not errors
        browser.close()


def test_report_excludes_sandbox_and_credited_renewals(service):
    client, _ = service
    login(client)
    now = main.now()
    with main.transaction() as db:
        db.execute("INSERT INTO customer_accounts VALUES ('demo','test@example.org','-',1)")
        basic = dict(plan_id="p", plan_title_fa="پلن", payment_method="ONLINE_GATEWAY", base_price_toman=2000,
                     purchased_plan={"duration_days": 30}, activation_started_at_ms=now-1000)
        renewal = dict(basic, renewal_target=main.provisioning.panel_username("initial"))
        start = now-31*86400000
        rows = [("initial", basic), ("sandbox", dict(basic, gateway_sandbox=True)),
                ("current", renewal), ("consumed", dict(renewal, activation_started_at_ms=start))]
        for i, (order_id, details) in enumerate(rows):
            db.execute("INSERT INTO orders VALUES (?,?,?,?,'APPROVED',?,?,?)",
                       (order_id, "demo", order_id, -1-i, details["activation_started_at_ms"], now,
                        main.json.dumps(details)))
        db.execute("INSERT INTO customer_refunds VALUES ('initial','demo',?,?,1,3000,?)", (now, now, now))
        db.execute("INSERT INTO wallet_entries VALUES ('initial','demo',3000,?)", (now,))
    sales = client.get(API + "?days=90").json()["sales"]
    assert len(sales) == 1
    assert (sales[0]["orders"], sales[0]["refunded"], sales[0]["paid"], sales[0]["value_toman"]) == (3, 2, 1, 2000)


def test_reward_quote_reservation_and_replay(service):
    client, _ = service
    api = "/admin/api/rewards"
    quote = "/v1/billing/discounts/validate"
    orders = "/v1/billing/orders"
    assert client.get(api).status_code == 401
    login(client)
    rule = dict(code="SUMMIT76", percent=20, min_orders=0, max_uses=1)
    assert client.post(api, json=rule).status_code == 403
    assert client.post(api, json=rule, headers=ORIGIN).status_code == 201
    plan = client.get("/v1/billing/plans", headers=TOKEN).json()["plans"][0]
    query = dict(plan_id=plan["id"], code="summit76")
    amount = client.post(quote, headers=TOKEN, json=query).json()["discount_amount_toman"]
    assert amount == plan["price_toman"] // 5
    headers = {**TOKEN, "Idempotency-Key": str(uuid4())}
    order = dict(plan_id=plan["id"], discount_code=rule["code"], expected_price_toman=1)
    assert client.post(orders, headers=headers, json=order).status_code == 409
    order["expected_price_toman"] = plan["price_toman"] - amount
    first = client.post(orders, headers=headers, json=order)
    assert first.status_code == 200
    assert client.post(orders, headers=headers, json=order).json() == first.json()
    assert not client.post(quote, headers=TOKEN, json=query).json()["valid"]
    assert client.post(api + "/SUMMIT76/stop", headers=ORIGIN).status_code == 204
    assert client.get(api).json() == []
