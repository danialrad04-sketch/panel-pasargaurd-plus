"""Versioned Android content, membership, referral credits and customer tools."""

import hashlib
import json
import secrets
from typing import Literal

from fastapi import HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field

DAY = 86400000


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, strict=True)


class Story(Strict):
    title: str = Field(min_length=1, max_length=70)
    body: str = Field(min_length=1, max_length=240)
    label: str = Field(min_length=1, max_length=26)
    action: Literal["stats", "store", "servers", "diagnostics"]
    art: Literal["sunset", "violet", "ocean"]
    poster: str = Field(default="", pattern=r"^(?:[a-f0-9]{64})?$")
    until: int = Field(default=0, ge=0, le=4102444800000)


class Program(Strict):
    stories: list[Story] = Field(default_factory=list, max_length=6)
    maintenance: str = Field(default="", max_length=160)
    minimum: int = Field(default=0, ge=0, le=1000000)
    palette: Literal["", "OCEAN", "JADE", "DUSK", "OBSIDIAN", "AURORA", "PLUM", "MIDNIGHT", "AMOLED"] = ""
    planner: bool = True
    radar: bool = True
    club: bool = False
    gifts: bool = False
    autopay: bool = False
    wheel: bool = False
    bonus_gb: int = Field(default=0, ge=0, le=500)
    expiry_discount: int = Field(default=0, ge=0, le=50)
    milestone: int = Field(default=3, ge=2, le=100)
    cost: int = Field(default=300, ge=100, le=100000)
    percent: int = Field(default=10, ge=1, le=50)
    pause_updates: bool = False
    rollout: int = Field(default=100, ge=0, le=100)
    stop_sales: bool = False
    card: bool = True
    wallet: bool = True
    gateway: bool = True
    order: list[str] = Field(default_factory=list, max_length=100)


class Publish(Strict):
    revision: int
    program: Program


class Action(Strict):
    action: Literal["redeem", "join", "logoutOthers", "spin", "version", "forget"]
    value: str = Field(default="", max_length=24)


class Campaign(Strict):
    message: str = Field(min_length=10, max_length=500)
    days: int = Field(ge=7, le=365)
    preview: bool
    signature: str = Field(default="", max_length=64)


def secrets_digest(message, days, audience):
    return hashlib.sha256(json.dumps([message, days, sorted(audience)]).encode()).hexdigest()


class Note(Strict):
    credit: int = Field(default=0, ge=0, le=10000000)
    customer: str = Field(min_length=1, max_length=100)
    message: str = Field(min_length=1, max_length=600)
    bonus: int = Field(default=0, ge=0, le=5000)
    key: str = Field(pattern=r"^[a-f0-9-]{36}$")


