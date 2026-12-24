import os
import secrets
from uuid import uuid4

from cryptography.fernet import Fernet
from test_promotions import login
from test_subscription import ORIGIN, main

pytest_plugins = ["test_subscription"]


def user(uid):
    token = secrets.token_urlsafe(32)
    with main.transaction() as db:
        db.execute("INSERT INTO customer_accounts VALUES (?,?,?,?)", (uid, uid + "@gmail.com", "unused", main.now()))
        db.execute(
            "INSERT INTO customer_sessions VALUES (?,?,?)",
            (main.secret_digest("customer-session:" + token), uid, main.now() + 300000),
        )
    return {"Authorization": "Bearer " + token}


def test_publish_and_rewards(service):
    client, _ = service
    api = "/admin/api/studio"
    route = "/v1/customer/club"
    assert client.get(api).status_code == 401
    login(client)
    first, second = user("memberone"), user("membertwo")
    config = client.get(api).json()
    program = config["program"]
    program.update(
        club=True, stories=[{"title": "Hi", "body": "body", "action": "stats", "label": "open", "art": "ocean"}]
    )
    body = {"program": program, "revision": 0}
    assert client.post(api, json=body).status_code == 403
    assert client.post(api, json=body, headers=ORIGIN).status_code == 200
    assert client.post(api, json=body, headers=ORIGIN).status_code == 409
    assert client.get("/v1/studio").json()["stories"][0]["title"] == "Hi"
    note = {"customer": "memberone", "bonus": 400, "key": str(uuid4()), "message": "hello"}
    for _ in range(2):
        assert client.post(api + "/note", headers=ORIGIN, json=note).status_code == 200
    member = client.get(route, headers=first).json()
    assert member["points"] == 400
    assert not client.get(route, headers=second).json()["messages"]
    assert client.post(route, headers=second, json={"action": "join", "value": member["invite"]}).status_code == 200
    result = client.post(route, headers=first, json={"action": "redeem"}).json()
    assert result["points"] == 100
    with main.transaction() as db:
        assert not main.studio.owned(db, result["codes"][0], main.account_owner("membertwo"))
    assert client.post(route, headers=first, json={"action": "redeem"}).status_code == 409


def test_analysis_only_and_backup(service, monkeypatch, tmp_path):
    client, _ = service
    secret = secrets.token_urlsafe(32)
    monkeypatch.setenv("ANALYST_PASSWORD", secret)
    assert (
        client.post(
            "/admin/login", data={"username": "analyst", "password": secret}, headers=ORIGIN, follow_redirects=False
        ).status_code
        == 303
    )
    assert client.get("/admin/api/overview").status_code == 200
    assert client.get("/admin/api/studio").status_code == 403
    key = Fernet.generate_key()
    main.safeguards.daily_backup(os.environ["BILLING_DB"], key)
    file = next((tmp_path / "encrypted-backups").glob("*.enc"))
    assert Fernet(key).decrypt(file.read_bytes()).startswith(b"SQLite format 3")
    import runpy
    from pathlib import Path
    import sqlite3

    target = tmp_path / "restored.db"
    runpy.run_path(str(Path(__file__).with_name("restore-backup.py")))["recover"](file, target, key)
    with sqlite3.connect(target) as db:
        assert db.execute("SELECT count(*) FROM admin_sessions").fetchone()[0] == 0


def test_renewal_once(service, monkeypatch):
    client, _ = service
    login(client)
    assert (
        client.post("/admin/api/studio", headers=ORIGIN, json={"revision": 0, "program": {"autopay": True}}).status_code
        == 200
    )
    headers = user("buyer")
    original = uuid4().hex
    target = main.provisioning.panel_username(original)
    current = main.now()
    with main.transaction() as db:
        plan = main.sale_plans(db, main.catalog(db))[0]
        for idx, key in enumerate([original, "refunded"]):
            db.execute(
                "INSERT INTO orders VALUES(?,?,?,?,?,?,?,?)",
                (
                    key,
                    main.account_owner("buyer"),
                    key,
                    90000 + idx,
                    "APPROVED",
                    current,
                    current,
                    main.json.dumps({"plan_id": plan["id"], "plan_title_fa": "Test", "new_subscription": True}),
                ),
            )
        db.execute("INSERT INTO provisioning_jobs(order_id,next_run,ready) VALUES(?,?,1)", (original, current))
        db.execute(
            "INSERT INTO customer_refunds VALUES('refunded','buyer',?,?,0,10000000,?)", (current, current, current)
        )
        db.execute("INSERT INTO wallet_entries VALUES('refunded','buyer',10000000,?)", (current,))
    route = "/v1/customer/renewals/" + original
    quote = client.get(route, headers=headers).json()
    assert quote["mode"] == "off"
    body = {"mode": "wallet", "price": str(quote["price"]), "revision": quote["revision"]}
    assert client.post(route, headers=headers, json=dict(body, price="1")).status_code == 409
    assert client.post(route, headers=headers, json=body).status_code == 200
    monkeypatch.setattr(
        main.provisioning,
        "renewal_account",
        lambda *_: {
            "status": "active",
            "username": target,
            "expire": current + 20000000,
            "used_traffic": 200,
            "data_limit": 100000,
            "note": "PasarGuard Plus order " + original,
        },
    )
    for _ in range(2):
        with main.transaction() as db:
            db.execute("UPDATE renewal_rules SET scheduled=0")
        main.monitor_renewal()
    with main.transaction() as db:
        assert main.wallet_balance(db, "buyer") == 10000000 - quote["price"]
        assert db.execute("SELECT count(*) FROM wallet_debits").fetchone()[0] == 1
    assert client.post(route, headers=headers, json=dict(body, mode="off")).status_code == 200
    assert client.get(route, headers=headers).json()["mode"] == "off"


