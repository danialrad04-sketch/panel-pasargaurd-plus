"""Independent Donino Plus billing service."""
import asyncio
import base64
import csv
import fcntl
import hashlib
import hmac
import ipaddress
import json
import logging
import os
import re
import secrets
import sqlite3
import time
from contextlib import contextmanager
from dataclasses import dataclass
from datetime import datetime, timedelta
from functools import lru_cache
from html import escape
from io import BytesIO, StringIO
from itertools import pairwise
from pathlib import Path
from typing import Annotated, Literal
from urllib.error import HTTPError as UpstreamHTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from starlette.datastructures import MutableHeaders

import apk_metadata
import customer_accounts
import operations
import studio
import safeguards
import panel_updates
import payment_checks
import community_feed
import promotions
import provisioning
import tetrapay
from cryptography.fernet import Fernet, InvalidToken
from fastapi import (
    APIRouter,
    Depends,
    FastAPI,
    File,
    Form,
    Header,
    HTTPException,
    Query,
    Request as IncomingRequest,
    UploadFile,
)
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, RedirectResponse, Response
from jdatetime import datetime as JalaliDateTime
from PIL import Image, ImageOps
from pydantic import BaseModel, ConfigDict, Field

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
app.add_api_route("/v1/service/community/{source}", community_feed.community_feed, methods=["GET"])
WINDOW_MS = 30 * 60 * 1000
MINUTE_MS = 60 * 1000
DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "0123456789" * 2)
SEPARATORS = str.maketrans("", "", ",٬،")
RIAL_NUMBER = r"(?:[0-9]{1,3}(?:[,٬،][0-9]{3}){1,3}|[0-9]{1,12})"
WEB = Path(__file__).with_name("web")
# Keep each customer page paired with its own scripts and stylesheet on upgrades.
WEB_REVISIONS = {
    name: hashlib.sha256((WEB / name).read_bytes()).hexdigest()[:16]
    for name in ("store.css", "store.js", "checkout.gateway.js", "checkout.css", "checkout.js", "customer.css", "customer.js")
}


def customer_html(filename):
    html = (WEB / filename).read_text(encoding="utf-8")
    for name, revision in WEB_REVISIONS.items():
        html = html.replace(f'"/{name}"', f'"/{name}?v={revision}"')
    return html


CHECKOUT_HEADERS = {
    "Cache-Control": "no-store",
    "Content-Security-Policy": "default-src 'none'; script-src 'self'; style-src 'self'; "
    "font-src 'self'; img-src 'self' blob: data:; connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'",
    "Referrer-Policy": "no-referrer",
    "X-Content-Type-Options": "nosniff",
}
ADMIN_HEADERS = {
    **CHECKOUT_HEADERS,
    "Referrer-Policy": "same-origin",
    "Content-Security-Policy": "default-src 'none'; script-src 'self'; style-src 'self'; "
    "connect-src 'self'; img-src 'self'; font-src 'self'; form-action 'self'; "
    "frame-ancestors 'none'; base-uri 'none'",
}
ORDER_STATES = ("AWAITING_RECEIPT", "PENDING_REVIEW", "APPROVED", "REJECTED", "EXPIRED")
PAGE_SIZE = 12
MAX_RECEIPT_BYTES = 512 * 1024
MAX_RECEIPT_BODY = 768 * 1024
ADMIN_COOKIE = "__Host-billing-admin"
ADMIN_SESSION_SECONDS = 8 * 60 * 60
LOGIN_WINDOW_MS = 15 * MINUTE_MS
LOGIN_MAX_FAILURES = 8
EXPORT_MAX_ROWS = 10_000