def initialize(db):
    for sql in (
        "CREATE TABLE IF NOT EXISTS studio_images(id TEXT PRIMARY KEY, image BLOB NOT NULL, created INTEGER NOT NULL)",
        """CREATE TABLE IF NOT EXISTS studio_history(
            revision INTEGER PRIMARY KEY, created INTEGER NOT NULL, program TEXT NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS club(
            customer TEXT PRIMARY KEY REFERENCES customer_accounts(id), owner TEXT NOT NULL UNIQUE,
            invite TEXT NOT NULL UNIQUE, parent TEXT REFERENCES club(customer))""",
        """CREATE TABLE IF NOT EXISTS club_codes(
            code TEXT PRIMARY KEY REFERENCES reward_codes(code), customer TEXT NOT NULL REFERENCES club(customer),
            cost INTEGER NOT NULL, created INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS club_notes(
            key TEXT PRIMARY KEY, customer TEXT NOT NULL REFERENCES customer_accounts(id),
            message TEXT NOT NULL, bonus INTEGER NOT NULL, created INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS renewal_rules(
            original TEXT PRIMARY KEY REFERENCES orders(id),customer TEXT NOT NULL REFERENCES customer_accounts(id),
            mode TEXT NOT NULL,price INTEGER NOT NULL,revision TEXT NOT NULL,nonce TEXT NOT NULL,scheduled INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS gift_log(payer TEXT,request_key TEXT UNIQUE,recipient TEXT,
            order_id TEXT PRIMARY KEY, created INTEGER)""",
        "CREATE TABLE IF NOT EXISTS manual_credit(key TEXT PRIMARY KEY REFERENCES club_notes(key),customer_id TEXT,amount INTEGER)",
        "CREATE TABLE IF NOT EXISTS versions(customer TEXT PRIMARY KEY, build TEXT, updated INTEGER)",
        "CREATE TABLE IF NOT EXISTS spins(customer TEXT, round INTEGER, PRIMARY KEY(customer,round))",
        "CREATE TABLE IF NOT EXISTS saved_cards(number TEXT PRIMARY KEY, holder TEXT, bank TEXT, updated INTEGER)",
        """CREATE TABLE IF NOT EXISTS renewal_snapshot(
            original TEXT PRIMARY KEY REFERENCES renewal_rules(original) ON DELETE CASCADE,
            checked INTEGER NOT NULL, expires INTEGER NOT NULL)""",
        "CREATE INDEX IF NOT EXISTS renewal_due ON renewal_rules(scheduled)",
        "CREATE INDEX IF NOT EXISTS club_parent ON club(parent)",
        "CREATE INDEX IF NOT EXISTS club_notes_customer ON club_notes(customer,created)",
        "CREATE INDEX IF NOT EXISTS club_codes_customer ON club_codes(customer)",
        "CREATE TABLE IF NOT EXISTS otp_used (step INTEGER PRIMARY KEY)",
        "CREATE TABLE IF NOT EXISTS admin_identity (digest TEXT PRIMARY KEY REFERENCES admin_sessions(digest) ON DELETE CASCADE, name TEXT NOT NULL)",
    ):
        db.execute(sql)


def latest(db):
    record = db.execute("SELECT revision,program FROM studio_history ORDER BY revision DESC LIMIT 1").fetchone()
    return (record[0], Program.model_validate_json(record[1])) if record else (0, Program())


def allowed(program, method):
    return not program.stop_sales and {
        "CARD_TO_CARD": program.card,
        "WALLET": program.wallet,
        "ONLINE_GATEWAY": program.gateway,
    }.get(method, False)


def owned(db, code, owner):
    row = db.execute("SELECT owner FROM club_codes JOIN club USING(customer) WHERE code=?", (code,)).fetchone()
    return not row or row[0] == owner


def member(db, customer, owner):
    db.execute(
        """INSERT INTO club(customer,owner,invite) VALUES(?,?,?)
                ON CONFLICT(customer) DO NOTHING""",
        (customer, owner, secrets.token_hex(6).upper()),
    )
    return db.execute("SELECT * FROM club WHERE customer=?", (customer,)).fetchone()


PAID = """o.status='APPROVED' AND NOT COALESCE(json_extract(o.details,'$.gateway_sandbox'),0)
          AND NOT EXISTS (SELECT 1 FROM customer_refunds r WHERE r.order_id=o.id
          OR 'pg_' || substr(r.order_id,1,28)=json_extract(o.details,'$.renewal_target'))"""


def benefits(db, customer, owner):
    paid = db.execute(f"SELECT count(*) FROM orders o WHERE o.owner=? AND {PAID}", (owner,)).fetchone()[0]
    invited = db.execute(
        f"""SELECT count(*) FROM club c WHERE parent=? AND EXISTS(
                         SELECT 1 FROM orders o WHERE o.owner=c.owner AND {PAID})""",
        (customer,),
    ).fetchone()[0]
    bonus = db.execute("SELECT coalesce(sum(bonus),0) FROM club_notes WHERE customer=?", (customer,)).fetchone()[0]
    spent = db.execute("SELECT coalesce(sum(cost),0) FROM club_codes WHERE customer=?", (customer,)).fetchone()[0]
    return paid, invited, max(0, paid * 100 + 50 * invited + bonus - spent)


