"""Time-limited catalog prices and aggregate, non-identifying sales reports."""
from datetime import datetime, timedelta
from uuid import uuid4
from zoneinfo import ZoneInfo

from fastapi import HTTPException
from pydantic import BaseModel, ConfigDict, Field

DAY_MS = 86_400_000


class Promotion(BaseModel):
    model_config = ConfigDict(strict=True, str_strip_whitespace=True, extra="forbid")
    plan_id: str = Field(min_length=1, max_length=100)
    title_fa: str = Field(min_length=1, max_length=45)
    title_en: str = Field(min_length=1, max_length=45)
    price_toman: int = Field(ge=100, le=1_000_000_000)
    revision: str = Field(pattern=r"^[a-f0-9]{64}$")
    start_ms: int = Field(ge=0, le=4_102_444_800_000)
    end_ms: int = Field(ge=0, le=4_102_444_800_000)


def initialize(db):
    db.execute("""CREATE TABLE IF NOT EXISTS promotions (
        id TEXT PRIMARY KEY, plan_id TEXT NOT NULL, revision TEXT NOT NULL,
        title_fa TEXT NOT NULL, title_en TEXT NOT NULL, original INTEGER NOT NULL,
        price_toman INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL,
        cancelled INTEGER, created INTEGER NOT NULL
    )""")
    db.execute("CREATE INDEX IF NOT EXISTS promo_schedule ON promotions(plan_id,end_ms) WHERE cancelled IS NULL")
    db.execute("CREATE INDEX IF NOT EXISTS sales_created ON orders(created)")


def schedule(db, data, plans, current, revision):
    plan = next((p for p in plans if p["id"] == data.plan_id), None)
    if not plan or revision(plan) != data.revision:
        raise HTTPException(409, "PROMO_PLAN_CHANGED")
    start = max(current, data.start_ms)
    if not start < data.end_ms <= start + 90 * DAY_MS or data.price_toman >= plan["price_toman"]:
        raise HTTPException(422, "PROMO_TERMS")
    if db.execute("""SELECT 1 FROM promotions WHERE plan_id=? AND cancelled IS NULL
                     AND start_ms < ? AND end_ms > ? LIMIT 1""", (data.plan_id, data.end_ms, start)).fetchone():
        raise HTTPException(409, "PROMO_OVERLAP")
    promo_id = uuid4().hex
    db.execute("""INSERT INTO promotions VALUES (?,?,?,?,?,?,?,?,?,NULL,?)""",
               (promo_id, data.plan_id, data.revision, data.title_fa, data.title_en,
                plan["price_toman"], data.price_toman, start, data.end_ms, current))
    return promo_id


def prices(db, plans, current, revision):
    active = {r["plan_id"]: r for r in db.execute(
        "SELECT * FROM promotions WHERE cancelled IS NULL AND start_ms<=? AND end_ms>?", (current, current))}
    result = []
    for plan in plans:
        promo = active.get(plan["id"])
        if promo and promo["revision"] == revision(plan):
            plan = dict(plan, old_price_toman=plan["price_toman"], price_toman=promo["price_toman"],
                        tag_fa=promo["title_fa"], tag_en=promo["title_en"],
                        campaign_id=promo["id"], campaign_end_ms=promo["end_ms"])
        result.append(plan)
    return result


def dashboard(db, plans, current, days, revision):
    options = {p["id"]: dict(id=p["id"], title=p["title_fa"], price=p["price_toman"],
                             revision=revision(p)) for p in plans}
    campaigns = []
    for row in db.execute("""SELECT * FROM promotions
            WHERE end_ms>=?
            ORDER BY (cancelled IS NULL AND end_ms>?) DESC, start_ms DESC""",
                          (current - 90 * DAY_MS, current)):
        plan = options.get(row["plan_id"])
        if row["cancelled"]:
            status = "cancelled"
        elif current >= row["end_ms"]:
            status = "ended"
        elif not plan or row["revision"] != plan["revision"]:
            status = "suspended"
        else:
            status = "active" if row["start_ms"] <= current else "scheduled"
        campaigns.append(dict(row, status=status))
    today = datetime.fromtimestamp(current / 1000, ZoneInfo("Asia/Tehran")).replace(
        hour=0, minute=0, second=0, microsecond=0)
    start = int((today - timedelta(days=days-1)).timestamp() * 1000)
    # A single credit on the first purchase covers any still-active renewals of
    # the same panel account. Fully consumed renewals remain historical sales.
    sales = db.execute("""WITH credits AS (
        SELECT w.order_id, 'pg_' || substr(w.order_id,1,28) AS target, r.requested
        FROM wallet_entries w JOIN customer_refunds r ON r.order_id=w.order_id
    ), cohort AS (
        SELECT json_extract(o.details,'$.plan_id') AS plan,
               json_extract(o.details,'$.plan_title_fa') AS title,
               json_extract(o.details,'$.campaign_id') AS promo,
               json_extract(o.details,'$.payment_method') AS method,
               o.status='APPROVED' AND w.order_id IS NULL AND c.order_id IS NULL AS paid,
               w.order_id IS NOT NULL OR c.order_id IS NOT NULL AS refunded,
               json_extract(o.details,'$.base_price_toman') AS price,
               json_extract(o.details,'$.discount_toman') AS discount
        FROM orders o LEFT JOIN wallet_entries w ON o.id=w.order_id
        LEFT JOIN credits c ON o.status='APPROVED' AND c.target=json_extract(o.details,'$.renewal_target')
          AND o.created<=c.requested AND c.requested < COALESCE(
              json_extract(o.details,'$.activation_started_at_ms'),json_extract(o.details,'$.reviewed_at_ms')
          ) + json_extract(o.details,'$.purchased_plan.duration_days') * 86400000
        WHERE o.created BETWEEN ? AND ? AND NOT COALESCE(json_extract(o.details,'$.gateway_sandbox'),0)
    ) SELECT plan, MAX(title) AS title, promo, method, COUNT(*) AS orders, SUM(paid) AS paid,
             SUM(refunded) AS refunded, SUM(CASE WHEN paid THEN COALESCE(price,0) ELSE 0 END) AS value_toman,
             SUM(CASE WHEN paid THEN COALESCE(discount,0) ELSE 0 END) AS savings_toman
        FROM cohort WHERE plan IS NOT NULL GROUP BY plan,promo,method ORDER BY value_toman DESC""", (start, current))
    return dict(plans=list(options.values()), campaigns=campaigns, sales=[dict(r) for r in sales],
                now_ms=current, since_ms=start)
