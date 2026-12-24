"""Resumable TetraPay checks. Only the normal settlement path can approve an order."""
import os

from pydantic import BaseModel, ConfigDict

GRACE_MS = 15 * 60_000
DELAYS = (30_000, 60_000, 120_000, 300_000)


class Settings(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    enabled: bool


def initialize(db, current):
    db.execute("""CREATE TABLE IF NOT EXISTS verification_settings (
        id INTEGER PRIMARY KEY CHECK(id=1), enabled INTEGER NOT NULL
    )""")
    db.execute("INSERT OR IGNORE INTO verification_settings VALUES (1,1)")
    db.execute("""CREATE TABLE IF NOT EXISTS verification_queue (
        order_id TEXT PRIMARY KEY REFERENCES tetrapay_payments(order_id),
        next_ms INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
        last_ms INTEGER, outcome TEXT NOT NULL DEFAULT 'WAIT'
    )""")
    db.execute("CREATE INDEX IF NOT EXISTS verification_due ON verification_queue(next_ms)")
    # Older installs can already have issued links. Never initiate a new payment.
    db.execute("""INSERT OR IGNORE INTO verification_queue (order_id,next_ms)
        SELECT g.order_id,MAX(g.verify_after,?) FROM tetrapay_payments g
        JOIN orders o ON o.id=g.order_id WHERE g.token IS NOT NULL AND o.expires>?
        AND o.status IN ('AWAITING_RECEIPT','PENDING_REVIEW')""", (current, current-GRACE_MS))


def enabled(db):
    return bool(db.execute("SELECT enabled FROM verification_settings WHERE id=1").fetchone()[0])


def bank_configured():
    return os.getenv("SMS_FORMAT") == "blu" or bool(os.getenv("SMS_ACCOUNT"))


def enqueue(db, order_id, current):
    db.execute("INSERT OR IGNORE INTO verification_queue(order_id,next_ms) VALUES (?,?)",
               (order_id, current + 30_000))


def due(db, current):
    if not enabled(db):
        return None
    row = db.execute("""SELECT q.order_id FROM verification_queue q
        JOIN orders o ON o.id=q.order_id JOIN tetrapay_payments g ON g.order_id=o.id
        WHERE q.next_ms<=? AND g.verify_after<=? AND g.token IS NOT NULL
        AND q.outcome<>'REVIEW' AND o.expires>? AND o.status IN ('AWAITING_RECEIPT','PENDING_REVIEW')
        ORDER BY q.next_ms LIMIT 1""", (current, current, current - GRACE_MS)).fetchone()
    return row[0] if row else None


def reserve(db, order_id, current):
    # This runs in the same write transaction as the shared verification cooldown.
    db.execute("""UPDATE verification_queue SET attempts=attempts+1, last_ms=?, next_ms=?
        WHERE order_id=?""", (current, current + 30_000, order_id))


def finish(db, order_id, current, outcome):
    if outcome == "DONE":
        db.execute("DELETE FROM verification_queue WHERE order_id=?", (order_id,))
        return
    row = db.execute("""SELECT q.attempts,q.outcome,o.expires FROM verification_queue q
        JOIN orders o ON o.id=q.order_id WHERE q.order_id=?""", (order_id,)).fetchone()
    if row:
        # Do not silently drop previously inconclusive payments after the final check.
        if current >= row["expires"] + GRACE_MS and row["outcome"] in ("RETRY", "REVIEW"):
            outcome = "REVIEW"
        delay = DELAYS[min(max(row["attempts"]-1, 0), len(DELAYS)-1)]
        db.execute("UPDATE verification_queue SET next_ms=?, outcome=? WHERE order_id=?",
                   (current + delay, outcome, order_id))


def describe(db, orders, current):
    """Add non-sensitive hints to orders already authorized by the caller."""
    pending = {}
    for order in orders:
        if order["status"] not in ("AWAITING_RECEIPT", "PENDING_REVIEW"):
            continue
        if order.get("payment_method") == "ONLINE_GATEWAY":
            pending[order["id"]] = order
    if pending:
        automatic = enabled(db)
        placeholders = ",".join("?" for _ in pending)
        for row in db.execute(f"SELECT order_id,outcome FROM verification_queue WHERE order_id IN ({placeholders})",
                              list(pending)):
            order = pending[row["order_id"]]
            if row["outcome"] == "REVIEW" or order["expires_at_ms"] + GRACE_MS <= current:
                order["verification_state"] = "REVIEW"
            elif automatic:
                order["verification_state"] = "GATEWAY_" + row["outcome"]
            else:
                order["verification_state"] = "ON_DEMAND"
    return orders


def dashboard(db, current):
    since = current - 86_400_000
    counts = dict(db.execute("""SELECT decision,COUNT(*) FROM decisions
        WHERE timestamp>=? AND decision IN ('SMS_APPROVED','TETRAPAY_PAID') GROUP BY decision""", (since,)))
    items = db.execute("""WITH open AS (
        SELECT q.order_id, q.attempts, q.last_ms, q.next_ms, g.mode, o.expires,
            json_extract(o.details,'$.base_price_toman') AS amount,
            CASE WHEN o.expires<=? THEN 'REVIEW' ELSE q.outcome END AS state
        FROM verification_queue q JOIN orders o ON o.id=q.order_id
        JOIN tetrapay_payments g ON g.order_id=q.order_id
        WHERE o.status IN ('AWAITING_RECEIPT','PENDING_REVIEW')
        AND (o.expires>? OR o.status='PENDING_REVIEW' OR q.outcome IN ('RETRY','REVIEW')))
        SELECT *, COUNT(*) OVER () AS total, SUM(state='REVIEW') OVER () AS reviews FROM open
        ORDER BY state='REVIEW' DESC, state='RETRY' DESC, next_ms LIMIT 50""",
                       (current-GRACE_MS, current-GRACE_MS)).fetchall()
    return {
        "enabled": enabled(db), "bank_configured": bank_configured(),
        "bank_approved": counts.get("SMS_APPROVED", 0), "online_approved": counts.get("TETRAPAY_PAID", 0),
        "bank_last_ms": db.execute("SELECT MAX(received) FROM deposits").fetchone()[0],
        "total": items[0]["total"] if items else 0, "reviews": items[0]["reviews"] if items else 0,
        "queue": [{k: row[k] for k in ("order_id","attempts","last_ms","next_ms","mode","amount","state")}
                  for row in items],
    }