def mount(app, admin, transaction, now, customers, owner_for, verify, audit, admin_session, setting):
    @app.get("/v1/studio")
    def feed():
        with transaction(write=False) as db:
            revision, p = latest(db)
            result = p.model_dump(include={"planner", "radar", "maintenance", "minimum", "club", "palette"})
            result["stories"] = [s.model_dump() for s in p.stories if not s.until or s.until > now()]
            return dict(result, revision=revision)

    @admin.get("/api/studio")
    def console(q: str = ""):
        with transaction(write=False) as db:
            revision, p = latest(db)
            versions = [
                {"revision": r[0], "created": r[1], "program": Program.model_validate_json(r[2])}
                for r in db.execute("SELECT * FROM studio_history ORDER BY revision DESC LIMIT 10")
            ]
            rows = db.execute(
                """SELECT id,email,created FROM customer_accounts WHERE instr(email,?)
                              ORDER BY created DESC LIMIT 25""",
                (q.strip().lower()[:100],),
            ).fetchall()
            clients = []
            for row in rows:
                uid = row["id"]
                owner = owner_for(uid)
                paid, invited, points = benefits(db, uid, owner)
                total = db.execute(
                    f"""SELECT coalesce(sum(json_extract(details,'$.base_price_toman')),0)
                                     FROM orders o WHERE owner=? AND {PAID}""",
                    (owner,),
                ).fetchone()[0]
                activity = db.execute(
                    f"SELECT max(created) FROM orders o WHERE owner=? AND {PAID}", (owner,)
                ).fetchone()[0]
                devices = db.execute(
                    "SELECT count(*) FROM customer_sessions WHERE customer_id=? AND expires>?", (uid, now())
                ).fetchone()[0]
                clients.append(
                    dict(
                        row, paid=paid, invited=invited, points=points, total=total, activity=activity, sessions=devices
                    )
                )
            count = db.execute("SELECT count(*) FROM customer_accounts").fetchone()[0]
            current = now()
            sales = db.execute(
                f"""SELECT count(*),coalesce(sum(json_extract(details,'$.base_price_toman')),0)
                               FROM orders o WHERE created>=? AND {PAID}""",
                (current - 30 * DAY,),
            ).fetchone()
            buyers = db.execute(f"""SELECT count(*) FROM club c WHERE EXISTS(
                 SELECT 1 FROM orders o WHERE o.owner=c.owner AND {PAID})""").fetchone()[0]
            visitors = db.execute("SELECT count(*) FROM club").fetchone()[0]
            tracked = db.execute(
                """SELECT count(*),
                count(CASE WHEN expires<=? THEN 1 END),
                count(CASE WHEN expires>? AND expires<=? THEN 1 END)
                FROM renewal_snapshot WHERE checked>?""",
                (current, current, current + 3 * DAY, current - 2 * 3600000),
            ).fetchone()
            counts = {row[0]: row[1] for row in db.execute("SELECT build,count(*) FROM versions GROUP BY build")}
            return {
                "revision": revision,
                "program": p,
                "versions": versions,
                "clients": clients,
                "builds": counts,
                "tracked": tracked[0],
                "expired": tracked[1],
                "expiring": tracked[2],
                "buyers": buyers,
                "visitors": visitors,
                "customers": count,
                "sales": sales[0],
                "revenue": sales[1],
                "sessions": db.execute("SELECT count(*) FROM admin_sessions WHERE expires>?", (current,)).fetchone()[0],
            }

    @admin.post("/api/studio")
    def publish(request: Request, body: Publish):
        verify(request)
        with transaction() as db:
            revision, old = latest(db)
            if revision != body.revision:
                raise HTTPException(409, "REVISION_CHANGED")
            for story in body.program.stories:
                if (
                    story.poster
                    and not db.execute("SELECT 1 FROM studio_images WHERE id=?", (story.poster,)).fetchone()
                ):
                    raise HTTPException(409, "POSTER_MISSING")
            if body.program.stop_sales and not body.program.maintenance:
                raise HTTPException(422, "NOTICE_REQUIRED")
            db.execute(
                "INSERT INTO studio_history VALUES(?,?,?)", (revision + 1, now(), body.program.model_dump_json())
            )
            if old.autopay and not body.program.autopay:
                # A future re-enable must not resurrect old payment consent.
                db.execute("DELETE FROM renewal_rules WHERE mode='wallet'")
            audit(db, "STUDIO_PUBLISH", now())
            return {"revision": revision + 1}

    @admin.post("/api/studio/signout")
    def signout(request: Request):
        verify(request)
        digest = admin_session(request)
        if not digest:
            raise HTTPException(401)
        with transaction() as db:
            db.execute("DELETE FROM admin_sessions WHERE digest<>?", (digest,))
            audit(db, "REVOKE_SESSIONS", now())
        return {"ok": True}

    @admin.get("/api/studio/customer/{uid}")
    def account_summary(uid: str):
        with transaction(write=False) as db:
            if not db.execute("SELECT id FROM customer_accounts WHERE id=?", (uid,)).fetchone():
                raise HTTPException(404)
            purchases = db.execute(
                """SELECT id,status,created,json_extract(details,'$.plan_title_fa') AS title,
                json_extract(details,'$.base_price_toman') AS price FROM orders WHERE owner=?
                ORDER BY created DESC LIMIT 50""",
                (owner_for(uid),),
            )
            notes = db.execute(
                """SELECT message,bonus,created,coalesce(amount,0) AS credit FROM club_notes
                LEFT JOIN manual_credit USING(key) WHERE customer=? ORDER BY created DESC LIMIT 10""",
                (uid,),
            )
            devices = db.execute(
                """SELECT expires FROM customer_sessions WHERE customer_id=? AND expires>?
                                   ORDER BY expires DESC LIMIT 30""",
                (uid, now()),
            )
            rules = db.execute(
                """SELECT original,mode,price,expires,checked FROM renewal_rules
                LEFT JOIN renewal_snapshot USING(original) WHERE customer=?""",
                (uid,),
            )
            return {
                "orders": [dict(row) for row in purchases],
                "messages": [dict(row) for row in notes],
                "sessions": [row[0] for row in devices],
                "rules": [dict(row) for row in rules],
            }

    @admin.post("/api/studio/customer/{uid}/revoke")
    def revoke(uid: str, request: Request):
        verify(request)
        with transaction() as db:
            db.execute("DELETE FROM customer_sessions WHERE customer_id=?", (uid,))
            db.execute("DELETE FROM support_devices WHERE customer=?", (uid,))
            audit(db, "CUSTOMER_SIGNOUT", now())
        return {"ok": True}

    @admin.post("/api/studio/campaign")
    def campaign(request: Request, body: Campaign):
        verify(request)
        with transaction() as db:
            rows = db.execute(
                f"""SELECT c.customer FROM club c JOIN orders o ON o.owner=c.owner
                WHERE {PAID} GROUP BY c.customer HAVING max(o.created)<? ORDER BY max(o.created) DESC LIMIT 501""",
                (now() - body.days * DAY,),
            ).fetchall()
            audience = [r[0] for r in rows]
            signature = secrets_digest(body.message, body.days, audience)
            if body.preview:
                return {"audience": len(audience), "signature": signature}
            if len(audience) > 500 or not audience or signature != body.signature:
                raise HTTPException(409, "AUDIENCE_CHANGED")
            for uid in audience:
                key = "return:" + secrets_digest(body.message, body.days, [uid])
                db.execute("INSERT OR IGNORE INTO club_notes VALUES(?,?,?,?,?)", (key, uid, body.message, 0, now()))
            audit(db, "RETURN_CAMPAIGN", now())
            return {"ok": True}

    @admin.post("/api/studio/note")
    def note(request: Request, body: Note):
        verify(request)
        with transaction() as db:
            if not db.execute("SELECT 1 FROM customer_accounts WHERE id=?", (body.customer,)).fetchone():
                raise HTTPException(404)
            if db.execute(
                "INSERT OR IGNORE INTO club_notes VALUES(?,?,?,?,?)",
                (body.key, body.customer, body.message, body.bonus, now()),
            ).rowcount:
                if body.credit:
                    db.execute("INSERT INTO manual_credit VALUES(?,?,?)", (body.key, body.customer, body.credit))
                audit(db, "CLUB_CREDIT" if body.credit else "CLUB_MESSAGE", now())
            else:
                prior = db.execute(
                    """SELECT customer,message,bonus,coalesce(amount,0) FROM club_notes
                    LEFT JOIN manual_credit USING(key) WHERE key=?""",
                    (body.key,),
                ).fetchone()
                if tuple(prior) != (body.customer, body.message, body.bonus, body.credit):
                    raise HTTPException(409, "DUPLICATE_KEY")
            return {"ok": True}

    @app.get("/v1/customer/club")
    def club_read(request: Request):
        return club(request, None)

    @app.post("/v1/customer/club")
    def club_write(request: Request, body: Action):
        customers.protect(request)
        return club(request, body)

    def club(request, body):
        account = customers.require(request)
        uid = account["id"]
        owner = owner_for(uid)
        digest = customers.session_digest(request)
        if body:
            customers.rate(request, "club", account["email"], source_limit=60, email_limit=20, window=600000)
        with transaction() as db:
            _, p = latest(db)
            me = member(db, uid, owner)
            paid, invited, points = benefits(db, uid, owner)
            join = not me["parent"] and not db.execute("SELECT 1 FROM orders WHERE owner=?", (owner,)).fetchone()
            prize = 0
            spins = db.execute("SELECT count(*) FROM spins WHERE customer=?", (uid,)).fetchone()[0]
            if body and body.action == "version":
                if not body.value.isascii() or not body.value.isdigit() or len(body.value) > 9:
                    raise HTTPException(422)
                db.execute("INSERT OR REPLACE INTO versions VALUES(?,?,?)", (uid, body.value, now()))
            elif body and body.action == "forget":
                db.execute("DELETE FROM versions WHERE customer=?", (uid,))
            elif body and body.action == "logoutOthers":
                db.execute("DELETE FROM customer_sessions WHERE customer_id=? AND digest<>?", (uid, digest))
            elif body and not p.club:
                raise HTTPException(409, "CLUB_PAUSED")
            elif body and body.action == "spin":
                if not p.wheel or paid // p.milestone <= spins or body.value != str(spins):
                    raise HTTPException(409)
                prize = secrets.choice((10, 20, 30, 40))
                db.execute("INSERT INTO spins VALUES(?,?)", (uid, spins))
                db.execute(
                    "INSERT INTO club_notes VALUES(?,?,?,?,?)",
                    (secrets.token_hex(16), uid, f"گردونهٔ باشگاه · {prize} امتیاز هدیه", prize, now()),
                )
                spins += 1
                paid, invited, points = benefits(db, uid, owner)
            elif body and body.action == "join":
                parent = db.execute("SELECT customer FROM club WHERE invite=?", (body.value.upper(),)).fetchone()
                if (
                    not join
                    or not parent
                    or parent[0] == uid
                    or db.execute(
                        """WITH RECURSIVE tree(id) AS (
                    SELECT ? UNION SELECT c.customer FROM club c JOIN tree ON c.parent=tree.id)
                    SELECT 1 FROM tree WHERE id=?""",
                        (uid, parent[0]),
                    ).fetchone()
                ):
                    raise HTTPException(409, "INVITE_INVALID")
                db.execute("UPDATE club SET parent=? WHERE customer=?", (parent[0], uid))
                join = False
            codes = [
                r[0]
                for r in db.execute(
                    """SELECT c.code FROM club_codes c JOIN reward_codes r ON c.code=r.code
                WHERE c.customer=? AND r.active=1 AND NOT EXISTS(SELECT 1 FROM orders o WHERE
                json_extract(o.details,'$.discount_code')=c.code AND (status IN ('APPROVED','PENDING_REVIEW')
                OR (status='AWAITING_RECEIPT' AND expires>?) OR EXISTS(SELECT 1 FROM tetrapay_payments t
                WHERE t.order_id=o.id AND t.token IS NOT NULL))) ORDER BY c.created DESC""",
                    (uid, now()),
                )
            ]
            if body and body.action == "redeem":
                if points < p.cost or codes:
                    raise HTTPException(409, "REDEMPTION_UNAVAILABLE")
                code = "D5-" + secrets.token_hex(8).upper()
                db.execute("INSERT INTO reward_codes VALUES (?,?,0,1,1)", (code, p.percent))
                db.execute("INSERT INTO club_codes VALUES(?,?,?,?)", (code, uid, p.cost, now()))
                points -= p.cost
                codes.append(code)
            messages = [
                r[0]
                for r in db.execute(
                    """SELECT message FROM club_notes WHERE customer=?
                                                 ORDER BY created DESC LIMIT 20""",
                    (uid,),
                )
            ]
            sessions = db.execute(
                "SELECT count(*) FROM customer_sessions WHERE customer_id=? AND expires>?", (uid, now())
            ).fetchone()[0]
            return {
                "tier": "Diamond" if paid >= 12 else "Gold" if paid >= 6 else "Silver" if paid >= 3 else "Bronze",
                "paid": paid,
                "invited": invited,
                "points": points,
                "invite": me["invite"],
                "canJoin": join,
                "codes": codes,
                "messages": messages,
                "sessions": sessions,
                "cost": p.cost,
                "percent": p.percent,
                "enabled": p.club,
                "gifts": p.gifts and allowed(p, "WALLET"),
                "spins": spins,
                "prize": prize,
                "reported": bool(db.execute("SELECT 1 FROM versions WHERE customer=?", (uid,)).fetchone()),
                "wheel": p.wheel and p.club,
                "milestone": p.milestone,
                "share": setting("BILLING_PUBLIC_URL") + "/invite/" + me["invite"],
            }