def test_attachment(service):
    from io import BytesIO

    from PIL import Image

    client, _ = service
    hdr = user("ticket")
    other = user("other")
    thread = uuid4().hex
    with main.transaction() as db:
        db.execute(
            "INSERT INTO support_threads VALUES(?,?,?,?,?,?,?,?)",
            (thread, "ticket", "req", "s", "connection", None, "waiting", main.now()),
        )
    f = BytesIO()
    Image.new("RGB", (10, 10)).save(f, "PNG")
    files = {"image": ("shot.png", f.getvalue(), "image/png")}
    route = "/v1/customer/support/" + thread + "/image"
    body = {"body": "help", "request_id": str(uuid4())}
    assert client.post(route, headers=other, data=body, files=files).status_code == 404
    assert client.post(route, headers=hdr, data=body, files=files).status_code == 200
    admin = "/admin/api/operations/support/" + thread + "/image/1"
    assert client.get(admin).status_code == 401
    login(client)
    assert client.get(admin).content[:2] == b"\xff\xd8"


def test_gift_delivery_and_replay(service, monkeypatch):
    client, _ = service
    login(client)
    donor = user("giver")
    member = user("receiver")
    api = "/admin/api/studio"
    assert client.post(api, headers=ORIGIN, json={"revision": 0, "program": {"gifts": True}}).status_code == 200
    recipient = client.get("/v1/customer/club", headers=member).json()["invite"]
    assert client.get("/invite/" + recipient).status_code == 200
    monkeypatch.setattr(main, "ensure_guest_checkout", lambda: None)
    monkeypatch.setattr(main, "wallet_balance", lambda db, uid: 10000000 if uid == "giver" else 0)
    url = "/v1/customer/gifts"
    plan = client.get(url, headers=donor).json()["offers"][0]
    gift = {
        "recipient": recipient,
        "plan": plan["id"],
        "price": str(plan["price"]),
        "revision": plan["revision"],
        "key": str(uuid4()),
    }
    assert client.post(url, headers=donor, json=gift).status_code == 200
    assert client.post(url, headers=donor, json=gift).status_code == 200
    assert client.post(url, headers=donor, json=dict(gift, key=str(uuid4()))).status_code == 409
    with main.transaction() as db:
        assert db.execute("SELECT customer_id FROM wallet_debits").fetchone()[0] == "giver"
        assert db.execute("SELECT owner FROM orders").fetchone()[0] == main.account_owner("receiver")
        assert db.execute("SELECT count(*) FROM gift_log").fetchone()[0] == 1


def test_studio_mobile(service):
    import shutil

    import pytest
    from test_subscription import PAY

    pw = pytest.importorskip("playwright.sync_api")
    client, _ = service
    cookie = login(client)
    client.cookies.clear()

    def serve(route):
        req = route.request
        assert req.url.startswith(PAY + "/")
        result = client.request(
            req.method, req.url, headers=req.all_headers(), content=req.post_data_buffer, follow_redirects=False
        )
        client.cookies.clear()
        route.fulfill(status=result.status_code, headers=dict(result.headers), body=result.content)

    with pw.sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=shutil.which("chromium"), args=["--disable-dev-shm-usage"])
        page = browser.new_page(viewport={"width": 390, "height": 840})
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.on("dialog", lambda dialog: dialog.accept())
        page.route("**/*", serve)
        page.set_default_timeout(5000)
        page.context.add_cookies([{"name": main.ADMIN_COOKIE, "value": cookie, "url": PAY, "secure": True}])
        page.goto(PAY + "/admin#studio")
        page.locator("#studio-save:enabled").wait_for()
        page.click("#studio-add")
        page.check("#studio-club")
        page.click("#studio-save")
        page.locator("#studio-feedback:not([hidden])").wait_for()
        assert client.get("/v1/studio").json()["club"]
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth+1")
        assert not errors
        browser.close()