class ReceiptBodyLimit:
    """Bound uploads at the application as well as at the public reverse proxy."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if (scope["type"] != "http" or scope["method"] != "POST"
                or not re.fullmatch(r"/(?:v1/billing/orders/[^/]+/receipt|v1/customer/support/[^/]+/image|admin/api/studio/images)", scope["path"])):
            await self.app(scope, receive, send)
            return
        size = dict(scope["headers"]).get(b"content-length", b"0")
        if size.isdigit() and (len(size) > 10 or int(size) > MAX_RECEIPT_BODY):
            await JSONResponse({"detail": "RECEIPT_TOO_LARGE"}, status_code=413,
                               headers={"Cache-Control": "no-store"})(scope, receive, send)
            return

        consumed = 0

        async def bounded_receive():
            nonlocal consumed
            message = await receive()
            consumed += len(message.get("body", b""))
            if consumed > MAX_RECEIPT_BODY:
                raise HTTPException(413, "RECEIPT_TOO_LARGE")
            return message

        await self.app(scope, bounded_receive, send)


app.add_middleware(ReceiptBodyLimit)


class AdminResponsePolicy:
    """Keep authenticated reads, exports and errors out of shared caches."""
    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        path = scope.get("path", "")
        if scope["type"] != "http" or not (path == "/admin" or path.startswith("/admin/")):
            await self.app(scope, receive, send)
            return

        async def send_private(message):
            if message["type"] == "http.response.start":
                headers = MutableHeaders(scope=message)
                headers.update({
                    "Cache-Control": "no-store",
                    "Cross-Origin-Resource-Policy": "same-origin",
                    # A no-referrer document sends Origin: null on native form POSTs.
                    # Preserve the origin for login/logout while suppressing cross-site referrers.
                    "Referrer-Policy": "same-origin" if path in ("/admin", "/admin/login") else "no-referrer",
                    "X-Content-Type-Options": "nosniff",
                    "X-Frame-Options": "DENY",
                    "X-Robots-Tag": "noindex, nofollow",
                })
            await send(message)

        await self.app(scope, receive, send_private)


app.add_middleware(AdminResponsePolicy)


def setting(name):
    return os.environ[name]


def now():
    return time.time_ns() // 1_000_000


@contextmanager
def transaction(*, write=True):
    connection = sqlite3.connect(setting("BILLING_DB"))
    connection.row_factory = sqlite3.Row
    try:
        connection.execute("PRAGMA foreign_keys = ON")
        connection.execute("BEGIN IMMEDIATE" if write else "BEGIN")
        yield connection
        connection.commit()
    except BaseException:
        connection.rollback()
        raise
    finally:
        connection.close()


@app.on_event("startup")
def initialize():
    for name in ("ADMIN_PASSWORD", "SMS_WEBHOOK_SECRET", "BILLING_KEY"):
        if len(setting(name)) < 24:
            raise ValueError(f"{name} requires at least 24 characters")
    for name in ("PANEL_URL", "BILLING_PUBLIC_URL"):
        if not re.fullmatch(r"https://[a-zA-Z0-9.-]+(?::[0-9]+)?", setting(name)):
            raise ValueError(f"{name} requires an HTTPS origin without a trailing slash")
    card_number = os.getenv("DESTINATION_CARD", "")
    if card_number and not re.fullmatch(r"[0-9]{16}", card_number):
        raise ValueError("DESTINATION_CARD requires 16 digits when provided")
    sms_format = os.getenv("SMS_FORMAT", "account")
    if sms_format not in ("account", "blu"):
        raise ValueError("SMS_FORMAT must be account or blu")
    account = os.getenv("SMS_ACCOUNT", "")
    if sms_format == "account" and account and not re.fullmatch(r"[0-9][0-9.-]+", account):
        raise ValueError("SMS_ACCOUNT requires the account identifier shown in bank SMS when provided")
    if sms_format == "blu":
        ZoneInfo("Asia/Tehran")
    catalog()
    with transaction() as db:
        customer_accounts.initialize(db)
        db.execute("""CREATE TABLE IF NOT EXISTS orders (
            id TEXT PRIMARY KEY, owner TEXT NOT NULL, request_key TEXT NOT NULL,
            amount INTEGER NOT NULL UNIQUE, status TEXT NOT NULL,
            created INTEGER NOT NULL, expires INTEGER NOT NULL,
            details TEXT NOT NULL, UNIQUE(owner, request_key)
        )""")
        db.execute("CREATE INDEX IF NOT EXISTS orders_created_id ON orders(created DESC, id DESC)")
        db.execute("""CREATE TABLE IF NOT EXISTS deposits (
            digest TEXT PRIMARY KEY, amount INTEGER NOT NULL, received INTEGER NOT NULL,
            order_id TEXT UNIQUE REFERENCES orders(id)
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS decisions (
            order_id TEXT NOT NULL, decision TEXT NOT NULL, timestamp INTEGER NOT NULL
        )""")
        if "reason" not in {row["name"] for row in db.execute("PRAGMA table_info(decisions)")}:
            db.execute("ALTER TABLE decisions ADD COLUMN reason TEXT")
        db.execute("""CREATE TABLE IF NOT EXISTS destination_card (
            id INTEGER PRIMARY KEY CHECK (id = 1), number TEXT NOT NULL,
            holder TEXT NOT NULL, bank TEXT NOT NULL, updated INTEGER NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS card_changes (
            id INTEGER PRIMARY KEY, previous_last4 TEXT NOT NULL, current_last4 TEXT NOT NULL,
            timestamp INTEGER NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS provisioning_jobs (
            order_id TEXT PRIMARY KEY REFERENCES orders(id), next_run INTEGER NOT NULL,
            attempts INTEGER NOT NULL DEFAULT 0, ready INTEGER NOT NULL DEFAULT 0
        )""")
        job_columns = {row["name"] for row in db.execute("PRAGMA table_info(provisioning_jobs)")}
        if "lease_until" not in job_columns:
            db.execute("ALTER TABLE provisioning_jobs ADD COLUMN lease_until INTEGER NOT NULL DEFAULT 0")
        if "last_error" not in job_columns:
            db.execute("ALTER TABLE provisioning_jobs ADD COLUMN last_error TEXT")
        db.execute("""CREATE TABLE IF NOT EXISTS guest_reservations (
            order_id TEXT PRIMARY KEY REFERENCES orders(id), source TEXT NOT NULL, created INTEGER NOT NULL
        )""")
        db.execute("CREATE INDEX IF NOT EXISTS guest_reservations_created ON guest_reservations(created)")
        db.execute("""CREATE TABLE IF NOT EXISTS provisioning_settings (
            id INTEGER PRIMARY KEY CHECK (id = 1), api_key BLOB NOT NULL, group_ids TEXT NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS receipts (
            order_id TEXT PRIMARY KEY REFERENCES orders(id), image BLOB NOT NULL, uploaded INTEGER NOT NULL
        )""")
        new_fingerprints = not db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='receipt_fingerprints'"
        ).fetchone()
        db.execute("""CREATE TABLE IF NOT EXISTS receipt_fingerprints (
            digest TEXT PRIMARY KEY, order_id TEXT NOT NULL REFERENCES orders(id)
        )""")
        if new_fingerprints:
            for receipt in db.execute("SELECT order_id, image FROM receipts ORDER BY uploaded, order_id"):
                db.execute("INSERT OR IGNORE INTO receipt_fingerprints VALUES (?, ?)",
                           (receipt_digest(receipt["image"]), receipt["order_id"]))
            # Recover metadata lost if an older renewal job wrote a stale copy of order details.
            db.execute("""UPDATE orders SET details=json_set(details, '$.has_receipt_image', json('true'))
                          WHERE EXISTS(SELECT 1 FROM receipts WHERE order_id=orders.id)
                            AND COALESCE(json_extract(details, '$.has_receipt_image'), 0)=0""")

        db.execute("""CREATE TABLE IF NOT EXISTS admin_sessions (
            digest TEXT PRIMARY KEY, expires INTEGER NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS admin_login_attempts (
            source TEXT PRIMARY KEY, failures INTEGER NOT NULL, expires INTEGER NOT NULL
        )""")
        db.execute("CREATE TABLE IF NOT EXISTS catalog_display (id INTEGER PRIMARY KEY CHECK(id=1), maximum INTEGER NOT NULL)")
        db.execute("""CREATE TABLE IF NOT EXISTS admin_activity (
            id INTEGER PRIMARY KEY, action TEXT NOT NULL, timestamp INTEGER NOT NULL
        )""")
        db.execute("CREATE INDEX IF NOT EXISTS decisions_timestamp ON decisions(timestamp)")
        db.execute("CREATE INDEX IF NOT EXISTS decisions_order_timestamp ON decisions(order_id, timestamp)")
        db.execute("CREATE INDEX IF NOT EXISTS admin_activity_timestamp ON admin_activity(timestamp)")
        db.execute("""CREATE TABLE IF NOT EXISTS customer_refunds (
            order_id TEXT PRIMARY KEY REFERENCES orders(id), customer_id TEXT NOT NULL REFERENCES customer_accounts(id),
            requested INTEGER NOT NULL, next_run INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
            amount INTEGER, finished INTEGER
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS wallet_entries (
            order_id TEXT PRIMARY KEY REFERENCES customer_refunds(order_id),
            customer_id TEXT NOT NULL REFERENCES customer_accounts(id), amount INTEGER NOT NULL CHECK (amount>=0),
            created INTEGER NOT NULL
        )""")
        db.execute("CREATE INDEX IF NOT EXISTS wallet_entries_customer ON wallet_entries(customer_id, created)")
        db.execute("""CREATE TABLE IF NOT EXISTS wallet_debits (
            order_id TEXT PRIMARY KEY REFERENCES orders(id),
            customer_id TEXT NOT NULL REFERENCES customer_accounts(id), amount INTEGER NOT NULL CHECK (amount>0),
            created INTEGER NOT NULL
        )""")
        db.execute("CREATE INDEX IF NOT EXISTS wallet_debits_customer ON wallet_debits(customer_id)")
        db.execute("""CREATE TABLE IF NOT EXISTS customer_order_transfers (
            order_id TEXT PRIMARY KEY REFERENCES orders(id), owner TEXT NOT NULL, digest TEXT NOT NULL UNIQUE,
            expires INTEGER NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS app_releases (
            platform TEXT PRIMARY KEY, config TEXT NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS billing_plan_overrides (
            id TEXT PRIMARY KEY, config TEXT NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS android_storefront (
            id INTEGER PRIMARY KEY CHECK(id=1), config TEXT NOT NULL
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS tetrapay_payments (
            order_id TEXT PRIMARY KEY REFERENCES orders(id),
            mode TEXT NOT NULL CHECK(mode IN ('live','sandbox')),
            token TEXT UNIQUE, payment_url TEXT, payable_rials INTEGER,
            start_after INTEGER NOT NULL DEFAULT 0, verify_after INTEGER NOT NULL DEFAULT 0
        )""")
        db.execute("""CREATE TABLE IF NOT EXISTS tetrapay_settings (
            id INTEGER PRIMARY KEY CHECK(id=1), payload BLOB NOT NULL
        )""")
        payment_checks.initialize(db, now())
        promotions.initialize(db)
        db.execute("""CREATE TABLE IF NOT EXISTS reward_codes (
            code TEXT PRIMARY KEY, percent INTEGER NOT NULL, min_orders INTEGER NOT NULL,
            max_uses INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1)""")
        db.execute("""CREATE INDEX IF NOT EXISTS reward_orders
                      ON orders(json_extract(details,'$.discount_code'))
                      WHERE json_extract(details,'$.discount_code') IS NOT NULL""")
        operations.initialize(db)
        db.execute("CREATE INDEX IF NOT EXISTS order_owner_status ON orders(owner,status)")
        studio.initialize(db)
        repair_uploaded_release_version(db)


def key_cipher():
    return Fernet(base64.urlsafe_b64encode(hmac.digest(setting("BILLING_KEY").encode(), b"panel-api:v1", "sha256")))


def provision_config():
    with transaction(write=False) as db:
        saved = db.execute("SELECT api_key, group_ids FROM provisioning_settings WHERE id=1").fetchone()
    if not saved:
        return provisioning.credentials()
    try:
        return key_cipher().decrypt(saved["api_key"]).decode(), json.loads(saved["group_ids"])
    except InvalidToken:
        raise provisioning.PanelError() from None


def process_provisioning_job():
    current = now()
    with transaction() as db:
        job = db.execute(
            """SELECT j.order_id, j.attempts, o.details FROM provisioning_jobs j
               JOIN orders o ON o.id=j.order_id WHERE j.ready=0 AND j.next_run<=? AND j.lease_until<=? AND o.status='APPROVED'
               AND NOT EXISTS (
                 SELECT 1 FROM provisioning_jobs prior JOIN orders p ON p.id=prior.order_id
                 WHERE prior.ready=0 AND p.status='APPROVED'
                   AND json_extract(p.details,'$.renewal_target')=json_extract(o.details,'$.renewal_target')
                   AND (p.created < o.created OR (p.created=o.created AND p.id<o.id))
               ) ORDER BY j.next_run LIMIT 1""", (current, current),
        ).fetchone()
        if not job:
            return
        db.execute("UPDATE provisioning_jobs SET attempts=attempts+1, lease_until=? WHERE order_id=?",
                   (current + 120_000, job["order_id"]))
    order_id = job["order_id"]
    try:
        details = json.loads(job["details"])
        config = provision_config()
        if target := details.get("renewal_target"):
            account = provisioning.renewal_account(target, config)
            changes = details.get("renewal_changes")
            if changes is None:
                changes, start = provisioning.renewal_changes(account, details["purchased_plan"], current)
                with transaction() as db:
                    live = db.execute("SELECT details FROM orders WHERE id=?", (order_id,)).fetchone()
                    details = json.loads(live["details"])
                    details.update(renewal_changes=changes, activation_started_at_ms=start)
                    db.execute("UPDATE orders SET details=? WHERE id=?", (json.dumps(details), order_id))
            provisioning.apply_renewal(target, config, account, changes)
        else:
            provisioning.provision(order_id, details["purchased_plan"], config)
    except provisioning.PanelError:
        delay = min(300_000, 10_000 * 2**min(job["attempts"], 5))
        with transaction() as db:
            db.execute("UPDATE provisioning_jobs SET next_run=?, lease_until=0, last_error='PANEL_UNAVAILABLE' WHERE order_id=? AND ready=0",
                       (now() + delay, order_id))
        return
    with transaction() as db:
        db.execute("UPDATE provisioning_jobs SET ready=1, lease_until=0, last_error=NULL WHERE order_id=?", (order_id,))
        row = db.execute("SELECT details FROM orders WHERE id=?", (order_id,)).fetchone()
        details = json.loads(row["details"])
        details["activation_status"] = "READY"
        details["activation_ready_at_ms"] = now()
        details.setdefault("activation_started_at_ms", now())
        db.execute("UPDATE orders SET details=? WHERE id=?", (json.dumps(details), order_id))


def refundable_amount(amount, purchased, request_time, panel_expire):
    duration = purchased["purchased_plan"]["duration_days"] * 86_400_000
    if duration <= 0:
        return 0
    starts = purchased.get("activation_started_at_ms") or purchased["reviewed_at_ms"]
    expire_ms = expiration_ms(panel_expire)
    remaining = max(0, min(duration, min(starts + duration, expire_ms) - request_time))
    return amount * remaining // duration


def expiration_ms(panel_expire):
    try:
        if isinstance(panel_expire, str):
            expiration = datetime.fromisoformat(panel_expire)
            if expiration.tzinfo is None:
                raise ValueError
            return int(expiration.timestamp() * 1000)
        if type(panel_expire) is int:
            return panel_expire if panel_expire >= 1_000_000_000_000 else panel_expire * 1000
        raise ValueError
    except (ValueError, OverflowError):
        raise provisioning.PanelError() from None


def subscription_renewals(db, order_id):
    return db.execute(
        """SELECT o.owner,o.status,o.expires,o.details,
                  EXISTS(SELECT 1 FROM tetrapay_payments g WHERE g.order_id=o.id
                         AND (g.token IS NOT NULL OR g.start_after > ?)) AS gateway_in_flight,
                  COALESCE(CASE WHEN json_extract(o.details, '$.payment_method')='ONLINE_GATEWAY'
                      THEN json_extract(o.details, '$.base_price_toman') END,
                      json_extract(o.details, '$.wallet_paid_toman'), json_extract(o.details, '$.reconciled_amount'), o.amount) AS amount
           FROM orders o WHERE json_extract(o.details,'$.renewal_target')=?
           AND NOT COALESCE(json_extract(o.details,'$.gateway_sandbox'), 0)""",
        (now(), provisioning.panel_username(order_id)),
    ).fetchall()


def process_refund_job():
    current = now()
    with transaction() as db:
        job = db.execute(
            """SELECT r.*, COALESCE(CASE WHEN json_extract(o.details, '$.payment_method')='ONLINE_GATEWAY'
                      THEN json_extract(o.details, '$.base_price_toman') END,
                      json_extract(o.details, '$.wallet_paid_toman'), json_extract(o.details, '$.reconciled_amount'), o.amount) AS order_amount,
               o.details FROM customer_refunds r
               JOIN orders o ON o.id=r.order_id WHERE r.finished IS NULL AND r.next_run<=?
               ORDER BY r.next_run LIMIT 1""", (current,),
        ).fetchone()
        if not job:
            return
        db.execute("UPDATE customer_refunds SET attempts=attempts+1, next_run=? WHERE order_id=?",
                   (current + 120_000, job["order_id"]))
    order_id = job["order_id"]
    try:
        config = provision_config()
        account = provisioning.refund_account(order_id, config)
        amount = job["amount"]
        if amount is None:
            amount = refundable_amount(job["order_amount"], json.loads(job["details"]), job["requested"],
                                       account.get("expire"))
            with transaction() as db:
                for renewal in subscription_renewals(db, order_id):
                    if renewal["status"] == "APPROVED":
                        amount += refundable_amount(renewal["amount"], json.loads(renewal["details"]),
                                                    job["requested"], account.get("expire"))
                db.execute("UPDATE customer_refunds SET amount=? WHERE order_id=? AND amount IS NULL",
                           (amount, order_id))
        provisioning.disable_for_refund(order_id, config, account)
    except provisioning.PanelError:
        delay = min(300_000, 10_000 * 2**min(job["attempts"], 5))
        with transaction() as db:
            db.execute("UPDATE customer_refunds SET next_run=? WHERE order_id=? AND finished IS NULL",
                       (now() + delay, order_id))
        return
    with transaction() as db:
        completed = now()
        result = db.execute("UPDATE customer_refunds SET finished=? WHERE order_id=? AND finished IS NULL",
                            (completed, order_id))
        if result.rowcount:
            db.execute("""INSERT INTO wallet_entries (order_id, customer_id, amount, created)
                          SELECT order_id, customer_id, amount, ? FROM customer_refunds WHERE order_id=?""",
                       (completed, order_id))
            db.execute("INSERT INTO decisions(order_id, decision, timestamp) VALUES (?, ?, ?)", (order_id, "CUSTOMER_CANCELLED", completed))


@app.on_event("startup")
async def start_provisioning_worker():
    async def run():
        while True:
            try:
                await asyncio.to_thread(process_provisioning_job)
                await asyncio.to_thread(process_refund_job)
            except Exception:
                logging.getLogger(__name__).exception("Subscription provisioning worker failed")
            await asyncio.sleep(3)

    app.state.provisioning_worker = asyncio.create_task(run())

    async def deliver_notifications():
        while True:
            try:
                for _ in range(12):
                    if not await asyncio.to_thread(operations_service.deliver_push):
                        break
            except Exception:
                logging.getLogger(__name__).warning("Notification delivery failed and will retry")
            await asyncio.sleep(3)

    app.state.notification_worker = asyncio.create_task(deliver_notifications())

    async def monitor_payments():
        while True:
            try:
                await asyncio.to_thread(process_verification_job)
            except Exception:
                logging.getLogger(__name__).warning("Payment check delayed. Retrying.")
            await asyncio.sleep(5)

    app.state.verification_worker = asyncio.create_task(monitor_payments())

    async def renewals():
        while True:
            try:
                for _ in range(10):
                    if not await asyncio.to_thread(monitor_renewal):
                        break
            except Exception:
                logging.getLogger(__name__).warning("Renewal check postponed")
            await asyncio.sleep(30)

    app.state.renewal_worker = asyncio.create_task(renewals())

    async def backups():
        while True:
            try:
                await asyncio.to_thread(safeguards.daily_backup, setting("BILLING_DB"), setting("BILLING_BACKUP_KEY"))
            except Exception:
                logging.getLogger(__name__).error("Encrypted backup failed")
            await asyncio.sleep(3600)

    if os.getenv("BILLING_BACKUP_KEY"):
        app.state.backup_worker = asyncio.create_task(backups())


@app.on_event("shutdown")
async def stop_provisioning_worker():
    renewal = getattr(app.state, "renewal_worker", None)
    if renewal:
        renewal.cancel()
        await asyncio.gather(renewal, return_exceptions=True)
    backup = getattr(app.state, "backup_worker", None)
    if backup:
        backup.cancel()
        await asyncio.gather(backup, return_exceptions=True)
    checks = getattr(app.state, "verification_worker", None)
    if checks:
        checks.cancel()
        await asyncio.gather(checks, return_exceptions=True)
    notification_worker = getattr(app.state, "notification_worker", None)
    if notification_worker:
        notification_worker.cancel()
        await asyncio.gather(notification_worker, return_exceptions=True)
    worker = getattr(app.state, "provisioning_worker", None)
    if worker:
        worker.cancel()
        await asyncio.gather(worker, return_exceptions=True)


@app.middleware("http")
async def prevent_billing_cache(request, call_next):
    response = await call_next(request)
    if request.url.path.startswith(("/v1/billing/", "/v1/customer/", "/v1/service/", "/v1/app/", "/account", "/admin")):
        response.headers["Cache-Control"] = "no-store"
    return response


@app.get("/healthz")
def health():
    return {"status": "ok"}


def fa_number(value):
    return f"{value:,}".translate(str.maketrans("0123456789,", "۰۱۲۳۴۵۶۷۸۹٬"))


def store_card(plan, featured):
    volume = plan.get("data_limit_gb")
    devices = plan.get("max_devices")
    days = plan["duration_days"]
    price = plan["price_toman"]
    old = plan.get("old_price_toman")
    end = plan.get("campaign_end_ms", 0)
    badge = "پیشنهاد ویژه" if featured and not end else plan.get("tag_fa")
    specs = [fa_number(volume) + " گیگابایت" if volume else "حجم نامحدود",
             fa_number(days) + " روز" if days else "بدون محدودیت زمانی"]
    if devices:
        specs.append(f"{fa_number(devices)} دستگاه")
    details = "".join(f"<li>{escape(item)}</li>" for item in plan.get("features_fa", []))
    badge_html = f'<b class="plan-badge">{escape(badge)}</b>' if badge else ""
    old_html = f'<del>{fa_number(old)}</del>' if old and old > price else ""
    return f"""
    <article class="plan-card{' featured' if featured else ''}" data-plan="{escape(plan['id'])}"
             data-price="{price}" data-old="{old or price}" data-days="{days or 0}"
             data-gb="{volume or 0}" data-devices="{devices or 0}" data-end="{end}">
      <header class="plan-head">
        <div class="plan-title">
          <span class="plan-mark" aria-hidden="true"><svg viewBox="0 0 36 36"><path fill="currentColor" d="M1 30 14 5h21L24 25H14l4-8h3l2-4h-5L9 30Z"/></svg></span>
          <h3>{escape(plan["title_fa"])}</h3>
        </div>
        {badge_html}
      </header>
      <div class="specs">{"".join(f"<span>{spec}</span>" for spec in specs)}</div>
      <div class="price">{old_html}<strong>{fa_number(price)}</strong><span class="price-cur">تومان</span></div>
      <ul class="plan-features">{details}</ul>
      <a class="btn" href="/customer?plan={quote(plan['id'], safe='')}"><span>انتخاب و خرید</span><span class="btn-arrow" aria-hidden="true">←</span></a>
    </article>"""


@app.get("/invite/{invite}")
def invitation(invite: str):
    if not re.fullmatch(r"[A-F0-9]{12}", invite):
        raise HTTPException(404)
    return HTMLResponse(f"""<!doctype html>
<html lang="fa" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="theme-color" content="#090D12">
<meta name="robots" content="noindex,nofollow">
<title>دعوت به دونینو | دونینو پلاس</title>
<link rel="stylesheet" href="/store.css"></head>
<body class="invite-body"><main class="invite-page"><div class="invite-grid" aria-hidden="true"></div>
<div class="wrap invite-inner">
<a class="brand" href="/" aria-label="دونینو پلاس، صفحهٔ اصلی"><span class="brand-tile" aria-hidden="true"><svg viewBox="0 0 36 36"><path fill="currentColor" d="M1 30 14 5h21L24 25H14l4-8h3l2-4h-5L9 30Z"/></svg></span><span class="brand-name">دونینو <strong>پلاس</strong><small>DONINO PLUS</small></span></a>
<p class="hero-eyebrow"><span class="pulse-dot" aria-hidden="true"></span>دعوت‌نامهٔ دونینو</p>
<h1>با این کد، <span class="hero-accent">هم‌مسیر</span> شو</h1>
<p class="invite-lead">این کد دعوت را پیش از اولین سفارش، در باشگاه مشتریان اپلیکیشن دونینو وارد کن تا با اولین خریدت امتیاز بگیریم.</p>
<div class="invite-code"><small>کد دعوت</small><strong dir="ltr">{escape(invite)}</strong></div>
<div class="hero-actions">
<a class="cta cta-primary" href="/download/android.apk">دریافت اپلیکیشن اندروید <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 12H4m7-7-7 7 7 7"/></svg></a>
<a class="cta cta-ghost" href="/">مشاهدهٔ فروشگاه</a>
</div>
<p class="invite-note">اپلیکیشن دونینو برای اندروید؛ فایل APK مستقیم از سرور دونینو پلاس.</p>
</div></main></body></html>""", headers=CHECKOUT_HEADERS)


@app.get("/")
def store():
    with transaction(write=False) as db:
        plans = sale_plans(db, {"plans": configured_plans(db)})
        config = storefront_config(db)
        featured = config.featured_plan_id
    cards = "".join(store_card(p, p["id"] == featured) for p in plans)
    banner = ""
    if config.banner_title_fa or config.banner_body_fa:
        banner = (f'<aside class="store-banner" role="status"><span class="store-banner-mark" aria-hidden="true">'
                  f'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" '
                  f'stroke-linejoin="round"><path d="M3 11v2a1 1 0 0 0 1 1h3l5 4V6L7 10H4a1 1 0 0 0-1 1ZM16 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11"/></svg></span>'
                  f'<div class="store-banner-copy"><b>{escape(config.banner_title_fa)}</b>'
                  f'<p>{escape(config.banner_body_fa)}</p></div></aside>')
    questions = "".join(
        f'<details class="faq-item"><summary>{escape(q.question_fa)}</summary>'
        f'<div class="faq-answer"><p>{escape(q.answer_fa)}</p></div></details>'
        for q in config.faq)
    page = (customer_html("store.html")
            .replace("<!--compare-->", str(int(config.show_compare)))
            .replace("<!--unit-->", str(int(config.show_unit_prices)))
            .replace("<!--banner-->", banner).replace("<!--questions-->", questions)
            .replace("<!--plans-->", cards or "<p>در حال حاضر بسته‌ای برای فروش موجود نیست؛ کمی بعد دوباره سر بزن.</p>"))
    return HTMLResponse(page, headers=CHECKOUT_HEADERS)


@app.get("/checkout.gateway.js")
def gateway_script():
    return FileResponse(WEB / "checkout.gateway.js", media_type="text/javascript", headers=CHECKOUT_HEADERS)


@app.get("/store.js")
def store_script():
    return FileResponse(WEB / "store.js", media_type="text/javascript", headers=CHECKOUT_HEADERS)


@app.get("/store.css")
def store_styles():
    return FileResponse(WEB / "store.css", media_type="text/css", headers=CHECKOUT_HEADERS)


@app.get("/renew")
def checkout():
    return HTMLResponse(customer_html("checkout.html"), headers=CHECKOUT_HEADERS)


@app.get("/subscription")
def embedded_checkout():
    # Keep the normal checkout, customer pages and admin unframeable.
    origin = os.getenv("PANEL_PUBLIC_URL") or setting("PANEL_URL")
    if not re.fullmatch(r"https://[a-zA-Z0-9.-]+(?::[0-9]+)?", origin):
        raise HTTPException(503)
    origin = origin.lower().removesuffix(":443")
    headers = {**CHECKOUT_HEADERS, "Cache-Control": "no-store"}
    policy = headers["Content-Security-Policy"]
    headers["Content-Security-Policy"] = policy.replace("frame-ancestors 'none'", f"frame-ancestors {origin}")
    html = customer_html("checkout.html")
    return HTMLResponse(html.replace("<head>", f'<head><meta name="panel-origin" content="{origin}">', 1),
                        headers=headers)


@app.get("/customer")
def customer_page():
    return HTMLResponse(customer_html("customer.html"), headers={
        **CHECKOUT_HEADERS, "Cache-Control": "no-store", "Referrer-Policy": "same-origin",
    })


@app.get("/customer.js")
def customer_script():
    return FileResponse(WEB / "customer.js", media_type="text/javascript", headers=CHECKOUT_HEADERS)


@app.get("/customer.css")
def customer_styles():
    return FileResponse(WEB / "customer.css", media_type="text/css", headers=CHECKOUT_HEADERS)


@app.get("/checkout.js")
def checkout_script():
    return FileResponse(WEB / "checkout.js", media_type="text/javascript", headers=CHECKOUT_HEADERS)


@app.get("/checkout.css")
def checkout_styles():
    return FileResponse(WEB / "checkout.css", media_type="text/css", headers=CHECKOUT_HEADERS)


@app.get("/assets/summit.svg")
def summit_art():
    return FileResponse(WEB / "summit.svg", media_type="image/svg+xml",
                        headers={"Cache-Control": "public, max-age=604800", "X-Content-Type-Options": "nosniff"})


@app.get("/assets/fonts/{name}")
def web_font(name: str):
    if name not in {"vazirmatn.woff2", "estedad.woff2"}:
        raise HTTPException(404)
    return FileResponse(WEB / "fonts" / name, media_type="font/woff2", headers={
        "Cache-Control": "public, max-age=604800",
        "X-Content-Type-Options": "nosniff",
    })


def secret_digest(value):
    return hmac.new(setting("BILLING_KEY").encode(), value.encode(), "sha256").hexdigest()


def receipt_digest(image):
    return secret_digest("receipt-image:" + hashlib.sha256(image).hexdigest())


def customer(x_subscription_token: str = Header(default="")):
    if not re.fullmatch(r"[A-Za-z0-9_~.-]{4,1024}", x_subscription_token):
        raise HTTPException(401)
    request = Request(f"{setting('PANEL_URL')}/sub/{x_subscription_token}/info")
    try:
        with build_opener(provisioning.NoRedirect()).open(request, timeout=5) as response:
            profile = json.loads(response.read(65_536))
    except UpstreamHTTPError as error:
        raise HTTPException(401 if error.code in (401, 403, 404) else 503) from None
    except (URLError, TimeoutError, ValueError):
        raise HTTPException(503) from None
    if not isinstance(profile, dict) or not isinstance(profile.get("username"), str) or not profile["username"]:
        raise HTTPException(503)
    return profile["username"]


@dataclass(frozen=True)
class BillingActor:
    owner: str
    subscriber: str | None
    account_id: str | None = None

    @property
    def is_guest(self):
        return self.subscriber is None


def billing_actor(request: IncomingRequest, x_subscription_token: str = Header(default=""), x_purchase_token: str = Header(default="")):
    account = customers.require(request) if customers.bearer(request) else customers.current(request)
    if account:
        if request.method not in ("GET", "HEAD"):
            customers.protect(request)
        subscriber = customer(x_subscription_token) if x_subscription_token else None
        return BillingActor(account_owner(account["id"]), subscriber, account["id"])
    if request.headers.get("x-require-customer") == "1":
        raise HTTPException(401)
    if x_purchase_token:
        if x_subscription_token or not re.fullmatch(r"[0-9a-f]{64}", x_purchase_token):
            raise HTTPException(401)
        return BillingActor(secret_digest("purchase:" + x_purchase_token), None)
    subscriber = customer(x_subscription_token)
    return BillingActor(secret_digest(subscriber), subscriber)


def ensure_guest_checkout():
    try:
        provisioning.assert_available(provision_config(), now() // MINUTE_MS)
    except provisioning.PanelError:
        raise HTTPException(503, "NEW_SUBSCRIPTIONS_UNAVAILABLE") from None


def reservation_source(request):
    # The supplied proxies overwrite or append the actual peer at the end of X-Forwarded-For.
    forwarded = request.headers.get("x-forwarded-for", "").rsplit(",", 1)[-1].strip()
    try:
        source = str(ipaddress.ip_address(forwarded))
    except ValueError:
        source = request.client.host if request.client else "unknown"
    return secret_digest("purchase-source:" + source)


def destination_card(db=None):
    override = db.execute("SELECT * FROM destination_card WHERE id=1").fetchone() if db is not None else None
    return dict(override) if override else {
        "number": os.getenv("DESTINATION_CARD", ""), "holder": os.getenv("CARD_HOLDER", ""),
        "bank": os.getenv("CARD_BANK", ""), "updated": None,
    }


def configured_plans(db=None, *, include_hidden=False):
    plans = json.loads(Path(setting("BILLING_PLANS")).read_text(encoding="utf-8"))["plans"]
    items = {}
    for index, plan in enumerate(plans):
        if type(plan["priceToman"]) is not int or plan["priceToman"] < 100:
            raise ValueError("Invalid plan price")
        item = {re.sub(r"[A-Z]", lambda m: "_" + m[0].lower(), key): value for key, value in plan.items()}
        items[item["id"]] = dict(item, visible=True, sort_order=index * 10)
    if db is not None:
        items.update((row["id"], json.loads(row["config"])) for row in db.execute(
            "SELECT id, config FROM billing_plan_overrides"
        ))
    return sorted((item for item in items.values() if include_hidden or item["visible"]),
                  key=lambda item: (item["sort_order"], item["id"]))


def catalog(db=None, *, require_card=True):
    items = [{key: value for key, value in item.items() if key not in ("visible", "sort_order")}
             for item in configured_plans(db)]
    card = destination_card(db)
    if db is not None and require_card and not card["number"]:
        raise HTTPException(503, "DESTINATION_CARD_NOT_CONFIGURED")
    return {
        "currency": "TOMAN", "payment_window_minutes": WINDOW_MS // 60_000,
        "destination_card": {
            "card_number": card["number"],
            "holder_name_fa": card["holder"],
            "holder_name_en": card["holder"],
            "bank_name_fa": card["bank"],
            "bank_name_en": card["bank"],
        },
        "plans": items,
    }


def public_order_amount(details, amount):
    if details.get("payment_method") == "ONLINE_GATEWAY":
        return details["base_price_toman"]
    return details.get("wallet_paid_toman", details.get("reconciled_amount", amount))


def present(row, *, admin=False):
    data = json.loads(row["details"])
    data.pop("purchased_plan", None)
    data.pop("renewal_changes", None)
    data.pop("renewal_target", None)
    reconciled = data.pop("reconciled_amount", row["amount"])
    amount = public_order_amount(data, reconciled)
    data.pop("wallet_paid_toman", None)
    if data.get("gateway_sandbox"):
        data["new_subscription"] = False
    if admin:
        data.setdefault("receipt_revision", 0)
        data.pop("receipt_upload_sha256", None)
    else:
        data.pop("subscriber", None)
        data.pop("reconciliation_reason", None)
        data.pop("receipt_revision", None)
    status = row["status"]
    if status == "AWAITING_RECEIPT" and row["expires"] <= now():
        status = "EXPIRED"
    if (status in ("AWAITING_RECEIPT", "PENDING_REVIEW") and data.get("payment_method") == "CARD_TO_CARD"
            and payment_checks.bank_configured() and row["expires"] > now()):
        data["verification_state"] = "BANK_WAIT"
    return dict(data, id=row["id"], status=status, final_price_toman=amount,
                created_at_ms=row["created"], expires_at_ms=row["expires"])


@app.get("/v1/billing/plans")
def list_plans(actor=Depends(billing_actor)):
    gateway = gateway_config()
    gateway_enabled = gateway is not None and gateway.enabled
    with transaction(write=False) as db:
        result = catalog(db, require_card=not gateway_enabled)
        result["plans"] = [dict(plan, offer_revision=offer_revision(plan)) for plan in sale_plans(db, result)]
        storefront = storefront_config(db)
        if not any(plan["id"] == storefront.featured_plan_id for plan in result["plans"]):
            storefront.featured_plan_id = None
        result["storefront"] = storefront.model_dump()
        program = studio.latest(db)[1]
        result["wallet_enabled"] = studio.allowed(program, "WALLET")
        result["payment_methods"] = ["CARD_TO_CARD"] if result["destination_card"]["card_number"] else []
        if not studio.allowed(program, "CARD_TO_CARD"):
            result["payment_methods"] = []
        gateway_enabled = gateway_enabled and studio.allowed(program, "ONLINE_GATEWAY")
        result["gateway_sandbox"] = bool(gateway_enabled and gateway.mode == "sandbox")
        if gateway_enabled:
            result["payment_methods"].append("ONLINE_GATEWAY")
        return result


class StorefrontQuestion(BaseModel):
    model_config = ConfigDict(strict=True, str_strip_whitespace=True, extra="forbid")

    question_fa: str = Field(min_length=1, max_length=120)
    question_en: str = Field(min_length=1, max_length=120)
    answer_fa: str = Field(min_length=1, max_length=500)
    answer_en: str = Field(min_length=1, max_length=500)


class StorefrontConfig(BaseModel):
    model_config = ConfigDict(strict=True, str_strip_whitespace=True, extra="forbid")

    title_fa: str = Field(default="", max_length=100)
    title_en: str = Field(default="", max_length=100)
    subtitle_fa: str = Field(default="", max_length=280)
    subtitle_en: str = Field(default="", max_length=280)
    banner_title_fa: str = Field(default="", max_length=100)
    banner_title_en: str = Field(default="", max_length=100)
    banner_body_fa: str = Field(default="", max_length=280)
    banner_body_en: str = Field(default="", max_length=280)
    featured_plan_id: str | None = Field(default=None, min_length=1, max_length=100)
    layout: Literal["LIST", "GRID"] = "LIST"
    show_unit_prices: bool = True
    show_compare: bool = True
    faq: list[StorefrontQuestion] = Field(default_factory=list, max_length=8)


def storefront_config(db):
    row = db.execute("SELECT config FROM android_storefront WHERE id=1").fetchone()
    return StorefrontConfig.model_validate_json(row["config"]) if row else StorefrontConfig()


def display_limit(db):
    row = db.execute("SELECT maximum FROM catalog_display WHERE id=1").fetchone()
    return row["maximum"] if row else 0


def eligible_plans(db, config):
    eligible = [plan for plan in config["plans"] if plan["category"] == "RENEW"]
    priority = {key: i for i, key in enumerate(studio.latest(db)[1].order)}
    eligible.sort(key=lambda plan: priority.get(plan["id"], len(priority)))
    return eligible[:display_limit(db) or None]


def sale_plans(db, config):
    return promotions.prices(db, eligible_plans(db, config), now(), offer_revision)


def reserved_amounts(db, price):
    return {row[0] for row in db.execute(
        """SELECT amount FROM orders WHERE amount BETWEEN ? AND ?
           UNION SELECT amount FROM deposits WHERE amount BETWEEN ? AND ?""",
        (price, price + 999, price, price + 999),
    )}


def offer_revision(plan):
    terms = [plan["id"], plan["category"], plan["title_fa"], plan["title_en"],
             plan["price_toman"], plan["duration_days"], plan["data_limit_gb"], plan["max_devices"],
             plan.get("features_fa", []), plan.get("features_en", [])]
    return hashlib.sha256(json.dumps(terms, separators=(",", ":"), ensure_ascii=False).encode()).hexdigest()


class RewardQuery(BaseModel):
    plan_id: str = Field(max_length=100)
    code: str = Field(pattern=r"^[a-zA-Z0-9_-]{6,32}$")


class RewardRule(BaseModel):
    code: str = Field(pattern=r"^[A-Z0-9_-]{6,32}$")
    percent: int = Field(ge=1, le=80)
    min_orders: int = Field(ge=0, le=1000)
    max_uses: int = Field(ge=1, le=100000)


def reward_quote(db, owner, plan, code):
    # Recheck inside the same immediate transaction that reserves the order.
    invalid = {"valid": False, "code": code}
    rule = db.execute("SELECT * FROM reward_codes WHERE active=1 AND code=?", (code,)).fetchone()
    if not rule or not studio.owned(db, code, owner) or not plan or plan["category"] != "RENEW" or plan.get("campaign_id"):
        return invalid
    amount = plan["price_toman"] * rule["percent"] // 100
    if amount < 1000 or plan["price_toman"] - amount < 1000:
        return invalid
    # An issued gateway link can still settle after expiration. Keep its slot reserved.
    used, mine = db.execute("""SELECT count(*), max(owner=?) FROM orders
        WHERE json_extract(details,'$.discount_code')=? AND
        (status IN ('APPROVED','PENDING_REVIEW') OR (status='AWAITING_RECEIPT' AND expires>?)
         OR EXISTS (SELECT 1 FROM tetrapay_payments t WHERE t.order_id=orders.id AND (t.token IS NOT NULL OR t.start_after>?)))""",
        (owner, code, now(), now() - 60000)).fetchone()
    if mine or used >= rule["max_uses"]:
        return invalid
    if rule["min_orders"]:
        paid = db.execute("""SELECT count(*) FROM orders o WHERE owner=? AND status='APPROVED'
            AND NOT COALESCE(json_extract(details,'$.gateway_sandbox'),0)
            AND NOT EXISTS (SELECT 1 FROM customer_refunds r WHERE r.order_id=o.id
                OR 'pg_' || substr(r.order_id,1,28)=json_extract(o.details,'$.renewal_target'))""",
            (owner,)).fetchone()[0]
        if paid < rule["min_orders"]:
            return invalid
    return {"valid": True, "code": code, "discount_amount_toman": amount, "discount_percent": rule["percent"]}


@app.post("/v1/billing/discounts/validate")
def validate_reward(body: RewardQuery, actor=Depends(billing_actor)):
    with transaction(write=False) as db:
        plans = sale_plans(db, catalog(db, require_card=False))
        plan = next((p for p in plans if p["id"] == body.plan_id), None)
        return reward_quote(db, actor.owner, plan, body.code.upper())


class OrderRequest(BaseModel):
    plan_id: str = Field(max_length=100)
    payment_method: str = "CARD_TO_CARD"
    discount_code: str | None = Field(default=None, pattern=r"^[A-Za-z0-9_-]{6,32}$")
    expected_price_toman: int | None = None
    expected_offer_revision: str | None = Field(default=None, pattern=r"^[a-f0-9]{64}$")


class RenewalConsent(BaseModel):
    # The customer confirms the exact amount and offer revision shown on their device.
    revision: str = Field(max_length=64)
    price: str = Field(pattern=r"^[0-9]{1,14}$")
    mode: Literal["off", "reminder", "wallet"]


def renewal_source(db, uid, order_id):
    row = db.execute("""SELECT o.details FROM orders o JOIN provisioning_jobs j ON o.id=j.order_id
        WHERE o.id=? AND o.owner=? AND o.status='APPROVED' AND j.ready=1
        AND NOT EXISTS(SELECT 1 FROM customer_refunds WHERE order_id=o.id)""",
        (order_id, account_owner(uid))).fetchone()
    if not row:
        raise HTTPException(404)
    details = json.loads(row[0])
    if not details.get("new_subscription") or details.get("gateway_sandbox"):
        raise HTTPException(404)
    return details


def renewal_options(db, uid, order_id):
    source = renewal_source(db, uid, order_id)
    program = studio.latest(db)[1]
    plan = next((p for p in sale_plans(db, catalog(db, require_card=False))
                 if p["id"] == source["plan_id"] and p["duration_days"] >= 2), None)
    row = db.execute("SELECT mode,price FROM renewal_rules WHERE original=? AND customer=?",
                     (order_id, uid)).fetchone()
    return dict(mode=row[0] if row else "off", consented=row[1] if row else 0,
                revision=offer_revision(plan) if plan else "", price=plan["price_toman"] if plan else 0,
                title=plan["title_fa"] if plan else "", wallet=program.autopay and studio.allowed(program, "WALLET"))


@app.get("/v1/customer/renewals/{order_id}")
def options(request: IncomingRequest, order_id: str):
    uid = customers.require(request)["id"]
    with transaction(write=False) as db:
        return renewal_options(db, uid, order_id)


@app.post("/v1/customer/renewals/{order_id}")
def configure_renewal(request: IncomingRequest, order_id: str, body: RenewalConsent):
    customers.protect(request)
    uid = customers.require(request)["id"]
    with transaction() as db:
        if body.mode == "off":
            db.execute("DELETE FROM renewal_rules WHERE customer=? AND original=?", (uid, order_id))
            return {"mode": "off"}
        quote = renewal_options(db, uid, order_id)
        if body.mode == "wallet" and (not quote["wallet"] or not quote["price"] or
                quote["price"] != int(body.price) or quote["revision"] != body.revision):
            raise HTTPException(409, "OFFER_CHANGED")
        db.execute("""INSERT INTO renewal_rules VALUES(?,?,?,?,?,?,?) ON CONFLICT(original)
            DO UPDATE SET mode=excluded.mode,price=excluded.price,revision=excluded.revision,
            nonce=excluded.nonce,scheduled=excluded.scheduled""",
            (order_id,uid,body.mode,int(body.price),body.revision,uuid4().hex,now()))
        return renewal_options(db, uid, order_id)


def monitor_renewal():
    current = now()
    with transaction() as db:
        rule = db.execute("SELECT * FROM renewal_rules WHERE scheduled<=? ORDER BY scheduled LIMIT 1",
                          (current,)).fetchone()
        if not rule:
            return False
        uid, original = rule["customer"], rule["original"]
        db.execute("UPDATE renewal_rules SET scheduled=? WHERE original=?", (current + 3600000, original))
        try:
            source = renewal_source(db, uid, original)
        except HTTPException:
            db.execute("DELETE FROM renewal_rules WHERE original=?", (original,))
            return True
    target = provisioning.panel_username(original)
    account = provisioning.renewal_account(target, provision_config())
    if account.get("note") != "PasarGuard Plus order " + original or not account.get("expire"):
        return True
    expiry = provisioning.expiration_ms(account["expire"])
    key = f"renew:{original}:{expiry}"
    with transaction() as db:
        if not db.execute("SELECT 1 FROM renewal_rules WHERE nonce=?", (rule["nonce"],)).fetchone():
            return True
        db.execute("INSERT OR REPLACE INTO renewal_snapshot VALUES(?,?,?)",(original,current,expiry))
        if account.get("status") != "active" or not current < expiry <= current + 3*studio.DAY:
            return True
        notice = db.execute("INSERT OR IGNORE INTO club_notes VALUES(?,?,?,?,?)", (
            key, uid, "کمتر از سه روز از اشتراک " + source["plan_title_fa"] + " باقی مانده است.", 0, current))
        if notice.rowcount and rule["mode"] == "reminder":
            studio.expiry_offer(db,uid,key,current)
    if rule["mode"] != "wallet" or expiry > current + studio.DAY:
        return True
    body = OrderRequest(plan_id=source["plan_id"], payment_method="WALLET", expected_price_toman=rule["price"],
                        expected_offer_revision=rule["revision"])
    try:
        # Reuse the production debit, replay and provisioning path, even after a worker restart.
        result = submit_order(body, key, None, BillingActor(account_owner(uid), target, uid),
                              (original, rule["nonce"], expiry))
        suffix = ":ok"
        message = "تمدید از کیف پول ثبت شد. شناسهٔ سفارش " + result["id"]
    except HTTPException as error:
        if error.status_code != 409:
            raise
        suffix = ":failed"
        message = "تمدید خودکار انجام نشد. قیمت پلن، موجودی و وضعیت اشتراک را بررسی کنید."
    with transaction() as db:
        db.execute("INSERT OR IGNORE INTO club_notes VALUES(?,?,?,?,?)", (key+suffix,uid,message,0,now()))
    return True


def replay_order(db, actor, key, body):
    previous = db.execute("SELECT * FROM orders WHERE owner=? AND request_key=?", (actor.owner, key)).fetchone()
    if previous is None:
        return None
    details = json.loads(previous["details"])
    if details.get("discount_code", "") != (body.discount_code or "").upper():
        raise HTTPException(409, "ORDER_IDEMPOTENCY_CONFLICT")
    target = details.get("renewal_target")
    if target is None and not details.get("new_subscription"):
        target = details.get("subscriber")  # Compatibility with older renewal rows.
    if (details["plan_id"], details["payment_method"], target) != (body.plan_id, body.payment_method, actor.subscriber):
        raise HTTPException(409, "ORDER_IDEMPOTENCY_CONFLICT")
    return present(previous)


@app.post("/v1/billing/orders")
def create_order(body: OrderRequest, idempotency_key: Annotated[UUID, Header()], request: IncomingRequest,
                 actor=Depends(billing_actor)):
    return submit_order(body, str(idempotency_key), request, actor)


class GiftRequest(BaseModel):
    recipient: str = Field(pattern=r"^[0-9A-F]{12}$")
    plan: str = Field(max_length=100)
    price: str = Field(pattern=r"^[0-9]{1,14}$")
    revision: str = Field(pattern=r"^[a-f0-9]{64}$")
    key: str = Field(pattern=r"^[a-f0-9-]{36}$")


@app.get("/v1/customer/gifts")
def gift_options(request: IncomingRequest):
    uid = customers.require(request)["id"]
    with transaction(write=False) as db:
        program = studio.latest(db)[1]
        if not program.gifts or not studio.allowed(program, "WALLET"):
            raise HTTPException(409)
        plans = sale_plans(db, catalog(db, require_card=False))
        return {"balance":wallet_balance(db, uid),"offers":[dict(id=p["id"], title=p["title_fa"],
            price=p["price_toman"], revision=offer_revision(p)) for p in plans[:100]]}


@app.post("/v1/customer/gifts")
def buy_gift(request: IncomingRequest, body: GiftRequest):
    customers.protect(request)
    payer = customers.require(request)
    customers.rate(request, "gift", payer["email"], source_limit=30, email_limit=8, window=3600000)
    with transaction(write=False) as db:
        recipient = db.execute("SELECT customer FROM club WHERE invite=?", (body.recipient,)).fetchone()
        if not recipient or recipient[0] == payer["id"]:
            raise HTTPException(409)
    key = "gift:" + secret_digest(payer["id"] + ":" + body.key)
    order = OrderRequest(plan_id=body.plan,payment_method="WALLET",expected_price_toman=int(body.price),
                         expected_offer_revision=body.revision)
    target = BillingActor(account_owner(recipient[0]), None, recipient[0])
    submit_order(order, key, request, target, gift=(payer["id"], body.recipient))
    return {"ok":True}


def submit_order(body, idempotency_key, request, actor, consent=None, gift=None):
    owner = actor.owner
    payer = gift[0] if gift else actor.account_id
    if body.payment_method not in ("CARD_TO_CARD", "WALLET", "ONLINE_GATEWAY") or (body.discount_code and body.expected_price_toman is None):
        raise HTTPException(422, "Unsupported payment method or discount")
    with_wallet = body.payment_method == "WALLET"
    with_gateway = body.payment_method == "ONLINE_GATEWAY"
    if with_wallet and not actor.account_id:
        raise HTTPException(401)
    key = str(idempotency_key)
    with transaction(write=False) as db:
        if previous := replay_order(db, actor, key, body):
            return previous
    gateway = gateway_config() if with_gateway else None
    if with_gateway and (gateway is None or not gateway.enabled):
        raise HTTPException(503, "GATEWAY_UNAVAILABLE")
    if actor.is_guest:
        ensure_guest_checkout()
    else:
        try:
            account = provisioning.renewal_account(actor.subscriber, provision_config())
        except provisioning.PanelError:
            raise HTTPException(503, "RENEWAL_UNAVAILABLE") from None
        if account.get("status") == "disabled":
            raise HTTPException(409, "SUBSCRIPTION_DISABLED")
    with transaction() as db:
        if previous := replay_order(db, actor, key, body):
            return previous
        if gift:
            if not studio.latest(db)[1].gifts or db.execute(
                    "SELECT 1 FROM gift_log WHERE payer=? AND (request_key=? OR (recipient=? AND created>?))",
                    (payer,key,owner,now()-studio.DAY)).fetchone():
                raise HTTPException(409, "GIFT_UNAVAILABLE")
        if consent:
            original, nonce, expiry = consent
            if (not studio.latest(db)[1].autopay or
                    not db.execute("SELECT 1 FROM renewal_rules WHERE original=? AND nonce=? AND mode='wallet'",
                               (original, nonce)).fetchone() or account.get("status") != "active" or
                    account.get("note") != "PasarGuard Plus order " + original or not account.get("expire") or
                    provisioning.expiration_ms(account["expire"]) != expiry or now() >= expiry):
                raise HTTPException(409, "CONSENT_CHANGED")
            renewal_source(db, actor.account_id, original)
            if db.execute("""SELECT 1 FROM orders WHERE json_extract(details,'$.renewal_target')=?
                AND ((status='APPROVED' AND created>=?) OR status='PENDING_REVIEW'
                    OR (status='AWAITING_RECEIPT' AND expires>?))""", (actor.subscriber, now()-studio.DAY, now())).fetchone():
                raise HTTPException(409, "RECENT_RENEWAL")
        if not studio.allowed(studio.latest(db)[1], body.payment_method):
            raise HTTPException(409, "SALES_PAUSED")
        if with_gateway and gateway_config(db) != gateway:
            raise HTTPException(409, "GATEWAY_UNAVAILABLE")
        current = now()
        recent = db.execute(
            "SELECT count(*) FROM orders WHERE owner=? AND created>?",
            (owner, current - WINDOW_MS),
        ).fetchone()[0]
        if recent >= 5:
            raise HTTPException(429)
        if actor.is_guest:
            source = reservation_source(request)
            budget = db.execute(
                """SELECT count(*), count(CASE WHEN source=? THEN 1 END)
                   FROM guest_reservations WHERE created>?""", (source, current - WINDOW_MS),
            ).fetchone()
            pending = db.execute(
                """SELECT 1 FROM orders WHERE owner=? AND (
                   (status='AWAITING_RECEIPT' AND expires>?) OR (
                       status='PENDING_REVIEW' AND (
                           COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')<>'ONLINE_GATEWAY'
                           OR expires>?
                       )
                   ))""", (owner, current, current),
            ).fetchone()
            if budget[0] >= 120 or budget[1] >= 5 or pending:
                raise HTTPException(429)
        config = catalog(db, require_card=not (with_gateway or with_wallet))
        plan = next((p for p in sale_plans(db, config) if p["id"] == body.plan_id), None)
        if plan is None:
            raise HTTPException(404)
        if plan["category"] != "RENEW":
            raise HTTPException(422)
        price = plan["price_toman"]
        if body.discount_code:
            quote = reward_quote(db, owner, plan, body.discount_code.upper())
            if not quote["valid"] or (with_gateway and gateway.mode == "sandbox"):
                raise HTTPException(409, "DISCOUNT_UNAVAILABLE")
            price -= quote["discount_amount_toman"]
        if body.expected_price_toman is not None and body.expected_price_toman != price:
            raise HTTPException(409, "PRICE_CHANGED")
        if body.expected_offer_revision is not None and body.expected_offer_revision != offer_revision(plan):
            raise HTTPException(409, "OFFER_CHANGED")
        if not actor.is_guest:
            try:
                changes, _ = provisioning.renewal_changes(account, plan, current)
            except provisioning.PanelError:
                raise HTTPException(503, "RENEWAL_UNAVAILABLE") from None
            if not any(account.get(key) != value for key, value in changes.items()):
                raise HTTPException(409, "RENEWAL_NOT_APPLICABLE")
        if with_gateway or with_wallet:
            if with_wallet and wallet_balance(db, payer) < price:
                raise HTTPException(409, "INSUFFICIENT_WALLET")
            # These orders must not match incoming bank deposits. The unique amount
            # column holds a negative marker; the public amount comes from the order.
            lowest = db.execute("SELECT MIN(amount) FROM orders").fetchone()[0]
            amount = min(lowest or 0, 0) - 1
        else:
            used = reserved_amounts(db, price)
            amount = next((n for n in range(price, price + 1000) if n not in used), None)
            if amount is None:
                raise HTTPException(503, "Payment amount range exhausted")
        details = {
            "plan_id": plan["id"],
            "plan_title_fa": plan["title_fa"],
            "plan_title_en": plan["title_en"],
            "plan_category": plan["category"],
            "payment_method": body.payment_method,
            "base_price_toman": price,
            "destination_card": config["destination_card"],
            "subscriber": actor.subscriber or "خرید اشتراک جدید",
        }
        if body.discount_code:
            details.update(discount_code=quote["code"], discount_toman=quote["discount_amount_toman"])
        if plan.get("campaign_id"):
            details.update(campaign_id=plan["campaign_id"], discount_toman=plan["old_price_toman"] - price)
        details["purchased_plan"] = {key: plan[key] for key in ("duration_days", "data_limit_gb", "max_devices")}
        if actor.is_guest:
            details["new_subscription"] = True
        else:
            origin = db.execute(
                """SELECT r.order_id FROM customer_refunds r WHERE 'pg_' || substr(r.order_id,1,28)=?""",
                (actor.subscriber,),
            ).fetchone()
            if origin:
                raise HTTPException(409, "SUBSCRIPTION_CANCELLED")
            details["renewal_target"] = actor.subscriber
        if with_wallet:
            details["wallet_paid_toman"] = price
        if with_gateway:
            details["gateway_sandbox"] = gateway.mode == "sandbox"
            details["destination_card"] = dict.fromkeys(config["destination_card"], "")
        order_id = uuid4().hex
        db.execute("INSERT INTO orders VALUES (?,?,?,?,?,?,?,?)", (
            order_id, owner, key, amount, "AWAITING_RECEIPT", current,
            current + WINDOW_MS, json.dumps(details),
        ))
        if actor.is_guest:
            db.execute("INSERT INTO guest_reservations VALUES (?,?,?)", (order_id, source, current))
        if with_gateway:
            db.execute("INSERT INTO tetrapay_payments (order_id, mode) VALUES (?, ?)", (order_id, gateway.mode))
        if with_wallet:
            db.execute("INSERT INTO wallet_debits VALUES (?, ?, ?, ?)", (order_id, payer, price, current))
            decide(db, order_id, "APPROVED", "WALLET_PAID")
            if gift:
                db.execute("INSERT INTO gift_log VALUES (?,?,?,?,?)", (payer,key,owner,order_id,current))
                for uid, text in [(payer, f"هدیه به {gift[1]} · {price:,} تومان از کیف پول · {order_id}"),
                                  (actor.account_id, "یک اشتراک هدیه گرفتید. از بخش سفارش‌ها آن را باز کنید.")]:
                    db.execute("INSERT INTO club_notes VALUES(?,?,?,?,?)",(uuid4().hex,uid,text,0,current))
        return present(db.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone())


TETRAPAY_MAX_WEBHOOK = 16 * 1024
TETRAPAY_TOKEN = re.compile(r"[A-Za-z0-9_-]{1,128}")
TETRAPAY_RETURN_PATH = "/v1/billing/tetrapay/return"
TETRAPAY_WEBHOOK_PATH = "/v1/billing/tetrapay/webhook"


def tetrapay_order(db, order_id, owner=None):
    query = """SELECT o.*, g.mode AS gateway_mode, g.token AS gateway_token,
                      g.payment_url, g.payable_rials, g.start_after, g.verify_after
               FROM tetrapay_payments g JOIN orders o ON o.id=g.order_id
               WHERE o.id=?"""
    row = db.execute(query if owner is None else query + " AND o.owner=?",
                     (order_id,) if owner is None else (order_id, owner)).fetchone()
    if row is None:
        raise HTTPException(404)
    return row


def gateway_config_for(db, mode):
    config = gateway_config(db)
    if config is None or config.mode != mode:
        raise HTTPException(503, "GATEWAY_UNAVAILABLE")
    return config


def gateway_rials(value):
    # The v1 response represents rial amounts as strings, including all fees.
    if not isinstance(value, str) or not re.fullmatch(r"[0-9]{1,16}", value):
        raise HTTPException(502, "GATEWAY_INVALID_RESULT")
    return int(value)


def validate_gateway_order(row, result):
    details = json.loads(row["details"])
    base_rials = details["base_price_toman"] * 10
    if (("sandbox" in result and result["sandbox"] is not (row["gateway_mode"] == "sandbox"))
            or result.get("token") != row["gateway_token"]
            or result.get("order_id") != row["id"]
            or result.get("currency", "IRR") != "IRR"
            or gateway_rials(result.get("amount")) != base_rials
            or gateway_rials(result.get("payable_amount")) != row["payable_rials"]):
        raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")
    return base_rials


def apply_gateway_result(db, row, result):
    base_rials = validate_gateway_order(row, result)
    status = result.get("status")
    if status not in ("created", "pending", "paid", "expired"):
        raise HTTPException(502, "GATEWAY_INVALID_RESULT")
    if row["status"] in ("APPROVED", "REJECTED"):
        return
    if status == "paid":
        if (row["payable_rials"] < base_rials
                or result.get("partial", False) is not False
                or gateway_rials(result.get("received_amount")) != row["payable_rials"]):
            # A provider-approved partial transfer cannot buy the full service.
            raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")
        sandbox = row["gateway_mode"] == "sandbox"
        payment_checks.finish(db, row["id"], now(), "DONE")
        decide(db, row["id"], "APPROVED", "TETRAPAY_TEST_PAID" if sandbox else "TETRAPAY_PAID",
               provision=not sandbox)
    elif status == "expired":
        payment_checks.finish(db, row["id"], now(), "DONE")
        db.execute("UPDATE orders SET status='EXPIRED' WHERE id=?", (row["id"],))
    elif status == "pending" and row["status"] == "AWAITING_RECEIPT":
        db.execute("UPDATE orders SET status='PENDING_REVIEW' WHERE id=?", (row["id"],))


@app.post("/v1/billing/orders/{order_id}/gateway")
def start_gateway_checkout(order_id: str, actor=Depends(billing_actor)):
    with transaction() as db:
        row = tetrapay_order(db, order_id, actor.owner)
        current = now()
        if row["status"] not in ("AWAITING_RECEIPT", "PENDING_REVIEW") or row["expires"] <= current:
            raise HTTPException(409, "GATEWAY_LINK_CLOSED")
        config = gateway_config_for(db, row["gateway_mode"])
        target = json.loads(row["details"]).get("renewal_target")
        if target and db.execute(
            "SELECT 1 FROM customer_refunds WHERE 'pg_' || substr(order_id,1,28)=?", (target,),
        ).fetchone():
            raise HTTPException(409, "SUBSCRIPTION_CANCELLED")
        if db.execute("SELECT 1 FROM verification_queue WHERE order_id=? AND outcome='REVIEW'",
                      (order_id,)).fetchone():
            raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")
        if row["payment_url"]:
            return JSONResponse({"payment_url": row["payment_url"]}, headers=CHECKOUT_HEADERS)
        if row["start_after"] > current:
            raise HTTPException(429, "GATEWAY_RETRY", headers={"Retry-After": "10"})
        # The provider deduplicates create requests by order ID and amount. Lease the
        # local start to limit concurrent calls without holding a SQLite write lock.
        db.execute("UPDATE tetrapay_payments SET start_after=? WHERE order_id=?", (current + 10_000, order_id))
        amount = json.loads(row["details"])["base_price_toman"] * 10

    origin = setting("BILLING_PUBLIC_URL")
    try:
        result = tetrapay.create(config, order_id, amount, origin + TETRAPAY_RETURN_PATH,
                                 origin + TETRAPAY_WEBHOOK_PATH)
    except tetrapay.TetraPayError:
        raise HTTPException(503, "GATEWAY_UNAVAILABLE") from None
    token = result.get("token")
    payable = gateway_rials(result.get("payable_amount"))
    url = result.get("payment_url")
    if (not isinstance(token, str) or TETRAPAY_TOKEN.fullmatch(token) is None
            or not isinstance(url, str)
            or gateway_rials(result.get("amount")) != amount or payable < amount):
        raise HTTPException(502, "GATEWAY_INVALID_RESULT")
    expiry = result.get("expires_at")
    if not isinstance(expiry, str) or not expiry:
        raise HTTPException(502, "GATEWAY_INVALID_RESULT")
    try:
        expires = expiration_ms(expiry)
    except provisioning.PanelError:
        raise HTTPException(502, "GATEWAY_INVALID_RESULT") from None

    with transaction() as db:
        row = tetrapay_order(db, order_id, actor.owner)
        taken = db.execute("SELECT order_id FROM tetrapay_payments WHERE token=?", (token,)).fetchone()
        if ((row["gateway_token"] and row["gateway_token"] != token)
                or (taken and taken["order_id"] != order_id)):
            raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")
        if not row["gateway_token"]:
            db.execute("""UPDATE tetrapay_payments SET token=?, payment_url=?, payable_rials=?
                          WHERE order_id=?""", (token, url, payable, order_id))
            db.execute("UPDATE orders SET expires=? WHERE id=?", (expires, order_id))
            payment_checks.enqueue(db, order_id, now())
        # Persist an already-expired provider link too. A delayed signed payment can
        # still be matched to this order even when the link can no longer be opened.
        expired = expires <= now()
    if expired:
        raise HTTPException(409, "GATEWAY_LINK_CLOSED")
    return JSONResponse({"payment_url": url}, headers=CHECKOUT_HEADERS)


def process_verification_job():
    with transaction(write=False) as db:
        order_id = payment_checks.due(db, now())
    if not order_id:
        return
    try:
        verify_gateway_order(order_id, automatic=True)
    except HTTPException:
        # Retry provider outages with backoff. Invalid payment evidence needs review.
        return


def verify_gateway_order(order_id, owner=None, *, automatic=False):
    with transaction() as db:
        current = now()
        if automatic and payment_checks.due(db, current) != order_id:
            return
        row = tetrapay_order(db, order_id, owner)
        if (row["status"] in ("APPROVED", "REJECTED") or not row["gateway_token"]
                or row["verify_after"] > current):
            return payment_checks.describe(db, [present(row)], current)[0]
        token = row["gateway_token"]
        db.execute("UPDATE tetrapay_payments SET verify_after=? WHERE order_id=?", (current + 10_000, order_id))
        payment_checks.reserve(db, order_id, current)
    try:
        # Release the SQLite write lock before contacting the payment provider.
        with transaction(write=False) as db:
            config = gateway_config_for(db, row["gateway_mode"])
        try:
            result = tetrapay.verify(config, token)
        except tetrapay.TetraPayError:
            raise HTTPException(503, "GATEWAY_UNAVAILABLE") from None
        with transaction() as db:
            apply_gateway_result(db, tetrapay_order(db, order_id, owner), result)
            payment_checks.finish(db, order_id, now(), "WAIT")
            return payment_checks.describe(db, [present(tetrapay_order(db, order_id, owner))], now())[0]
    except HTTPException as error:
        with transaction() as db:
            action = "RETRY" if error.status_code == 503 else "REVIEW"
            payment_checks.finish(db, order_id, now(), action)
        raise


@app.post("/v1/billing/orders/{order_id}/gateway/verify")
def verify_gateway_checkout(order_id: str, actor=Depends(billing_actor)):
    order = verify_gateway_order(order_id, actor.owner)
    return JSONResponse(order, headers=CHECKOUT_HEADERS)


@app.get(TETRAPAY_RETURN_PATH)
def tetrapay_return(token: str = Query(default="", max_length=128)):
    order_id = None
    if TETRAPAY_TOKEN.fullmatch(token):
        with transaction(write=False) as db:
            row = db.execute("SELECT order_id FROM tetrapay_payments WHERE token=?", (token,)).fetchone()
        if row:
            order_id = row["order_id"]
            try:
                # The callback's status query parameter is deliberately ignored.
                verify_gateway_order(order_id)
            except HTTPException:
                # The user can retry in the app. A signed webhook can settle the
                # same order independently of this browser request.
                pass
    app_link = "pasarguardvpn://payment/callback"
    if order_id and re.fullmatch(r"[a-f0-9]{32}", order_id):
        app_link += "?order_id=" + order_id
    return HTMLResponse(
        '<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1">'
        '<title>پیگیری پرداخت</title><main><h1>پیگیری سفارش</h1>'
        '<p>برای مشاهدهٔ نتیجهٔ تأیید پرداخت، به برنامه برگردید.</p>'
        f'<p><a href="{app_link}">بازگشت به برنامه</a></p>'
        '<p>برای خرید از سایت، سفارش را در <a href="/customer">حساب کاربری</a> یا '
        '<a href="/renew">بخش تمدید با لینک</a> پیگیری کنید. پس از پرداخت دوباره واریز نکنید.</p></main></html>',
        headers=CHECKOUT_HEADERS,
    )


@app.post(TETRAPAY_WEBHOOK_PATH, status_code=204)
async def tetrapay_webhook(request: IncomingRequest):
    config = await asyncio.to_thread(gateway_config)
    if config is None:
        raise HTTPException(503, "GATEWAY_UNAVAILABLE")
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > TETRAPAY_MAX_WEBHOOK:
            raise HTTPException(413, "GATEWAY_WEBHOOK_TOO_LARGE")
        raw.extend(chunk)
    try:
        event = tetrapay.webhook(config, bytes(raw), request.headers.get("X-TetraPay-Signature", ""),
                                request.headers.get("X-TetraPay-Event-Id", ""))
    except tetrapay.TetraPayError:
        raise HTTPException(401, "GATEWAY_WEBHOOK_INVALID") from None
    if (event.get("sandbox", False) is not (config.mode == "sandbox")
            or event.get("event") != "payment.paid" or event.get("status") != "paid"
            or request.headers.get("X-TetraPay-Event") != "payment.paid"):
        raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")

    def record():
        order_id = event.get("order_id")
        if not isinstance(order_id, str) or not re.fullmatch(r"[a-f0-9]{32}", order_id):
            raise HTTPException(404)
        with transaction() as db:
            row = tetrapay_order(db, order_id)
            if row["gateway_mode"] != config.mode:
                raise HTTPException(409, "GATEWAY_PAYMENT_MISMATCH")
            if not row["gateway_token"]:
                # Provider retries on failure. Never attach an unknown token to an
                # order merely because an event arrived before create completed.
                raise HTTPException(503, "GATEWAY_RETRY")
            apply_gateway_result(db, row, event)

    await asyncio.to_thread(record)
    return Response(status_code=204, headers=CHECKOUT_HEADERS)




@app.get("/v1/billing/orders")
def list_orders(limit: int = 50, status: str = "", actor=Depends(billing_actor)):
    if status and status not in ORDER_STATES:
        raise HTTPException(422, "INVALID_ORDER_STATUS")
    with transaction(write=False) as db:
        rows = db.execute(
            """SELECT * FROM orders WHERE owner=? AND (?='' OR
                   CASE WHEN status='AWAITING_RECEIPT' AND expires<=? THEN 'EXPIRED' ELSE status END=?)
               ORDER BY created DESC, id DESC LIMIT ?""",
            (actor.owner, status, now(), status, min(max(limit, 1), 100)),
        )
        return {"orders": payment_checks.describe(db, [present(row) for row in rows], now())}


@app.get("/v1/billing/orders/{order_id}")
def get_order(order_id: str, actor=Depends(billing_actor)):
    owner = actor.owner
    with transaction(write=False) as db:
        row = db.execute("SELECT * FROM orders WHERE id=? AND owner=?", (order_id, owner)).fetchone()
        if not row:
            raise HTTPException(404)
        return payment_checks.describe(db, [present(row)], now())[0]


@app.get("/v1/billing/orders/{order_id}/subscription")
def get_purchased_subscription(order_id: str, actor=Depends(billing_actor)):
    if not actor.is_guest:
        raise HTTPException(404)
    with transaction(write=False) as db:
        row = db.execute(
            """SELECT o.status, j.ready, r.order_id AS cancelled,
                      json_extract(o.details, '$.new_subscription') AS new_subscription FROM orders o
               LEFT JOIN provisioning_jobs j ON j.order_id=o.id
               LEFT JOIN customer_refunds r ON r.order_id=o.id WHERE o.id=? AND o.owner=?""", (order_id, actor.owner),
        ).fetchone()
        if not row or not row["new_subscription"]:
            raise HTTPException(404)
        if row["cancelled"]:
            raise HTTPException(409, "SUBSCRIPTION_CANCELLED")
        if row["status"] != "APPROVED" or not row["ready"]:
            raise HTTPException(409, "SUBSCRIPTION_PENDING")
    try:
        return {"subscription_url": provisioning.read_subscription(order_id, provision_config())}
    except provisioning.PanelError:
        raise HTTPException(503, "SUBSCRIPTION_UNAVAILABLE") from None


def parse_blu_deposit(lines):
    if len(lines) != 6 or lines[:2] != ["بلو", "واریز پول"]:
        return None
    amount = re.fullmatch(rf"[^،]{{1,120}} عزیز،\s*({RIAL_NUMBER})\s*ریال به حساب شما نشست[.؟]?", lines[2])
    balance = re.fullmatch(rf"موجودی:\s*({RIAL_NUMBER})\s*ریال", lines[3])
    clock = re.fullmatch(r"([0-9]{1,2}):([0-9]{2})", lines[4])
    date = re.fullmatch(r"(1[34][0-9]{2})[./]([0-9]{1,2})[./]([0-9]{1,2})", lines[5])
    if not (amount and balance and clock and date):
        return None
    rials = int(amount[1].translate(SEPARATORS))
    if rials <= 0 or rials % 10:
        return None
    try:
        stamp = JalaliDateTime(*map(int, date.groups()), *map(int, clock.groups())).togregorian()
    except ValueError:
        return None
    minute = int(stamp.replace(tzinfo=ZoneInfo("Asia/Tehran")).timestamp()) * 1000
    digest = secret_digest(f"blu:{minute}:{rials}:{int(balance[1].translate(SEPARATORS))}")
    return rials // 10, digest, minute


def parse_deposit(text):
    """Match the deposit template selected for this destination account."""
    sms_format = os.getenv("SMS_FORMAT", "account")
    normalized = text.translate(DIGITS)
    if sms_format == "blu":
        return parse_blu_deposit([line.strip() for line in normalized.splitlines() if line.strip()])
    normalized = normalized.translate(SEPARATORS)
    lines = [line.strip() for line in normalized.splitlines() if line.strip()]
    accounts = [match[1] for line in lines if (match := re.fullmatch(
        r"(?:حساب|Save)\s*[:：]\s*([0-9.-]+)", line, re.IGNORECASE
    ))]
    account = os.getenv("SMS_ACCOUNT", "")
    if not account or accounts != [account]:
        return None
    pasargad = any(re.match(r"Save\s*[:：]", line, re.IGNORECASE) for line in lines)
    pattern = r"\+\s*([0-9]{1,12})" if pasargad else r"واریز\s*[:：]\s*([0-9]{1,12})\s*ریال"
    values = [match[1] for line in lines if (match := re.fullmatch(pattern, line))]
    if len(values) != 1 or int(values[0]) <= 0 or int(values[0]) % 10:
        return None
    return int(values[0]) // 10, secret_digest("\n".join(lines)), None


class BankMessage(BaseModel):
    key: str | None = Field(default=None, max_length=4096)
    text: str | None = Field(default=None, max_length=4096)


@app.post("/web/shop/payments/card-deposit/webhook")
def bank_webhook(body: BankMessage, x_webhook_secret: str = Header(default="")):
    if not hmac.compare_digest(x_webhook_secret.encode(), setting("SMS_WEBHOOK_SECRET").encode()):
        raise HTTPException(401)
    deposit = parse_deposit(body.key or body.text or "")
    if deposit is None:
        return {"result": "ignored"}
    amount, digest, sms_minute = deposit
    with transaction() as db:
        if db.execute("SELECT 1 FROM deposits WHERE digest=?", (digest,)).fetchone():
            return {"result": "duplicate"}
        received = now()
        if sms_minute is not None and not received - WINDOW_MS - MINUTE_MS < sms_minute <= received:
            return {"result": "ignored"}
        # Blu timestamps have minute precision. Allow orders created during that minute,
        # while excluding orders created in any later minute.
        latest_creation = received if sms_minute is None else min(received, sms_minute + MINUTE_MS - 1)
        row = db.execute(
            """SELECT id FROM orders WHERE amount=? AND status IN ('AWAITING_RECEIPT','PENDING_REVIEW')
               AND created<=? AND expires>? AND COALESCE(json_extract(details,'$.payment_method'),'CARD_TO_CARD')='CARD_TO_CARD'""", (amount, latest_creation, received)
        ).fetchone()
        order_id = row["id"] if row else None
        db.execute("INSERT INTO deposits VALUES (?,?,?,?)", (digest, amount, received, order_id))
        if order_id:
            decide(db, order_id, "APPROVED", "SMS_APPROVED")
        return {"result": "matched" if order_id else "no_match"}


def decide(db, order_id, status, audit, reason=None, *, provision=True):
    timestamp = now()
    row = db.execute("SELECT details FROM orders WHERE id=?", (order_id,)).fetchone()
    details = json.loads(row["details"])
    details["reviewed_at_ms"] = timestamp
    if status == "APPROVED" and audit not in ("WALLET_PAID", "TETRAPAY_TEST_PAID"):
        details["verification_state"] = {
            "SMS_APPROVED": "BANK_CONFIRMED", "TETRAPAY_PAID": "GATEWAY_CONFIRMED"
        }.get(audit, "ADMIN_CONFIRMED")
    if audit == "ADMIN_REJECTED" and reason:
        details["rejection_reason_fa"] = reason
    if provision and status == "APPROVED" and (details.get("new_subscription") or details.get("renewal_target")):
        studio.milestone_bonus(db,order_id,details)
        details["activation_status"] = "PENDING"
        db.execute("INSERT OR IGNORE INTO provisioning_jobs (order_id, next_run) VALUES (?, ?)", (order_id, timestamp))
    db.execute("UPDATE orders SET status=?, details=? WHERE id=?", (status, json.dumps(details), order_id))
    db.execute("INSERT INTO decisions(order_id, decision, timestamp, reason) VALUES (?,?,?,?)",
               (order_id, audit, timestamp, reason))


def receipt_jpeg(upload):
    payload = upload.file.read(MAX_RECEIPT_BYTES + 1)
    if len(payload) > MAX_RECEIPT_BYTES:
        raise HTTPException(413, "RECEIPT_TOO_LARGE")
    try:
        with Image.open(BytesIO(payload), formats=("JPEG", "PNG", "WEBP")) as source:
            if source.width * source.height > 16_000_000 or getattr(source, "is_animated", False):
                raise ValueError("Image dimensions exceed the limit")
            image = ImageOps.exif_transpose(source).convert("RGB")
            image.thumbnail((1600, 1600))
            cleaned = BytesIO()
            image.save(cleaned, format="JPEG", quality=84, optimize=True)
    except (OSError, ValueError, Image.DecompressionBombError):
        raise HTTPException(400, "INVALID_RECEIPT_IMAGE") from None
    if cleaned.tell() > MAX_RECEIPT_BYTES:
        raise HTTPException(413, "RECEIPT_TOO_LARGE")
    return cleaned.getvalue(), hashlib.sha256(payload).hexdigest()


def receipt_order(db, order_id, owner):
    row = db.execute("SELECT * FROM orders WHERE id=? AND owner=?", (order_id, owner)).fetchone()
    if not row:
        raise HTTPException(404)
    if row["status"] not in ("AWAITING_RECEIPT", "PENDING_REVIEW", "APPROVED"):
        raise HTTPException(409, "ORDER_CLOSED")
    if json.loads(row["details"]).get("payment_method") != "CARD_TO_CARD":
        raise HTTPException(409, "RECEIPT_NOT_APPLICABLE")
    if row["status"] == "AWAITING_RECEIPT" and row["expires"] <= now():
        raise HTTPException(409, "PAYMENT_WINDOW_EXPIRED")
    return row


@app.post("/v1/billing/orders/{order_id}/receipt")
def submit_reference(order_id: str, tracking_number: str = Form(default="", max_length=64),
                     payer_card_last4: str = Form(default="", max_length=4),
                     receipt_image: Annotated[UploadFile | None, File()] = None, actor=Depends(billing_actor)):
    reference = tracking_number.strip().translate(DIGITS)
    last4 = payer_card_last4.strip().translate(DIGITS)
    if ((not reference and receipt_image is None) or (reference and not re.fullmatch(r"[0-9]{4,64}", reference))
            or (last4 and not re.fullmatch(r"[0-9]{4}", last4))):
        raise HTTPException(400, "RECEIPT_DETAILS_REQUIRED")
    # Verify ownership before decoding, and verify again under the write lock.
    with transaction(write=False) as db:
        receipt_order(db, order_id, actor.owner)
    image, upload_digest = receipt_jpeg(receipt_image) if receipt_image is not None else (None, None)
    with transaction() as db:
        row = receipt_order(db, order_id, actor.owner)
        data = json.loads(row["details"])
        fields = {"tracking_number": reference, "payer_card_last4": last4}
        if any(value and data.get(field) not in (None, "", value) for field, value in fields.items()):
            raise HTTPException(409, "RECEIPT_CONFLICT")
        if image is not None:
            current_image = db.execute("SELECT image FROM receipts WHERE order_id=?", (order_id,)).fetchone()
            if current_image and not hmac.compare_digest(current_image["image"], image):
                raise HTTPException(409, "RECEIPT_CONFLICT")
            if not current_image:
                try:
                    db.execute("INSERT INTO receipt_fingerprints VALUES (?, ?)", (receipt_digest(image), order_id))
                except sqlite3.IntegrityError:
                    raise HTTPException(409, "RECEIPT_ALREADY_USED") from None
                db.execute("INSERT INTO receipts (order_id, image, uploaded) VALUES (?, ?, ?)", (order_id, image, now()))
                fields["has_receipt_image"] = True
                fields["receipt_upload_sha256"] = upload_digest
        changes = {field: value for field, value in fields.items() if value and data.get(field) != value}
        status = "PENDING_REVIEW" if row["status"] == "AWAITING_RECEIPT" else row["status"]
        if not changes and row["status"] == status:
            return present(row)  # Lost response and exact retry leave the revision unchanged.
        data.update(changes)
        data.setdefault("submitted_at_ms", now())
        data["receipt_revision"] = data.get("receipt_revision", 0) + 1
        db.execute("UPDATE orders SET details=?, status=? WHERE id=?", (json.dumps(data), status, order_id))
        return present(db.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone())


def verify_admin_origin(request):
    if request.headers.get("origin") != setting("BILLING_PUBLIC_URL"):
        raise HTTPException(403)


customers = customer_accounts.CustomerAccounts(transaction, secret_digest, now, reservation_source, verify_admin_origin)
app.include_router(customers.router)


def account_owner(account_id):
    return secret_digest("customer-account:" + account_id)


def wallet_balance(db, account_id):
    return db.execute("""SELECT
        (SELECT COALESCE(SUM(amount), 0) FROM manual_credit WHERE customer_id=?) +
        (SELECT COALESCE(SUM(amount), 0) FROM wallet_entries WHERE customer_id=?) -
        (SELECT COALESCE(SUM(amount), 0) FROM wallet_debits WHERE customer_id=?)
    """, (account_id, account_id, account_id)).fetchone()[0]


@app.get("/v1/customer/wallet")
def customer_wallet(request: IncomingRequest):
    account = customers.require(request)
    with transaction(write=False) as db:
        balance = wallet_balance(db, account["id"])
        refunds = [dict(row) for row in db.execute(
            """SELECT order_id, CASE WHEN finished IS NULL THEN NULL ELSE amount END AS amount,
               requested, finished FROM customer_refunds WHERE customer_id=? ORDER BY requested DESC LIMIT 100""",
            (account["id"],),
        )]
        entries = []
        for row in db.execute(
            """SELECT m.amount, COALESCE(n.created, 0) AS created, COALESCE(n.message, 'شارژ کیف پول') AS title
               FROM manual_credit m LEFT JOIN club_notes n ON n.key=m.key WHERE m.customer_id=?""",
            (account["id"],),
        ):
            entries.append({"kind": "credit", "amount": row["amount"], "created": row["created"],
                            "title": row["title"], "source": "manual"})
        for row in db.execute(
            """SELECT e.order_id, e.amount, e.created,
                      COALESCE(json_extract(o.details, '$.plan_title_fa'), 'سفارش') AS title
               FROM wallet_entries e LEFT JOIN orders o ON o.id=e.order_id WHERE e.customer_id=?""",
            (account["id"],),
        ):
            entries.append({"kind": "credit", "amount": row["amount"], "created": row["created"],
                            "title": "بازگشت وجه · " + row["title"], "source": "refund",
                            "order_id": row["order_id"]})
        for row in db.execute(
            """SELECT d.order_id, d.amount, d.created,
                      COALESCE(json_extract(o.details, '$.plan_title_fa'), 'سفارش') AS title
               FROM wallet_debits d LEFT JOIN orders o ON o.id=d.order_id WHERE d.customer_id=?""",
            (account["id"],),
        ):
            entries.append({"kind": "debit", "amount": row["amount"], "created": row["created"],
                            "title": "پرداخت از کیف پول · " + row["title"], "source": "order",
                            "order_id": row["order_id"]})
        entries.sort(key=lambda item: item["created"], reverse=True)
    return {"balance_toman": balance, "refunds": refunds, "entries": entries[:100]}


@app.post("/v1/billing/orders/{order_id}/transfer-ticket")
def order_transfer_ticket(order_id: str, x_purchase_token: str = Header(default="")):
    if not re.fullmatch(r"[0-9a-f]{64}", x_purchase_token):
        raise HTTPException(401)
    owner = secret_digest("purchase:" + x_purchase_token)
    ticket = secrets.token_urlsafe(32)
    with transaction() as db:
        row = db.execute("""SELECT 1 FROM orders o JOIN provisioning_jobs j ON j.order_id=o.id
                            WHERE o.id=? AND o.owner=? AND j.ready=1 AND o.status='APPROVED'""",
                         (order_id, owner)).fetchone()
        if not row:
            raise HTTPException(404)
        db.execute("DELETE FROM customer_order_transfers WHERE expires<=?", (now(),))
        db.execute("INSERT OR REPLACE INTO customer_order_transfers VALUES (?, ?, ?, ?)",
                   (order_id, owner, secret_digest("transfer:" + ticket), now() + 15 * MINUTE_MS))
    return {"ticket": ticket}


class TransferRequest(BaseModel):
    ticket: str = Field(pattern=r"^[A-Za-z0-9_-]{43}$")


@app.post("/v1/customer/claim")
def claim_customer_order(body: TransferRequest, request: IncomingRequest):
    customers.protect(request)
    account = customers.require(request)
    with transaction() as db:
        ticket = db.execute("SELECT * FROM customer_order_transfers WHERE digest=? AND expires>?",
                            (secret_digest("transfer:" + body.ticket), now())).fetchone()
        if not ticket:
            raise HTTPException(404, "TRANSFER_EXPIRED")
        updated = db.execute("UPDATE orders SET owner=? WHERE id=? AND owner=?",
                             (account_owner(account["id"]), ticket["order_id"], ticket["owner"]))
        if updated.rowcount != 1:
            raise HTTPException(409)
        db.execute("DELETE FROM customer_order_transfers WHERE order_id=?", (ticket["order_id"],))
    return Response(status_code=204)


def cancellation_orders(db, order_id, customer_id, current):
    order = db.execute(
        """SELECT o.owner, o.status, o.details, o.amount, j.ready FROM orders o
           LEFT JOIN provisioning_jobs j ON j.order_id=o.id WHERE o.id=? AND o.owner=?""",
        (order_id, account_owner(customer_id)),
    ).fetchone()
    if not order:
        raise HTTPException(404)
    if order["status"] != "APPROVED" or not order["ready"]:
        raise HTTPException(409, "SUBSCRIPTION_NOT_READY")
    details = json.loads(order["details"])
    if not details.get("new_subscription") or details.get("gateway_sandbox"):
        raise HTTPException(404)
    started = details.get("activation_started_at_ms") or details["reviewed_at_ms"]
    if db.execute("SELECT 1 FROM customer_refunds WHERE order_id=?", (order_id,)).fetchone():
        return None
    end = started + details["purchased_plan"]["duration_days"] * 86_400_000
    renewals = subscription_renewals(db, order_id)
    for renewal in renewals:
        item = json.loads(renewal["details"])
        if (renewal["status"] == "PENDING_REVIEW"
                or (renewal["status"] == "AWAITING_RECEIPT"
                    and (renewal["expires"] > current or renewal["gateway_in_flight"]))):
            raise HTTPException(409, "RENEWAL_IN_PROGRESS")
        if renewal["status"] == "APPROVED":
            if item.get("activation_status") != "READY":
                raise HTTPException(409, "RENEWAL_IN_PROGRESS")
            renewal_end = item["activation_started_at_ms"] + item["purchased_plan"]["duration_days"] * 86_400_000
            if renewal_end > current and renewal["owner"] != order["owner"]:
                raise HTTPException(409, "RENEWAL_OWNER_MISMATCH")
            end = max(end, renewal_end)
    if end <= current:
        raise HTTPException(409, "SUBSCRIPTION_EXPIRED")
    return order, details, renewals


def estimate_refund(order_id, records, timestamp):
    order, details, renewals = records
    try:
        expire = provisioning.refund_account(order_id, provision_config()).get("expire")
        if expiration_ms(expire) <= now():
            raise HTTPException(409, "SUBSCRIPTION_EXPIRED")
        total = refundable_amount(public_order_amount(details, order["amount"]), details, timestamp, expire)
        for renewal in renewals:
            if renewal["status"] == "APPROVED":
                total += refundable_amount(renewal["amount"], json.loads(renewal["details"]), timestamp, expire)
        return total
    except provisioning.PanelError:
        raise HTTPException(503, "PANEL_UNAVAILABLE") from None


def quote_signature(customer_id, order_id, timestamp, amount):
    return secret_digest(f"refund-quote:{customer_id}:{order_id}:{timestamp}:{amount}")


@app.get("/v1/customer/orders/{order_id}/cancel-preview")
def cancel_preview(order_id: str, request: IncomingRequest):
    account = customers.require(request)
    timestamp = now()
    with transaction(write=False) as db:
        records = cancellation_orders(db, order_id, account["id"], timestamp)
        balance = wallet_balance(db, account["id"])
    if records is None:
        raise HTTPException(409, "REFUND_IN_PROGRESS")
    amount = estimate_refund(order_id, records, timestamp)
    token = f"{timestamp}.{amount}.{quote_signature(account['id'], order_id, timestamp, amount)}"
    return {"quote": token, "amount": amount, "balance": balance}


class CancellationRequest(BaseModel):
    quote: str | None = Field(default=None, max_length=110)


@app.post("/v1/customer/orders/{order_id}/cancel")
def cancel_customer_subscription(order_id: str, request: IncomingRequest, body: CancellationRequest | None = None):
    customers.protect(request)
    account = customers.require(request)
    current = now()
    amount = None
    with transaction(write=False) as db:
        records = cancellation_orders(db, order_id, account["id"], current)
    if records is None:
        return Response(status_code=202)
    if body and body.quote is not None:
        match = re.fullmatch(r"(\d{13})\.(\d{1,15})\.([a-f0-9]{64})", body.quote)
        if not match:
            raise HTTPException(409, "REFUND_QUOTE_CHANGED")
        timestamp, quoted = map(int, match.group(1, 2))
        expected = quote_signature(account["id"], order_id, timestamp, quoted)
        if not 0 <= current - timestamp <= 120_000 or not hmac.compare_digest(match[3], expected):
            raise HTTPException(409, "REFUND_QUOTE_CHANGED")
        if estimate_refund(order_id, records, timestamp) != quoted:
            raise HTTPException(409, "REFUND_QUOTE_CHANGED")
        amount = quoted
    with transaction() as db:
        latest = cancellation_orders(db, order_id, account["id"], now())
        if latest is None:
            return Response(status_code=202)
        if latest != records:
            raise HTTPException(409, "REFUND_QUOTE_CHANGED")
        db.execute("""INSERT INTO customer_refunds (order_id, customer_id, requested, next_run, amount)
                      VALUES (?, ?, ?, ?, ?) ON CONFLICT(order_id) DO NOTHING""",
                   (order_id, account["id"], current, current, amount))
    return Response(status_code=202)


def admin_session_digest(token):
    factors = [os.getenv(name, "") for name in ("ADMIN_TOTP_SECRET","ANALYST_PASSWORD","ANALYST_TOTP_SECRET")]
    extra = json.dumps(factors) if any(factors) else ""
    return secret_digest("admin-session:" + setting("ADMIN_PASSWORD") + extra + ":" + token)


def active_admin_session(request):
    token = request.cookies.get(ADMIN_COOKIE, "")
    if not re.fullmatch(r"[A-Za-z0-9_-]{43}", token):
        return None
    digest = admin_session_digest(token)
    with transaction(write=False) as db:
        session = db.execute(
            """SELECT coalesce(i.name,'admin') FROM admin_sessions s
               LEFT JOIN admin_identity i USING(digest)
               WHERE digest=? AND expires>?""", (digest, now()),
        ).fetchone()
        if session:
            request.state.admin_role = session[0]
            return digest
        return None


def administrator(request: IncomingRequest):
    digest = active_admin_session(request)
    if digest is None:
        raise HTTPException(401)
    if request.state.admin_role != "admin" and not (
            request.method == "GET" and request.url.path == "/admin/api/overview"):
        raise HTTPException(403)
    return digest


def log_admin_activity(db, action, timestamp):
    db.execute("INSERT INTO admin_activity (action, timestamp) VALUES (?, ?)", (action, timestamp))


ADMIN_ASSETS = {
    "/admin/dashboard.css": "admin.css",
    "/admin/utilities.css": "admin-utilities.css",
    "/admin/reui.css": "admin-reui.css",
    "/admin/dashboard.js": "admin.js",
    "/admin/login.js": "admin-login.js",
}
ADMIN_REVISIONS = {
    url: hashlib.sha256((WEB / filename).read_bytes()).hexdigest()[:16]
    for url, filename in ADMIN_ASSETS.items()
}


def admin_html(filename):
    html = (WEB / filename).read_text(encoding="utf-8")
    for url, revision in ADMIN_REVISIONS.items():
        html = html.replace(f'"{url}"', f'"{url}?v={revision}"')
    return html


def login_page(message="", status_code=200, headers=None):
    html = admin_html("admin-login.html")
    if message:
        html = html.replace("<!-- login-error -->", f'<p class="login-error" role="alert">{escape(message)}</p>')
    return HTMLResponse(html, status_code=status_code, headers={**ADMIN_HEADERS, **(headers or {})})


@app.get("/admin/login")
def admin_login(request: IncomingRequest):
    if active_admin_session(request):
        return RedirectResponse("/admin", status_code=303)
    return login_page()


@app.post("/admin/login")
def create_admin_session(request: IncomingRequest, username: str = Form(max_length=128),
                         password: str = Form(max_length=4096), otp: str = Form("", max_length=12)):
    verify_admin_origin(request)
    source = reservation_source(request)
    current = now()
    valid = hmac.compare_digest(password.encode(), setting("ADMIN_PASSWORD").encode())
    analyst = os.getenv("ANALYST_PASSWORD", "")
    valid = (username == "admin" and valid) or (
        username == "analyst" and len(analyst) >= 24 and hmac.compare_digest(analyst.encode(), password.encode()))
    with transaction() as db:
        db.execute("DELETE FROM admin_login_attempts WHERE expires<=?", (current,))
        attempt = db.execute(
            "SELECT failures, expires FROM admin_login_attempts WHERE source=?", (source,),
        ).fetchone()
        if attempt and attempt["failures"] >= LOGIN_MAX_FAILURES:
            retry = (attempt["expires"] - current + 999) // 1000
            return login_page("تعداد تلاش‌ها زیاد بود. پس از چند دقیقه دوباره امتحان کنید.", 429,
                              {"Retry-After": str(retry)})
        if not valid or not safeguards.verify(db, otp, current, username):
            db.execute(
                """INSERT INTO admin_login_attempts VALUES (?, 1, ?) ON CONFLICT(source)
                   DO UPDATE SET failures=failures+1""",
                (source, current + LOGIN_WINDOW_MS),
            )
            return login_page("نام کاربری یا رمز عبور صحیح نیست.", 401)
        token = secrets.token_urlsafe(32)
        previous = request.cookies.get(ADMIN_COOKIE, "")
        if re.fullmatch(r"[A-Za-z0-9_-]{43}", previous):
            db.execute("DELETE FROM admin_sessions WHERE digest=?", (admin_session_digest(previous),))
        db.execute("DELETE FROM admin_login_attempts WHERE source=?", (source,))
        db.execute("DELETE FROM admin_sessions WHERE expires<=?", (current,))
        db.execute("INSERT INTO admin_sessions VALUES (?, ?)",
                   (admin_session_digest(token), current + ADMIN_SESSION_SECONDS * 1000))
        db.execute("INSERT INTO admin_identity VALUES(?,?)", (admin_session_digest(token),username))
        log_admin_activity(db, "LOGIN" if username=="admin" else "ANALYST_LOGIN", current)
    response = RedirectResponse("/admin", status_code=303)
    response.set_cookie(ADMIN_COOKIE, token, max_age=ADMIN_SESSION_SECONDS, secure=True, httponly=True,
                        samesite="strict", path="/")
    return response


@app.post("/admin/logout")
def admin_logout(request: IncomingRequest):
    verify_admin_origin(request)
    digest = active_admin_session(request)
    if digest:
        with transaction() as db:
            if db.execute("DELETE FROM admin_sessions WHERE digest=?", (digest,)).rowcount:
                log_admin_activity(db, "LOGOUT", now())
    response = RedirectResponse("/admin/login", status_code=303)
    response.delete_cookie(ADMIN_COOKIE, secure=True, httponly=True, samesite="strict", path="/")
    return response


@app.get("/admin")
def dashboard(request: IncomingRequest):
    if not active_admin_session(request):
        return RedirectResponse("/admin/login", status_code=303)
    return HTMLResponse(admin_html("admin.html"), headers=ADMIN_HEADERS)


@app.get("/admin/dashboard.css")
def dashboard_styles():
    return FileResponse(WEB / "admin.css", media_type="text/css", headers=ADMIN_HEADERS)


@app.get("/admin/utilities.css")
def admin_utilities():
    return FileResponse(WEB / "admin-utilities.css", media_type="text/css", headers=ADMIN_HEADERS)


@app.get("/admin/reui.css")
def admin_reui_styles():
    return FileResponse(WEB / "admin-reui.css", media_type="text/css", headers=ADMIN_HEADERS)


@app.get("/admin/login.js")
def login_script():
    return FileResponse(WEB / "admin-login.js", media_type="text/javascript", headers=ADMIN_HEADERS)


@app.get("/admin/dashboard.js")
def dashboard_script():
    return FileResponse(WEB / "admin.js", media_type="text/javascript", headers=ADMIN_HEADERS)


admin = APIRouter(prefix="/admin", dependencies=[Depends(administrator)])


@admin.get("/api/panel-updates")
def panel_update_status():
    directory = panel_updates.UPDATE_DIR
    state = panel_updates.read_record(directory / "status.json")
    pending = any(
        item.get("id") and item["id"] != state.get(f"{action}_id")
        for action in ("check", "install", "automatic")
        if (item := panel_updates.read_record(directory / "requests" / f"{action}.json"))
    )
    return {key: state.get(key) for key in ("installed", "available", "automatic", "phase", "checked_at")} | {
        "configured": (directory / "requests").is_dir(),
        "online": state.get("heartbeat", 0) > time.time() - 150 or state.get("phase") == "installing",
        "pending": pending,
    }


class PanelUpdateRequest(BaseModel):
    action: Literal["check", "install", "automatic"]
    enabled: bool = False


@admin.post("/api/panel-updates", status_code=202)
def request_panel_update(request: IncomingRequest, body: PanelUpdateRequest):
    verify_admin_origin(request)
    directory = panel_updates.UPDATE_DIR / "requests"
    try:
        panel_updates.write_record(directory / f"{body.action}.json",
                                   {"id": uuid4().hex, "enabled": body.enabled})
    except OSError:
        raise HTTPException(503, "PANEL_UPDATER_UNAVAILABLE") from None
    return {"queued": True}



@admin.get("/api/overview")
def admin_overview(request: IncomingRequest, days: int = 7):
    if days not in (7, 30):
        raise HTTPException(422)
    current = now()
    today = datetime.fromtimestamp(current / 1000, ZoneInfo("Asia/Tehran")).replace(
        hour=0, minute=0, second=0, microsecond=0,
    )
    boundaries = [int((today - timedelta(days=i)).timestamp() * 1000) for i in range(days - 1, -2, -1)]
    with transaction(write=False) as db:
        approved = db.execute(
            """SELECT COALESCE(CASE WHEN json_extract(o.details, '$.payment_method')='ONLINE_GATEWAY'
                      THEN json_extract(o.details, '$.base_price_toman') END,
                      json_extract(o.details, '$.wallet_paid_toman'), json_extract(o.details, '$.reconciled_amount'), o.amount) AS amount,
                      d.timestamp, d.decision FROM decisions d
               JOIN orders o ON o.id=d.order_id
               WHERE d.timestamp>=? AND d.timestamp<=?
               AND d.decision IN ('SMS_APPROVED', 'ADMIN_APPROVED', 'ADMIN_MATCHED', 'WALLET_PAID', 'TETRAPAY_PAID')
               AND o.status='APPROVED'""",
            (boundaries[0], current),
        ).fetchall()
        pending = db.execute("""SELECT count(*) FROM orders WHERE status='PENDING_REVIEW'
            AND COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')='CARD_TO_CARD'""").fetchone()[0]
        unmatched = db.execute(
            "SELECT count(*) FROM deposits WHERE order_id IS NULL AND received BETWEEN ? AND ?",
            (boundaries[0], current),
        ).fetchone()[0]
        recent_orders = [present(row, admin=True) for row in db.execute(
            "SELECT * FROM orders ORDER BY created DESC, id DESC LIMIT 6"
        )]
        review_queue = [present(row, admin=True) for row in db.execute(
            """SELECT * FROM orders WHERE status='PENDING_REVIEW'
               AND COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')='CARD_TO_CARD'
               ORDER BY created, id LIMIT 4"""
        )]
        card = destination_card(db)
        activating = db.execute("SELECT count(*) FROM provisioning_jobs WHERE ready=0").fetchone()[0]
        oldest = db.execute("""SELECT MIN(COALESCE(json_extract(details, '$.submitted_at_ms'), created))
                               FROM orders WHERE status='PENDING_REVIEW'
                               AND COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')='CARD_TO_CARD'""").fetchone()[0]
        oldest_activation = db.execute("""SELECT MIN(COALESCE(json_extract(details, '$.reviewed_at_ms'), created))
                                          FROM provisioning_jobs j JOIN orders o ON o.id=j.order_id
                                          WHERE j.ready=0""").fetchone()[0]
        awaiting = db.execute(
            """SELECT count(*) FROM orders WHERE status='AWAITING_RECEIPT' AND expires>?
               AND COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')='CARD_TO_CARD'""",
            (current,),
        ).fetchone()[0]
    series = []
    for start, end in pairwise(boundaries):
        amounts = [row["amount"] for row in approved if start <= row["timestamp"] < end]
        series.append({"start": start, "amount": sum(amounts), "count": len(amounts)})
    analyst = request.state.admin_role != "admin"
    return {
        "analyst": analyst,
        "series": series,
        "approved_amount": sum(row["amount"] for row in approved),
        "approved_count": len(approved),
        "automatic_count": sum(row["decision"] in ("SMS_APPROVED", "WALLET_PAID", "TETRAPAY_PAID") for row in approved),
        "pending_count": pending,
        "activating_count": activating,
        "unmatched_count": unmatched,
        "orders": [] if analyst else recent_orders,
        "review_queue": [] if analyst else review_queue,
        "oldest_pending_ms": oldest,
        "oldest_activation_ms": oldest_activation,
        "awaiting_count": awaiting,
        "card_last4": "" if analyst else card["number"][-4:],
        "bank": "" if analyst else card["bank"],
        "sms_format": os.getenv("SMS_FORMAT", "account"),
        "sms_account_configured": bool(os.getenv("SMS_ACCOUNT", "")),
    }


def filtered_orders(status, q, receipt, activation="", payment_method=""):
    if ((status and status not in ORDER_STATES) or receipt not in ("", "image")
            or activation not in ("", "pending")
            or payment_method not in ("", "CARD_TO_CARD", "ONLINE_GATEWAY", "WALLET")):
        raise HTTPException(422)
    search = q.strip().translate(DIGITS).lower()
    query = """
        FROM (
            SELECT *, CASE WHEN status='AWAITING_RECEIPT' AND expires<=?
                THEN 'EXPIRED' ELSE status END AS shown_status
            FROM orders
        ) AS shown_orders
        WHERE (?='' OR shown_status=?)
        AND (?='' OR COALESCE(json_extract(details, '$.payment_method'), 'CARD_TO_CARD')=?)
        AND (?='' OR json_extract(details, '$.has_receipt_image')=1)
        AND (?='' OR EXISTS (SELECT 1 FROM provisioning_jobs j WHERE j.order_id=shown_orders.id AND j.ready=0))
        AND (?='' OR instr(lower(id), ?)>0
            OR instr(lower(json_extract(details, '$.subscriber')), ?)>0
            OR instr(lower(json_extract(details, '$.plan_title_fa')), ?)>0
            OR instr(json_extract(details, '$.tracking_number'), ?)>0)
    """
    return query, (now(), status, status, payment_method, payment_method, receipt, activation,
                   search, search, search, search, search)


def order_chronology(sort, *, activation=""):
    return "created, id" if sort == "oldest" or (activation and not sort) else "created DESC, id DESC"


@admin.get("/api/orders")
def admin_orders(status: str = "", q: str = Query(default="", max_length=100), receipt: str = "",
                 page: int = Query(default=1, ge=1, le=1_000_000), activation: str = "", payment_method: str = "",
                 sort: Literal["", "newest", "oldest"] = ""):
    query, values = filtered_orders(status, q, receipt, activation, payment_method)
    with transaction(write=False) as db:
        total = db.execute("SELECT count(*) " + query, values).fetchone()[0]
        ordering = order_chronology(sort, activation=activation)
        rows = db.execute(
            "SELECT * " + query + f" ORDER BY {ordering} LIMIT ? OFFSET ?",
            (*values, PAGE_SIZE, (page - 1) * PAGE_SIZE),
        )
        return {"total": total, "page_size": PAGE_SIZE, "orders": [present(row, admin=True) for row in rows]}


@admin.get("/api/exports/orders")
def export_orders(kind: Literal["csv","xlsx"]="csv", status: str = "", q: str = Query(default="", max_length=100), receipt: str = "",
                  activation: str = "", payment_method: str = "", sort: Literal["", "newest", "oldest"] = ""):
    query, values = filtered_orders(status, q, receipt, activation, payment_method)
    ordering = order_chronology(sort, activation=activation)
    output = StringIO()
    writer = csv.writer(output)
    writer.writerow(("order_id", "amount_toman", "status", "created_at_utc", "has_receipt_image"))
    with transaction(write=False) as db:
        rows = db.execute(
            """SELECT id, COALESCE(CASE WHEN json_extract(details, '$.payment_method')='ONLINE_GATEWAY'
                      THEN json_extract(details, '$.base_price_toman') END,
                      json_extract(details, '$.wallet_paid_toman'), json_extract(details, '$.reconciled_amount'), amount) AS amount,
                      shown_status, created, json_extract(details, '$.has_receipt_image') AS image """
            + query + f" ORDER BY {ordering} LIMIT ?",
            (*values, EXPORT_MAX_ROWS + 1),
        )
        for index, row in enumerate(rows):
            if index == EXPORT_MAX_ROWS:
                raise HTTPException(422, "EXPORT_LIMIT")
            exported_id = row["id"] if re.fullmatch(r"[0-9a-f]{32}", row["id"]) else ""
            stamp = datetime.fromtimestamp(row["created"] / 1000, ZoneInfo("UTC")).isoformat()
            writer.writerow((exported_id, row["amount"], row["shown_status"], stamp, int(bool(row["image"]))))
    if kind == "xlsx":
        return Response(studio.xlsx(output.getvalue()),
                        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        headers={"Content-Disposition": 'attachment; filename="donino-orders.xlsx"'})
    return Response("\ufeff" + output.getvalue(), media_type="text/csv", headers={
        "Content-Disposition": 'attachment; filename="pasarguard-orders.csv"',
        "X-Content-Type-Options": "nosniff",
    })


@admin.get("/api/activity")
def admin_activity(kind: str = "", page: int = Query(default=1, ge=1, le=1_000_000)):
    if kind not in ("", "orders", "access", "settings"):
        raise HTTPException(422)
    query = """
        FROM (
            SELECT decision AS action, timestamp, order_id, 'orders' AS kind, rowid AS event_id FROM decisions
            UNION ALL
            SELECT action, timestamp, NULL, CASE WHEN action IN ('LOGIN', 'LOGOUT') THEN 'access'
                ELSE 'settings' END, id FROM admin_activity
            UNION ALL
            SELECT 'CARD_UPDATED', timestamp, NULL, 'settings', id FROM card_changes
        ) WHERE (?='' OR kind=?)
    """
    with transaction(write=False) as db:
        values = (kind, kind)
        total = db.execute("SELECT count(*) " + query, values).fetchone()[0]
        rows = db.execute(
            "SELECT action, timestamp, order_id, kind " + query
            + " ORDER BY timestamp DESC, kind, event_id DESC LIMIT ? OFFSET ?",
            (*values, PAGE_SIZE, (page - 1) * PAGE_SIZE),
        )
        return {"total": total, "page_size": PAGE_SIZE, "events": [dict(row) for row in rows]}


def gateway_cipher():
    key = hmac.digest(setting("BILLING_KEY").encode(), b"tetrapay-settings:v1", "sha256")
    return Fernet(base64.urlsafe_b64encode(key))


def gateway_config(db=None):
    if db is None:
        with transaction(write=False) as connection:
            return gateway_config(connection)
    row = db.execute("SELECT payload FROM tetrapay_settings WHERE id=1").fetchone()
    if not row:
        return tetrapay.config()
    try:
        return tetrapay.Config(**json.loads(gateway_cipher().decrypt(row["payload"])))
    except InvalidToken:
        # Never silently fall back to another merchant or mode after a key change.
        raise HTTPException(503, "GATEWAY_KEY_UNAVAILABLE") from None


@admin.get("/api/verification")
def verification_dashboard():
    with transaction(write=False) as db:
        return payment_checks.dashboard(db, now())


@admin.put("/api/verification", status_code=204)
def change_verification(body: payment_checks.Settings, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        db.execute("UPDATE verification_settings SET enabled=? WHERE id=1", (int(body.enabled),))
        log_admin_activity(db, "CHECKS_ENABLED" if body.enabled else "CHECKS_PAUSED", now())
    return Response(status_code=204)


@admin.post("/api/verification/{order_id}/check", status_code=204)
def request_verification(order_id: str, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction(write=False) as db:
        row = tetrapay_order(db, order_id)
        if not row["gateway_token"] or row["status"] not in ("AWAITING_RECEIPT", "PENDING_REVIEW"):
            raise HTTPException(409, "CHECK_CLOSED")
        if row["verify_after"] > now():
            raise HTTPException(429, "CHECK_WAIT")
    verify_gateway_order(order_id)
    return Response(status_code=204)


@admin.get("/api/tetrapay/status")
def admin_tetrapay_status():
    config = gateway_config()
    origin = setting("BILLING_PUBLIC_URL")
    return {"configured": config is not None, "enabled": bool(config and config.enabled),
            "mode": config.mode if config else None, "website": origin,
            "callback_url": origin + TETRAPAY_RETURN_PATH, "webhook_url": origin + TETRAPAY_WEBHOOK_PATH}


@admin.put("/api/tetrapay/settings", status_code=204)
async def save_gateway_settings(request: IncomingRequest):
    verify_admin_origin(request)
    # Parse privately so validation errors cannot reflect secret inputs.
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > 4096:
            raise HTTPException(413)
        raw.extend(chunk)
    try:
        body = json.loads(raw)
    except (ValueError, RecursionError):
        raise HTTPException(422, "GATEWAY_INVALID_SETTINGS") from None
    if (not isinstance(body, dict) or set(body) != {"mode", "enabled", "api_key", "webhook_secret"}
            or body["mode"] not in ("live", "sandbox") or type(body["enabled"]) is not bool
            or not all(isinstance(body[k], str) for k in ("api_key", "webhook_secret"))):
        raise HTTPException(422, "GATEWAY_INVALID_SETTINGS")

    def persist():
        with transaction() as db:
            previous = gateway_config(db)
            for key, pattern in (("api_key", r"tp_live_[!-~]{8,504}"), ("webhook_secret", r"whsec_[!-~]{12,512}")):
                value = body[key].strip()
                if not value and previous:
                    body[key] = getattr(previous, key)
                elif not re.fullmatch(pattern, value):
                    raise HTTPException(422, "GATEWAY_INVALID_SETTINGS")
                else:
                    body[key] = value
            if (previous and previous.mode == "live" and body["mode"] != "live" and db.execute(
                    """SELECT 1 FROM tetrapay_payments g JOIN orders o ON o.id=g.order_id
                       WHERE g.mode='live' AND o.status IN ('AWAITING_RECEIPT','PENDING_REVIEW')
                       AND (o.expires>? OR o.status='PENDING_REVIEW') LIMIT 1""", (now(),)).fetchone()):
                raise HTTPException(409, "GATEWAY_OPEN_ORDERS")
            payload = gateway_cipher().encrypt(json.dumps(body).encode())
            db.execute("INSERT OR REPLACE INTO tetrapay_settings VALUES (1, ?)", (payload,))
            log_admin_activity(db, "TETRAPAY_SETTINGS", now())

    await asyncio.to_thread(persist)


@admin.get("/api/orders/{order_id}")
def admin_order(order_id: str):
    with transaction(write=False) as db:
        row = db.execute("SELECT * FROM orders WHERE id=?", (order_id,)).fetchone()
        if not row:
            raise HTTPException(404)
        decisions = db.execute(
            "SELECT decision, timestamp, reason FROM decisions WHERE order_id=? ORDER BY timestamp, rowid", (order_id,),
        )
        job = db.execute("SELECT attempts, next_run, lease_until, ready, last_error FROM provisioning_jobs WHERE order_id=?",
                         (order_id,)).fetchone()
        return {"order": present(row, admin=True), "decisions": [dict(item) for item in decisions],
                "activation": dict(job) if job else None}


@admin.post("/api/orders/{order_id}/expedite")
def expedite_order(order_id: str, request: IncomingRequest, reason: Annotated[str, Form(max_length=300)] = ""):
    verify_admin_origin(request)
    reason = reason.strip() or None
    if reason is not None and len(reason) < 5:
        raise HTTPException(422, "MATCH_REASON_REQUIRED")
    timestamp = now()
    with transaction() as db:
        updated = db.execute("""UPDATE provisioning_jobs SET next_run=? WHERE order_id=?
                                AND ready=0 AND lease_until<=? AND next_run>?""",
                             (timestamp, order_id, timestamp, timestamp)).rowcount
        if updated:
            db.execute("INSERT INTO decisions(order_id, decision, timestamp, reason) VALUES (?, ?, ?, ?)",
                       (order_id, "ADMIN_EXPEDITED", timestamp, reason))
    return {"scheduled": bool(updated)}


@admin.get("/api/orders/{order_id}/receipt")
def admin_receipt(order_id: str, revision: int | None = Query(default=None, ge=0)):
    with transaction(write=False) as db:
        row = db.execute("""SELECT r.image, o.details FROM receipts r
                            JOIN orders o ON o.id=r.order_id WHERE r.order_id=?""", (order_id,)).fetchone()
        if not row:
            raise HTTPException(404)
        if revision is not None and revision != json.loads(row["details"]).get("receipt_revision", 0):
            raise HTTPException(409, "RECEIPT_CHANGED")
        return Response(row["image"], media_type="image/jpeg", headers={
            "Content-Disposition": 'inline; filename="payment-receipt.jpg"',
            "X-Content-Type-Options": "nosniff", "Cross-Origin-Resource-Policy": "same-origin",
        })


@admin.get("/api/deposits")
def admin_deposits(match: str = "", page: int = Query(default=1, ge=1, le=1_000_000)):
    if match not in ("", "matched", "unmatched"):
        raise HTTPException(422)
    query = """FROM deposits WHERE (?='' OR (?='matched' AND order_id IS NOT NULL)
               OR (?='unmatched' AND order_id IS NULL))"""
    params = (match,) * 3
    with transaction(write=False) as db:
        total = db.execute("SELECT count(*) " + query, params).fetchone()[0]
        rows = db.execute(
            "SELECT digest AS id, amount, received, order_id " + query + " ORDER BY received DESC, digest LIMIT ? OFFSET ?",
            (*params, PAGE_SIZE, (page - 1) * PAGE_SIZE),
        )
        return {"total": total, "page_size": PAGE_SIZE, "deposits": [dict(row) for row in rows]}


class DepositMatch(BaseModel):
    order_id: str = Field(pattern=r"^[a-f0-9]{32}$")
    reason: str = Field(min_length=5, max_length=300)


@admin.post("/api/deposits/{deposit_id}/match")
def match_deposit(deposit_id: str, body: DepositMatch, request: IncomingRequest):
    verify_admin_origin(request)
    reason = body.reason.strip()
    if len(reason) < 5:
        raise HTTPException(422, "MATCH_REASON_REQUIRED")
    with transaction() as db:
        deposit = db.execute("SELECT * FROM deposits WHERE digest=?", (deposit_id,)).fetchone()
        order = db.execute("SELECT * FROM orders WHERE id=?", (body.order_id,)).fetchone()
        if not deposit or not order:
            raise HTTPException(404)
        if deposit["order_id"] == body.order_id:
            return Response(status_code=204)
        if deposit["order_id"] or order["status"] not in ("AWAITING_RECEIPT", "PENDING_REVIEW"):
            raise HTTPException(409, "MATCH_UNAVAILABLE")
        details = json.loads(order["details"])
        if details.get("payment_method") != "CARD_TO_CARD" or deposit["received"] < order["created"]:
            raise HTTPException(409, "MATCH_UNAVAILABLE")
        if deposit["amount"] < details.get("base_price_toman", order["amount"]):
            raise HTTPException(409, "DEPOSIT_BELOW_PLAN_PRICE")
        if db.execute("SELECT 1 FROM orders WHERE amount=? AND status='APPROVED' AND id<>?",
                      (deposit["amount"], body.order_id)).fetchone():
            raise HTTPException(409, "DEPOSIT_ALREADY_ACCOUNTED")
        if (target := details.get("renewal_target")) and db.execute(
            "SELECT 1 FROM customer_refunds WHERE 'pg_' || substr(order_id,1,28)=?", (target,),
        ).fetchone():
            raise HTTPException(409, "MATCH_UNAVAILABLE")
        details["reconciled_amount"] = deposit["amount"]
        details["reconciliation_reason"] = reason
        db.execute("UPDATE orders SET details=? WHERE id=?", (json.dumps(details), body.order_id))
        db.execute("UPDATE deposits SET order_id=? WHERE digest=?", (body.order_id, deposit_id))
        decide(db, body.order_id, "APPROVED", "ADMIN_MATCHED", reason)
    return Response(status_code=204)


@admin.get("/api/card")
def admin_card():
    with transaction(write=False) as db:
        history = db.execute(
            "SELECT previous_last4, current_last4, timestamp FROM card_changes ORDER BY id DESC LIMIT 20"
        )
        return {"card": destination_card(db), "saved": [dict(row) for row in
            db.execute("SELECT number,holder,bank FROM saved_cards ORDER BY updated DESC LIMIT 10")], "history": [dict(item) for item in history]}


APK_LIMIT = 150 * 1024 * 1024
APK_CHUNK = 512 * 1024


def apk_directory():
    directory = Path(setting("BILLING_DB")).parent / "apk"
    directory.mkdir(mode=0o700, parents=True, exist_ok=True)
    return directory


@admin.get("/api/apk")
def uploaded_apks():
    files = []
    for path in apk_directory().glob("*.apk"):
        if not re.fullmatch(r"[0-9a-f]{64}", path.stem):
            continue
        try:
            info = path.stat()
        except FileNotFoundError:
            continue
        files.append({
            "download_url": setting("BILLING_PUBLIC_URL") + "/downloads/" + path.name,
            "sha256": path.stem,
            "size": info.st_size,
            "timestamp": int(info.st_mtime * 1000),
        })
    latest = sorted(files, key=lambda item: item["timestamp"], reverse=True)[:30]
    for item in latest:
        try:
            item.update(apk_metadata.inspect_apk(apk_directory() / (item["sha256"] + ".apk")))
        except (OSError, ValueError):
            continue
    return {"files": latest}


@admin.put("/api/apk/{upload_id}")
async def upload_apk_chunk(upload_id: str, request: IncomingRequest, offset: int = Query(ge=0, lt=APK_LIMIT)):
    verify_admin_origin(request)
    if not re.fullmatch(r"[0-9a-f]{32}", upload_id):
        raise HTTPException(404)
    data = bytearray()
    async for block in request.stream():
        if len(data) + len(block) > APK_CHUNK:
            raise HTTPException(413)
        data.extend(block)
    if not data or offset + len(data) > APK_LIMIT:
        raise HTTPException(413)
    path = apk_directory() / (upload_id + ".part")
    if offset:
        if not path.is_file():
            raise HTTPException(404)
    else:
        cutoff = now() / 1000 - 86_400
        for partial in path.parent.glob("*.part"):
            try:
                if partial.stat().st_mtime < cutoff:
                    partial.unlink(missing_ok=True)
            except FileNotFoundError:
                continue
    with path.open("ab+" if offset == 0 else "rb+") as output:
        fcntl.flock(output, fcntl.LOCK_EX)
        if output.seek(0, 2) != offset:
            raise HTTPException(409)
        output.write(data)
    return Response(status_code=204)


@admin.post("/api/apk/{upload_id}")
def finish_apk_upload(upload_id: str, request: IncomingRequest, size: int = Query(ge=1, le=APK_LIMIT)):
    verify_admin_origin(request)
    if not re.fullmatch(r"[0-9a-f]{32}", upload_id):
        raise HTTPException(404)
    path = apk_directory() / (upload_id + ".part")
    if not path.is_file():
        raise HTTPException(404)
    with path.open("rb") as payload:
        fcntl.flock(payload, fcntl.LOCK_EX)
        if os.fstat(payload.fileno()).st_size != size:
            raise HTTPException(409)
        try:
            metadata = apk_metadata.inspect_apk(payload)
        except ValueError:
            path.unlink(missing_ok=True)
            raise HTTPException(422, "INVALID_APK") from None
        payload.seek(0)
        sha256 = hashlib.file_digest(payload, "sha256").hexdigest()
        path.replace(path.with_name(sha256 + ".apk"))
    return {"download_url": setting("BILLING_PUBLIC_URL") + "/downloads/" + sha256 + ".apk",
            "sha256": sha256, "size_bytes": size, **metadata}


@app.get("/downloads/{filename}")
def download_apk(filename: str):
    if not re.fullmatch(r"[0-9a-f]{64}\.apk", filename):
        raise HTTPException(404)
    path = apk_directory() / filename
    if not path.is_file():
        raise HTTPException(404)
    return FileResponse(path, media_type="application/vnd.android.package-archive", filename="DoninoPlus.apk",
                        headers={"Cache-Control": "public, max-age=31536000, immutable"})


class AppReleaseAsset(BaseModel):
    abi: Literal["arm64-v8a", "armeabi-v7a", "x86_64", "universal"]
    download_url: str = Field(max_length=1000)
    sha256: str = Field(pattern=r"^[0-9a-f]{64}$")
    size_bytes: int | None = Field(default=None, ge=1, le=APK_LIMIT)


class AppReleaseUpdate(BaseModel):
    latest_version: str = Field(pattern=r"^[0-9]+\.[0-9]+(?:\.[0-9]+){0,2}$", max_length=30)
    latest_version_code: int = Field(ge=1, le=2_100_000_000)
    changelog: str = Field(default="", max_length=2000)
    package_name: str = Field(pattern=r"^[A-Za-z][A-Za-z0-9_-]*(?:\.[A-Za-z0-9_-]+)+$", max_length=160)
    store_url: str | None = Field(default=None, max_length=1000)
    assets: list[AppReleaseAsset] = Field(default_factory=list, max_length=4)
    visible: bool = False


def checked_release_url(value):
    try:
        parts = urlsplit(value)
        if parts.scheme == "https" and parts.hostname and not (parts.username or parts.password or parts.fragment):
            return parts
    except ValueError:
        pass
    raise HTTPException(422, "HTTPS_RELEASE_URL_REQUIRED")


def stored_apk_metadata(url, sha256):
    parts = urlsplit(url)
    own = urlsplit(setting("BILLING_PUBLIC_URL"))
    if parts.netloc != own.netloc or not parts.path.startswith("/downloads/"):
        return None
    file_name = parts.path.removeprefix("/downloads/")
    if file_name != sha256 + ".apk" or not re.fullmatch(r"[a-f0-9]{64}[.]apk", file_name):
        raise ValueError("APK URL and checksum differ")
    return apk_metadata.inspect_apk(apk_directory() / file_name)


def release_asset_size(asset):
    parts = urlsplit(asset["download_url"])
    own = urlsplit(setting("BILLING_PUBLIC_URL"))
    if parts.netloc != own.netloc or not parts.path.startswith("/downloads/"):
        return asset.get("size_bytes")
    sha256 = asset["sha256"]
    if not re.fullmatch(r"[a-f0-9]{64}", sha256) or parts.path != f"/downloads/{sha256}.apk":
        raise ValueError("APK URL and checksum differ")
    return (apk_directory() / (sha256 + ".apk")).stat().st_size


def repair_uploaded_release_version(db):
    """Correct pre-validation metadata without switching packages or changing visibility."""
    row = db.execute("SELECT config FROM app_releases WHERE platform='android'").fetchone()
    if not row:
        return
    try:
        release = AppReleaseUpdate.model_validate_json(row["config"])
        metadata = [stored_apk_metadata(asset.download_url, asset.sha256) for asset in release.assets]
    except (ValueError, OSError):
        return
    if not metadata or any(
        info is None or info["package_name"] != release.package_name or info["abi"] != asset.abi
        for asset, info in zip(release.assets, metadata, strict=True)
    ):
        return
    versions = {(info["latest_version"], info["latest_version_code"]) for info in metadata}
    if len(versions) != 1:
        return
    version, build = versions.pop()
    if (release.latest_version, release.latest_version_code) == (version, build):
        return
    corrected = release.model_copy(update={"latest_version": version, "latest_version_code": build})
    db.execute("UPDATE app_releases SET config=? WHERE platform='android'", (corrected.model_dump_json(),))
    log_admin_activity(db, "RELEASE_UPDATED", now())


@admin.get("/api/releases")
def admin_app_releases():
    with transaction(write=False) as db:
        return {row["platform"]: json.loads(row["config"]) for row in db.execute("SELECT * FROM app_releases")}


@admin.put("/api/releases/{platform}")
def admin_update_release(platform: Literal["android", "ios"], body: AppReleaseUpdate, request: IncomingRequest):
    verify_admin_origin(request)
    if platform == "android":
        if body.store_url or len({item.abi for item in body.assets}) != len(body.assets) or (body.visible and not body.assets):
            raise HTTPException(422, "ANDROID_APK_REQUIRED")
        for asset in body.assets:
            if not checked_release_url(asset.download_url).path.lower().endswith(".apk"):
                raise HTTPException(422, "ANDROID_APK_REQUIRED")
            try:
                metadata = stored_apk_metadata(asset.download_url, asset.sha256)
                if metadata:
                    asset.size_bytes = release_asset_size(asset.model_dump())
            except (OSError, ValueError):
                raise HTTPException(422, "INVALID_APK") from None
            if metadata and (metadata["package_name"] != body.package_name
                    or metadata["latest_version"] != body.latest_version
                    or metadata["latest_version_code"] != body.latest_version_code or metadata["abi"] != asset.abi):
                raise HTTPException(422, "APK_METADATA_MISMATCH")
    else:
        if body.assets or (body.visible and not body.store_url):
            raise HTTPException(422, "APPLE_STORE_REQUIRED")
        if body.store_url and checked_release_url(body.store_url).netloc not in ("apps.apple.com", "testflight.apple.com"):
            raise HTTPException(422, "APPLE_STORE_REQUIRED")
    with transaction() as db:
        db.execute("""INSERT INTO app_releases VALUES (?, ?) ON CONFLICT(platform)
                      DO UPDATE SET config=excluded.config""", (platform, body.model_dump_json()))
        log_admin_activity(db, "RELEASE_UPDATED", now())
    return Response(status_code=204)


@admin.delete("/api/releases/android")
def restore_android_github_release(request: IncomingRequest):
    verify_admin_origin(request)
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", os.getenv("ANDROID_RELEASE_REPOSITORY", "")):
        raise HTTPException(409, "ANDROID_GITHUB_FEED_NOT_CONFIGURED")
    with transaction() as db:
        db.execute("DELETE FROM app_releases WHERE platform='android'")
        log_admin_activity(db, "RELEASE_UPDATED", now())
    return Response(status_code=204)


class ReleaseRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        target = urlsplit(newurl)
        if target.scheme != "https" or target.netloc not in ("github.com", "release-assets.githubusercontent.com"):
            return None
        return super().redirect_request(req, fp, code, msg, headers, newurl)


@lru_cache(maxsize=4)
def github_android_release(repository, _bucket):
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repository):
        return None
    url = f"https://github.com/{repository}/releases/latest/download/pasarguard-android.json"
    try:
        with build_opener(ReleaseRedirect()).open(url, timeout=4) as response:
            payload = response.read(65_537)
        if len(payload) > 65_536:
            return None
        release = AppReleaseUpdate.model_validate_json(payload)
        prefix = f"https://github.com/{repository}/releases/download/"
        if release.assets and all(asset.download_url.startswith(prefix) and asset.download_url.endswith(".apk")
                                  for asset in release.assets):
            return release.model_dump()
    except (OSError, URLError, ValueError):
        pass
    return None


def current_app_release(platform):
    with transaction(write=False) as db:
        row = db.execute("SELECT config FROM app_releases WHERE platform=?", (platform,)).fetchone()
    if row:
        return json.loads(row["config"])
    if platform == "android" and (repository := os.getenv("ANDROID_RELEASE_REPOSITORY", "")):
        return github_android_release(repository, now() // (5 * MINUTE_MS))
    return None


@app.get("/v1/app/config")
def published_app_release(response: Response, platform: Literal["android", "ios"], version_code: int = Query(ge=0),
                          cohort: int | None = Query(None, ge=0, le=99),
                          package_name: str = Query(max_length=160), abi: str = Query(default="", max_length=30)):
    response.headers["Cache-Control"] = "no-store"
    with transaction(write=False) as db:
        program = studio.latest(db)[1]
        if platform == "android" and (program.pause_updates or
                (program.rollout < 100 and (cohort is None or cohort >= program.rollout))):
            return Response(status_code=204, headers={"Cache-Control": "no-store"})
    release = current_app_release(platform)
    if (not release or not release["visible"] or release["package_name"] != package_name
            or release["latest_version_code"] <= version_code):
        return Response(status_code=204, headers={"Cache-Control": "no-store"})
    if platform == "android":
        assets = {item["abi"]: item for item in release["assets"]}
        asset = assets.get(abi) or assets.get("universal")
        if not asset:
            return Response(status_code=204, headers={"Cache-Control": "no-store"})
        url, checksum = asset["download_url"], asset["sha256"]
        try:
            size = release_asset_size(asset)
        except (OSError, ValueError):
            raise HTTPException(503, "ANDROID_APK_UNAVAILABLE") from None
    else:
        url, checksum, size = release["store_url"], None, None
    return {
        "latest_version": release["latest_version"], "latest_version_code": release["latest_version_code"],
        "download_url": url, "sha256": checksum, "size_bytes": size, "changelog": release["changelog"],
    }


@app.get("/download/android.apk")
def download_current_android(abi: Literal["arm64-v8a", "armeabi-v7a", "x86_64", "universal"] = "arm64-v8a"):
    release = current_app_release("android")
    if not release or not release["visible"]:
        raise HTTPException(404)
    assets = {asset["abi"]: asset for asset in release["assets"]}
    asset = assets.get(abi) or assets.get("universal")
    if not asset:
        raise HTTPException(404)
    return RedirectResponse(asset["download_url"], status_code=307, headers={"Cache-Control": "no-store"})


class BillingPlanUpdate(BaseModel):
    category: Literal["RENEW", "UPGRADE", "EXTRA_TRAFFIC", "EXTRA_DAYS"]
    title_fa: str = Field(min_length=1, max_length=100)
    title_en: str = Field(min_length=1, max_length=100)
    duration_days: int = Field(ge=0, le=3650)
    data_limit_gb: int | None = Field(default=None, ge=0, le=100_000)
    price_toman: int = Field(ge=100, le=1_000_000_000)
    old_price_toman: int | None = Field(default=None, ge=100, le=1_000_000_000)
    tag_fa: str | None = Field(default=None, max_length=50)
    tag_en: str | None = Field(default=None, max_length=50)
    is_popular: bool = False
    is_best_value: bool = False
    max_devices: int | None = Field(default=None, ge=1, le=1000)
    features_fa: list[Annotated[str, Field(min_length=1, max_length=120)]] = Field(default_factory=list, max_length=8)
    features_en: list[Annotated[str, Field(min_length=1, max_length=120)]] = Field(default_factory=list, max_length=8)
    visible: bool = True
    sort_order: int = Field(default=0, ge=0, le=100_000)


@admin.get("/api/rewards")
def active_rewards():
    with transaction(write=False) as db:
        return [dict(row) for row in db.execute(
            "SELECT * FROM reward_codes WHERE active=1 AND code NOT IN (SELECT code FROM club_codes) ORDER BY rowid DESC")]


@admin.post("/api/rewards", status_code=201)
def add_reward(body: RewardRule, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        created = db.execute("""INSERT OR IGNORE INTO reward_codes(code, percent, min_orders, max_uses)
            VALUES (?,?,?,?)""", (body.code, body.percent, body.min_orders, body.max_uses))
        if not created.rowcount:
            raise HTTPException(409, "CODE_EXISTS")
        log_admin_activity(db, "REWARD_CREATED", now())
        return {"code": body.code}


@admin.post("/api/rewards/{code}/stop", status_code=204)
def stop_reward(code: str, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        db.execute("UPDATE reward_codes SET active=0 WHERE code=? AND code NOT IN (SELECT code FROM club_codes)", (code,))
        log_admin_activity(db, "REWARD_STOPPED", now())
    return Response(status_code=204)


@admin.get("/api/promotions")
def promotions_dashboard(days: int = 30):
    if days not in (7, 30, 90):
        raise HTTPException(422)
    with transaction(write=False) as db:
        plans = eligible_plans(db, {"plans": configured_plans(db)})
        return promotions.dashboard(db, plans, now(), days, offer_revision)


@admin.post("/api/promotions", status_code=201)
def schedule_promotion(body: promotions.Promotion, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        plans = eligible_plans(db, {"plans": configured_plans(db)})
        promo_id = promotions.schedule(db, body, plans, now(), offer_revision)
        log_admin_activity(db, "PROMO_CREATED", now())
        return {"id": promo_id}


@admin.post("/api/promotions/{promo_id}/cancel", status_code=204)
def stop_promotion(promo_id: str, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        current = now()
        result = db.execute("UPDATE promotions SET cancelled=? WHERE id=? AND cancelled IS NULL AND end_ms>?",
                            (current, promo_id, current))
        if not result.rowcount:
            raise HTTPException(409, "PROMO_ENDED")
        log_admin_activity(db, "PROMO_CANCELLED", current)
    return Response(status_code=204)


@admin.get("/api/catalog")
def admin_catalog():
    with transaction(write=False) as db:
        plans = configured_plans(db, include_hidden=True)
        selling = sale_plans(db, {"plans": [p for p in plans if p["visible"]]})
        current_prices = {p["id"]: p["price_toman"] for p in selling}
        offered = list(current_prices)
        reasons = {p["id"]: ("hidden" if not p["visible"] else "category" if p["category"] != "RENEW" else "limit")
                   for p in plans if p["id"] not in offered}
        prices = set(current_prices.values())
        capacity = {price: 1000 - len(reserved_amounts(db, price)) for price in prices}
        return {"plans": plans, "maximum": display_limit(db), "offered": offered, "excluded": reasons,
                "amount_capacity": capacity, "current_prices": current_prices}


@admin.get("/api/android-storefront")
def admin_android_storefront() -> StorefrontConfig:
    with transaction(write=False) as db:
        return storefront_config(db)


@admin.put("/api/android-storefront", status_code=204)
def save_android_storefront(body: StorefrontConfig, request: IncomingRequest):
    verify_admin_origin(request)
    with transaction() as db:
        if body.featured_plan_id is not None:
            offered = sale_plans(db, {"plans": configured_plans(db)})
            if not any(plan["id"] == body.featured_plan_id for plan in offered):
                raise HTTPException(422, "STOREFRONT_PLAN_NOT_OFFERED")
        db.execute("""INSERT INTO android_storefront (id, config) VALUES (1, ?)
                      ON CONFLICT(id) DO UPDATE SET config=excluded.config""", (body.model_dump_json(),))
        log_admin_activity(db, "ANDROID_STOREFRONT_UPDATED", now())
    return Response(status_code=204)


@admin.post("/api/catalog-display")
def save_display_limit(request: IncomingRequest, maximum: Annotated[int, Form(ge=0, le=10000)]):
    verify_admin_origin(request)
    with transaction() as db:
        db.execute("INSERT OR REPLACE INTO catalog_display VALUES (1, ?)", (maximum,))
        log_admin_activity(db, "CATALOG_UPDATED", now())
    return Response(status_code=204)


@admin.put("/api/catalog/{plan_id}")
def save_admin_plan(plan_id: str, body: BillingPlanUpdate, request: IncomingRequest):
    verify_admin_origin(request)
    if not re.fullmatch(r"[a-z0-9_][a-z0-9_-]{0,79}", plan_id):
        raise HTTPException(422, "INVALID_PLAN_ID")
    item = dict(body.model_dump(), id=plan_id)
    item["title_fa"] = body.title_fa.strip()
    item["title_en"] = body.title_en.strip()
    if (not item["title_fa"] or not item["title_en"]
            or (body.old_price_toman and body.old_price_toman < body.price_toman)
            or (body.duration_days == 0 and body.category != "EXTRA_TRAFFIC")
            or (body.category == "EXTRA_TRAFFIC" and not body.data_limit_gb)):
        raise HTTPException(422, "INVALID_PLAN_DETAILS")
    with transaction() as db:
        db.execute("""INSERT INTO billing_plan_overrides VALUES (?, ?) ON CONFLICT(id)
                      DO UPDATE SET config=excluded.config""", (plan_id, json.dumps(item)))
        log_admin_activity(db, "CATALOG_UPDATED", now())
    return Response(status_code=204)


class ProvisioningKey(BaseModel):
    api_key: str = Field(default="", max_length=2048)


class ProvisioningUpdate(ProvisioningKey):
    group_ids: list[int] = Field(min_length=1, max_length=32)


@admin.get("/api/provisioning")
def admin_provisioning():
    try:
        config = provision_config()
    except provisioning.PanelError:
        config = None
    return {"configured": bool(config), "selected_group_ids": config[1] if config else []}


def provisioning_groups(api_key):
    try:
        if not api_key:
            config = provision_config()
            api_key = config[0] if config else ""
        if not re.fullmatch(r"[!-~]{10,2048}", api_key):
            raise HTTPException(422, "PANEL_API_KEY_REQUIRED")
        return api_key, provisioning.available_groups(api_key, now() // MINUTE_MS)
    except provisioning.PanelError:
        raise HTTPException(502, "PANEL_GROUPS_UNAVAILABLE") from None


@admin.post("/api/provisioning/groups")
def read_provisioning_groups(body: ProvisioningKey, request: IncomingRequest):
    verify_admin_origin(request)
    _, groups = provisioning_groups(body.api_key.strip())
    return {"groups": [{"id": key, "name": value} for key, value in sorted(groups.items())]}


@admin.post("/api/provisioning")
def update_provisioning(body: ProvisioningUpdate, request: IncomingRequest):
    verify_admin_origin(request)
    api_key, groups = provisioning_groups(body.api_key.strip())
    group_ids = sorted(set(body.group_ids))
    if not set(group_ids).issubset(groups):
        raise HTTPException(422, "INVALID_GROUPS")
    with transaction() as db:
        db.execute(
            """INSERT INTO provisioning_settings VALUES (1, ?, ?) ON CONFLICT(id)
               DO UPDATE SET api_key=excluded.api_key, group_ids=excluded.group_ids""",
            (key_cipher().encrypt(api_key.encode()), json.dumps(group_ids)),
        )
        log_admin_activity(db, "PROVISIONING_UPDATED", now())
    return Response(status_code=204)


class CardUpdate(BaseModel):
    number: str = Field(max_length=32)
    holder: str = Field(max_length=100)
    bank: str = Field(max_length=80)
    same_account: bool


@admin.post("/api/card")
def update_admin_card(body: CardUpdate, request: IncomingRequest):
    verify_admin_origin(request)
    number = re.sub(r"[\s-]", "", body.number.translate(DIGITS))
    holder, bank = body.holder.strip(), body.bank.strip()
    if not (re.fullmatch(r"[0-9]{16}", number) and holder and bank and body.same_account):
        raise HTTPException(422)
    with transaction() as db:
        previous = destination_card(db)
        db.execute("INSERT OR REPLACE INTO saved_cards VALUES (?,?,?,?)", (number,holder,bank,now()))
        db.execute("DELETE FROM saved_cards WHERE number NOT IN (SELECT number FROM saved_cards ORDER BY updated DESC LIMIT 10)")
        if (previous["number"], previous["holder"], previous["bank"]) == (number, holder, bank):
            return Response(status_code=204)
        current = now()
        db.execute(
            """INSERT INTO destination_card VALUES(1, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE
               SET number=excluded.number, holder=excluded.holder, bank=excluded.bank, updated=excluded.updated""",
            (number, holder, bank, current),
        )
        db.execute(
            "INSERT INTO card_changes (previous_last4, current_last4, timestamp) VALUES (?, ?, ?)",
            (previous["number"][-4:], number[-4:], current),
        )
    return Response(status_code=204)


@admin.post("/orders/{order_id}")
def review(order_id: str, request: IncomingRequest, decision: str = Form(),
           reason: Annotated[str, Form(max_length=300)] = "",
           receipt_revision: Annotated[int | None, Form(ge=0)] = None):
    verify_admin_origin(request)
    if decision not in ("APPROVED", "REJECTED", "CANCEL"):
        raise HTTPException(422)
    with transaction() as db:
        row = db.execute("SELECT status, expires, details FROM orders WHERE id=?", (order_id,)).fetchone()
        if row and json.loads(row["details"]).get("payment_method") == "ONLINE_GATEWAY":
            raise HTTPException(409, "GATEWAY_MANAGED_ORDER")
        if row and receipt_revision is not None and receipt_revision != json.loads(row["details"]).get("receipt_revision", 0):
            raise HTTPException(409, "RECEIPT_CHANGED")
        required = "AWAITING_RECEIPT" if decision == "CANCEL" else "PENDING_REVIEW"
        if not row or row["status"] != required or (decision == "CANCEL" and row["expires"] <= now()):
            raise HTTPException(409)
        decide(db, order_id, "REJECTED" if decision == "CANCEL" else decision, "ADMIN_" + decision,
               reason.strip() or None)
    if request.headers.get("accept") == "application/json":
        return Response(status_code=204)
    return RedirectResponse("/admin", status_code=303)


operations_service = operations.Operations(transaction, now, customers, account_owner, verify_admin_origin, log_admin_activity)
@admin.post("/api/studio/images")
def upload_poster(request: IncomingRequest, image: Annotated[UploadFile, File()]):
    verify_admin_origin(request)
    data, _ = receipt_jpeg(image)
    poster = hashlib.sha256(data).hexdigest()
    with transaction() as db:
        db.execute("""DELETE FROM studio_images WHERE created<? AND NOT EXISTS (
            SELECT 1 FROM (SELECT program FROM studio_history ORDER BY revision DESC LIMIT 10)
            WHERE instr(program,studio_images.id)>0)""", (now()-studio.DAY,))
        if db.execute("SELECT count(*) FROM studio_images").fetchone()[0] >= 100:
            raise HTTPException(429)
        db.execute("INSERT OR IGNORE INTO studio_images VALUES(?,?,?)",(poster,data,now()))
    return {"poster":poster}


@admin.get("/api/studio/images/{poster}")
def preview_poster(poster: str):
    with transaction(write=False) as db:
        item = db.execute("SELECT image FROM studio_images WHERE id=?", (poster,)).fetchone()
        if not item:
            raise HTTPException(404)
        return Response(item[0], media_type="image/jpeg", headers=ADMIN_HEADERS)


@app.get("/v1/studio/images/{poster}")
def published_poster(poster: str):
    with transaction(write=False) as db:
        if not poster or not any(story.poster == poster and (not story.until or story.until>now())
                                 for story in studio.latest(db)[1].stories):
            raise HTTPException(404)
        item = db.execute("SELECT image FROM studio_images WHERE id=?", (poster,)).fetchone()
        if not item:
            raise HTTPException(404)
        return Response(item[0], media_type="image/jpeg", headers={"X-Content-Type-Options": "nosniff"})


@app.post("/v1/customer/support/{thread_id}/image")
def post_support_image(request: IncomingRequest, thread_id: str, request_id: Annotated[UUID, Form()],
                       body: Annotated[str, Form(min_length=1, max_length=4000)],
                       image: Annotated[UploadFile, File()]):
    customers.protect(request)
    account = customers.require(request)
    if not body.strip():
        raise HTTPException(422)
    customers.rate(request, "image", account["email"], source_limit=50, email_limit=10, window=studio.DAY)
    with transaction(write=False) as db:
        operations_service.thread(db, thread_id, account["id"])
    photo, _ = receipt_jpeg(image)
    operations_service.reply(thread_id, operations.Message(request_id=request_id, body=body),
                             "customer", account["id"], photo)
    return {"ok": True}


@admin.get("/api/operations/support/{thread_id}/image/{sequence}")
def read_support_image(thread_id: str, sequence: int):
    with transaction(write=False) as db:
        row = db.execute("""SELECT image FROM support_images JOIN support_messages USING(sequence)
                         WHERE thread_id=? AND sequence=?""", (thread_id, sequence)).fetchone()
        if not row:
            raise HTTPException(404)
        return Response(row[0], media_type="image/jpeg", headers=ADMIN_HEADERS)


operations.mount(app, admin, operations_service)
studio.mount(app, admin, transaction, now, customers, account_owner, verify_admin_origin,
             log_admin_activity, active_admin_session, setting)
app.include_router(admin)