def milestone_bonus(db, order, details):
    """Snapshot a single award in the same commit as approval, before provisioning."""
    target = details.get("renewal_target")
    if not target or "bonus_gb" in details or details.get("gateway_sandbox"):
        return
    program = latest(db)[1]
    units = details.get("purchased_plan", {}).get("data_limit_gb")
    if not program.bonus_gb or not units:
        return
    prior = db.execute(
        f"""SELECT count(*) FROM orders o WHERE o.id<>? AND {PAID}
                       AND json_extract(o.details,'$.renewal_target')=?""",
        (order, target),
    ).fetchone()[0]
    if (prior + 1) % program.milestone == 0:
        details["bonus_gb"] = program.bonus_gb
        details["purchased_plan"]["data_limit_gb"] += program.bonus_gb


def expiry_offer(db, uid, key, current):
    program = latest(db)[1]
    if not program.expiry_discount or not program.club:
        return
    code = "D5-" + secrets.token_hex(8).upper()
    db.execute("INSERT INTO reward_codes VALUES (?,?,0,1,1)", (code, program.expiry_discount))
    db.execute("INSERT INTO club_codes VALUES(?,?,0,?)", (code, uid, current))
    message = f"پیشنهاد تمدید · {program.expiry_discount}٪ تخفیف یک‌بارمصرف برای یک پلن بدون کمپین · {code}"
    db.execute("INSERT INTO club_notes VALUES(?,?,?,?,?)", (key + ":coupon", uid, message, 0, current))


