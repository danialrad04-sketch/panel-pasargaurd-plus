"""Optional Chromium end-to-end smoke test. All requests stay in the test process."""
import os
import shutil

import pytest
from test_subscription import ORIGIN, PANEL, PAY, attach, main

pytest_plugins = ["test_subscription"]


def test_browser(service):
    playwright = pytest.importorskip("playwright.sync_api")
    client, _account = service
    password = "fictional-test-password"
    with main.transaction() as db:
        db.execute("INSERT INTO customer_accounts VALUES (?, ?, ?, ?)",
                   ("demo", "demo@gmail.com", main.customer_accounts.password_hash(password), main.now()))
    token = "synthetic123"
    page_html = attach.render('<html><meta name="viewport" content="width=device-width"><body>Panel</body></html>', PAY)
    failures = []

    def handle(route):
        req = route.request
        if req.url == PANEL + "/sub/" + token:
            route.fulfill(content_type="text/html; charset=utf-8", body=page_html)
            return
        assert req.url.startswith(PAY + "/") and token not in req.url
        # Simulate the old unversioned assets still being present in a browser cache.
        if req.url in (PAY + "/checkout.js", PAY + "/customer.js"):
            route.fulfill(content_type="text/javascript", body="throw Error('stale script')")
            return
        if req.url in (PAY + "/checkout.css", PAY + "/customer.css"):
            route.fulfill(content_type="text/css", body="body { display: none !important }")
            return
        headers = req.all_headers()
        assert token not in headers.get("referer", "")
        result = client.request(req.method, req.url, headers=headers, content=req.post_data_buffer,
                                follow_redirects=False)
        client.cookies.clear()
        route.fulfill(status=result.status_code, headers=dict(result.headers), body=result.content)

    with playwright.sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which("chromium"))
        page = browser.new_page(viewport={"width": 375, "height": 780})
        page.set_default_timeout(5000)
        page.on("pageerror", lambda error: failures.append(str(error)))
        page.route("**/*", handle)
        page.goto(PANEL + "/sub/" + token)
        page.click("#open")
        frame = page.frame_locator("iframe")
        frame.locator("#plan-form button").click()
        frame.locator("summary").click()
        frame.locator("#tracking").fill("۱۲۳۴۵۶")
        frame.locator("#receipt-form button").click()
        frame.get_by_text("در انتظار بررسی", exact=True).first.wait_for()
        order_id = frame.locator("#order-id").inner_text()
        client.post("/admin/login", headers=ORIGIN, data={"username": "admin", "password": os.environ["ADMIN_PASSWORD"]})
        assert client.post("/admin/orders/" + order_id, headers=ORIGIN, data={"decision": "APPROVED"}).status_code == 204
        client.cookies.clear()
        main.process_provisioning_job()
        frame.locator("#refresh").click()
        frame.get_by_text("تمدید شد", exact=True).first.wait_for()
        page.locator("#open", has_text="تمدید شد").wait_for(state="attached")
        page.keyboard.press("Escape")
        page.locator("#open", has_text="تمدید شد").wait_for()
        page.goto(PAY + "/")
        page.locator("article a").nth(1).click()
        page.fill("#email", "demo@gmail.com")
        page.fill("#password", password)
        page.click("#submit-login")
        page.locator("#balance").wait_for()
        playwright.expect(page.locator("#plan")).to_have_value("renew_3m_150g")
        page.select_option("#kind", "renew")
        page.fill("#link", PANEL + "/sub/" + token)
        page.click("#buy")
        page.locator("#orders article").wait_for()
        page.click("#logout")
        page.locator("#email").wait_for()
        assert not failures
        browser.close()


def test_renewal_navigation(service):
    playwright = pytest.importorskip("playwright.sync_api")
    client, _ = service

    def serve(route):
        req = route.request
        assert req.url.startswith(PAY + "/")
        result = client.request(req.method, req.url, headers=req.all_headers(), content=req.post_data_buffer)
        route.fulfill(status=result.status_code, headers=dict(result.headers), body=result.content)

    with playwright.sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which("chromium"))
        page = browser.new_page()
        page.route("**/*", serve)
        page.set_default_timeout(4000)
        failures = []
        page.on("pageerror", lambda error: failures.append(str(error)))
        for width in (320, 768, 1366):
            page.set_viewport_size({"width": width, "height": 800})
            page.goto(PAY + "/")
            page.evaluate("document.fonts.ready")
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            page.click("nav a[href='/renew']")
            page.wait_for_url(PAY + "/renew")
            page.locator("#help").wait_for()
            page.evaluate("document.fonts.load('16px Vazirmatn')")
            page.evaluate("document.fonts.ready")
            assert page.evaluate("document.fonts.check('16px Vazirmatn')")
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            page.click("#help")
            page.locator("#guide[open]").wait_for()
            page.keyboard.press("Escape")
            if width > 850:
                page.click("#next-tip")
                assert "۲" in page.inner_text("#step")
            page.fill("#subscription", "synthetic123")
            page.click("#signin-form button[type=submit]")
            page.locator("#choices input").nth(1).check()
            page.click("#plan-form button")
            page.locator("#payment-details").wait_for()
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            page.click("#signout")
            assert page.input_value("#subscription") == ""
            assert not page.locator("#history li").count()
        assert not failures
        browser.close()