def test_otp_credit_and_export(service, monkeypatch):
    import base64
    from io import BytesIO
    from zipfile import ZipFile

    client, _ = service
    secret = secrets.token_bytes(20)
    monkeypatch.setenv("ADMIN_TOTP_SECRET", base64.b32encode(secret).decode())
    clock = main.now()
    monkeypatch.setattr(main, "now", lambda: clock)
    code = main.safeguards.TOTP(secret, 6, main.safeguards.SHA1(), 30).generate(clock // 1000).decode()
    data = {"username": "admin", "password": os.environ["ADMIN_PASSWORD"]}

    def sign_in():
        return client.post("/admin/login", data=data, headers=ORIGIN, follow_redirects=False)

    assert sign_in().status_code == 401
    data["otp"] = code
    assert sign_in().status_code == 303
    assert sign_in().status_code == 401
    headers = user("credit")
    body = {"credit": 20000, "customer": "credit", "message": "hi", "key": str(uuid4())}
    for _ in range(2):
        assert client.post("/admin/api/studio/note", json=body, headers=ORIGIN).status_code == 200
    assert client.get("/v1/customer/wallet", headers=headers).json()["balance_toman"] == 20000
    assert client.get("/admin/api/studio/customer/credit").json()["messages"][0]["credit"] == 20000
    sheet = client.get("/admin/api/exports/orders?kind=xlsx")
    assert b"amount_toman" in ZipFile(BytesIO(sheet.content)).read("xl/worksheets/sheet1.xml")


def test_automation_and_wheel(service):
    client, _ = service
    login(client)
    headers = user("member")
    program = {"club": True, "expiry_discount": 10, "milestone": 2, "bonus_gb": 5, "wheel": True}
    assert client.post("/admin/api/studio", json={"revision": 0, "program": program}, headers=ORIGIN).status_code == 200
    path = "/v1/customer/club"
    client.get(path, headers=headers)
    with main.transaction() as db:
        for index in range(2):
            oid = uuid4().hex
            details = {"renewal_target": "demo", "purchased_plan": {"data_limit_gb": 10}}
            db.execute(
                "INSERT INTO orders VALUES(?,?,?,?,?,?,?,?)",
                (
                    oid,
                    main.account_owner("member"),
                    oid,
                    5000 + index,
                    "PENDING_REVIEW",
                    main.now(),
                    main.now(),
                    main.json.dumps(details),
                ),
            )
            main.decide(db, oid, "APPROVED", "ADMIN_MATCHED")
        assert (
            main.json.loads(db.execute("SELECT details FROM orders WHERE id=?", (oid,)).fetchone()[0])[
                "purchased_plan"
            ]["data_limit_gb"]
            == 15
        )
        main.studio.expiry_offer(db, "member", "sample", main.now())
    result = client.post(path, headers=headers, json={"action": "spin", "value": "0"}).json()
    assert result["points"] in (210, 220, 230, 240)
    assert len(result["codes"]) == 1
    assert client.post(path, headers=headers, json={"action": "spin", "value": "0"}).status_code == 409


def test_poster_publication_and_pause(service):
    from PIL import Image
    from io import BytesIO

    client, _ = service
    login(client)
    f = BytesIO()
    Image.new("RGB", (120, 50)).save(f, "PNG")
    files = {"image": ("banner.png", f.getvalue(), "image/png")}
    api = "/admin/api/studio"
    image = client.post(api + "/images", headers=ORIGIN, files=files).json()["poster"]
    public = "/v1/studio/images/" + image
    assert client.get(public).status_code == 404
    assert client.get(api + "/images/" + image).content[:2] == b"\xff\xd8"
    program = {
        "stories": [
            {"title": "Test", "body": "A", "label": "open", "action": "store", "art": "violet", "poster": image}
        ],
        "stop_sales": True,
        "maintenance": "offline",
        "rollout": 1,
    }
    assert client.post(api, headers=ORIGIN, json={"program": program, "revision": 0}).status_code == 200
    assert client.get(public).content[:2] == b"\xff\xd8"
    assert (
        client.get(
            "/v1/app/config?platform=android&version_code=1&package_name=com.pasarguard.vpn&cohort=99"
        ).status_code
        == 204
    )
    from test_subscription import TOKEN

    catalog = client.get("/v1/billing/plans", headers=TOKEN).json()
    assert catalog["payment_methods"] == [] and not catalog["wallet_enabled"]
    assert client.post(api, headers=ORIGIN, json={"program": {}, "revision": 1}).status_code == 200
    assert client.get(public).status_code == 404