def xlsx(csv_content):
    """Write all non-numeric cells as inline strings. Never interpret order text as a formula."""
    import csv
    from html import escape
    from io import BytesIO, StringIO
    from zipfile import ZIP_DEFLATED, ZipFile

    stream = BytesIO()
    rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

    def relationship(kind, target):
        return (
            '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
            f'<Relationship Id="rId1" Type="{rel}/{kind}" Target="{target}"/></Relationships>'
        )

    with ZipFile(stream, "w", ZIP_DEFLATED) as output:
        output.writestr(
            "[Content_Types].xml",
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        </Types>""",
        )
        output.writestr("_rels/.rels", relationship("officeDocument", "xl/workbook.xml"))
        output.writestr("xl/_rels/workbook.xml.rels", relationship("worksheet", "worksheets/sheet1.xml"))
        output.writestr(
            "xl/workbook.xml",
            f'<workbook xmlns="{main}" xmlns:r="{rel}"><sheets><sheet name="Orders" sheetId="1" r:id="rId1"/></sheets></workbook>',
        )
        with output.open("xl/worksheets/sheet1.xml", "w") as xml:
            xml.write(
                f'<worksheet xmlns="{main}"><cols><col min="1" max="5" width="32" customWidth="1"/></cols><sheetData>'.encode()
            )
            for line in csv.reader(StringIO(csv_content)):
                cells = [
                    f"<c><v>{v}</v></c>"
                    if i in (1, 4) and v.isdigit()
                    else f'<c t="inlineStr"><is><t>{escape(v)}</t></is></c>'
                    for i, v in enumerate(line)
                ]
                xml.write(("<row>" + "".join(cells) + "</row>").encode())
            xml.write(b'</sheetData><autoFilter ref="A1:E1"/></worksheet>')
    return stream.getvalue()
