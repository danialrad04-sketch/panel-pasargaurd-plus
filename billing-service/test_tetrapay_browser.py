"""Verify what existing billing pages show for an Android TetraPay order."""
import json
import os
import shutil

import pytest

from test_subscription import ORIGIN, PAY, main

pytest_plugins = ["test_subscription"]


def test_tetrapay_orders_in_existing_web_surfaces(service, monkeypatch):
    playwright = pytest.importorskip("playwright.sync_api")
    client, _account = service
    password = "fictional-test-password"
    customer_id = "gateway-ui"
    gateway_id = "b" * 32
    sample_id = "c" * 32
    activation_id = "d" * 32
    card_id = "e" * 32
    details = {
        "subscriber": "demo",
        "plan_title_fa": "پلن آزمایشی",
        "payment_method": "ONLINE_GATEWAY",
        "base_price_toman": 125_000,
        "gateway_sandbox": False,
    }
    current = main.now()
    rows = [
        (gateway_id, main.secret_digest("demo"), "gateway-ui", -1, "PENDING_REVIEW",
         current + 1, current + 60000, json.dumps(details)),
        (sample_id, main.account_owner(customer_id), "gateway-test-ui", -2, "APPROVED",
         current, current + 60000, json.dumps({**details, "gateway_sandbox": True, "new_subscription": True})),
        (activation_id, "fixture-live", "gateway-live", -3, "APPROVED",
         current, current + 60000, json.dumps(details)),
        (card_id, main.secret_digest("demo"), "card-ui", 125_001, "AWAITING_RECEIPT",
         current, current + 60000, json.dumps({
             **details, "plan_title_fa": "نمونه کارت‌به‌کارت", "payment_method": "CARD_TO_CARD",
             "destination_card": {"card_number": "0000000000000000", "holder_name_fa": "آزمایشی", "bank_name_fa": "آزمایشی"},
         })),
    ]
    with main.transaction() as db:
        db.execute("INSERT INTO customer_accounts VALUES (?, ?, ?, ?)",
                   (customer_id, "gatewayui@gmail.com", main.customer_accounts.password_hash(password), current))
        db.executemany("INSERT INTO orders VALUES (?,?,?,?,?,?,?,?)", rows)
        db.execute("INSERT INTO provisioning_jobs (order_id,next_run) VALUES (?,?)", (activation_id, current))
        db.execute("INSERT INTO decisions (order_id,decision,timestamp) VALUES (?, ?, ?)",
                   (sample_id, "TETRAPAY_TEST_PAID", current))
    login = client.post("/admin/login", headers=ORIGIN, follow_redirects=False,
                        data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
    cookie = login.cookies[main.ADMIN_COOKIE]
    queue = client.get("/admin/api/operations").json()
    assert queue["counts"].get("receipt", 0) == 0
    assert any(item["id"] == activation_id and item["amount"] == 125_000 for item in queue["items"])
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
        page.goto(PAY + "/renew")
        page.fill("#subscription", "synthetic123")
        page.click("#signin-form button[type=submit]")
        page.locator("#order #status", has_text="در انتظار تأیید تتراپی").wait_for()
        assert page.locator("#gateway-method").inner_text() == "درگاه تتراپی"
        assert not page.locator("#payment-details").is_visible()
        assert not page.locator("#receipt-panel").is_visible()
        page.get_by_role("button", name="نمونه کارت‌به‌کارت", exact=False).click()
        page.locator("#payment-details").wait_for()
        assert page.locator("#receipt-panel").is_visible()
        assert not page.locator("#gateway-method-row").is_visible()

        page.goto(PAY + "/customer")
        page.fill("#email", "gatewayui@gmail.com")
        page.fill("#password", password)
        page.click("#submit-login")
        page.locator("#orders").get_by_text("پرداخت آزمایشی تأیید شد", exact=True).wait_for()
        assert not page.locator("#orders").get_by_role("button", name="دریافت لینک").count()
        assert not page.locator("#orders").get_by_text("کپی شماره کارت").count()

        page.context.add_cookies([{"name": main.ADMIN_COOKIE, "value": cookie, "url": PAY, "secure": True}])
        page.goto(PAY + "/admin#orders")
        row = page.get_by_role("row").filter(has_text="در انتظار تأیید تتراپی")
        row.get_by_role("button", name="جزئیات").click()
        dialog = page.locator("#order-dialog")
        dialog.get_by_role("heading", name="تأیید درگاه").wait_for()
        assert not dialog.locator(".order-decisions").count()
        assert not dialog.get_by_text("کارت مقصد هنگام ثبت").count()
        page.keyboard.press("Escape")
        dialog.wait_for(state="hidden")

        page.goto(PAY + "/admin#settings")
        page.locator('.settings-menu a[href="#tetrapay"]').click()
        page.wait_for_url(PAY + "/admin#tetrapay")
        page.get_by_text("تنظیم نشده", exact=True).wait_for()
        assert page.locator("#tetrapay-enabled").inner_text() == "غیرفعال"

        assert page.locator("#tetra-addresses input").nth(1).input_value() == PAY + main.TETRAPAY_RETURN_PATH
        page.fill("#tetra-api", "tp_live_synthetic-testing-key")
        page.fill("#tetra-secret", "whsec_fictional-test-secret")
        page.click("#tetra-save")
        page.get_by_text("تنظیم شده", exact=True).wait_for()
        assert page.input_value("#tetra-api") == page.input_value("#tetra-secret") == ""
        assert not main.gateway_config().enabled
        page.on("dialog", lambda prompt: prompt.accept())
        page.select_option("#tetra-env", "live")
        page.click("#tetra-activate")
        page.locator("#tetrapay-enabled[data-live]").wait_for()
        assert main.gateway_config().mode == "live" and main.gateway_config().enabled
        page.reload()
        page.click("#tetra-disable")
        page.locator("#tetrapay-enabled", has_text="غیرفعال").wait_for()
        assert not main.gateway_config().enabled
        page.select_option("#tetra-env", "sandbox")
        page.click("#tetra-activate")
        page.locator("#tetra-disable").wait_for()
        assert main.gateway_config().enabled and main.gateway_config().mode == "sandbox"
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        monkeypatch.delenv("DESTINATION_CARD")
        page.goto(PAY + "/renew")
        page.fill("#subscription", "synthetic123")
        page.click("#signin-form button[type=submit]")
        page.locator("#web-checkout-help").wait_for()
        assert not page.locator("#plan-form").is_visible()
        page.goto(PAY + "/customer")
        page.locator("#web-checkout-help").wait_for()
        assert not page.locator("#purchase").is_visible()
        assert not errors
        browser.close()
