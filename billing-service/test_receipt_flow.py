"""Financial transitions on a synthetic SQLite database and HTTP client."""

import hashlib
import io
import json
import os
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from uuid import uuid4

from fastapi.testclient import TestClient
from PIL import Image

import main


class ReceiptFlowTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.origin = "https://billing.example.test"
        environment = patch.dict(os.environ, {
            "BILLING_DB": directory.name + "/orders.sqlite",
            "BILLING_PLANS": str(Path(__file__).resolve().parents[1] /
                                 "android-client/app/src/main/assets/plans_config.json"),
            "BILLING_KEY": "b" * 32,
            "ADMIN_PASSWORD": "a" * 32,
            "SMS_WEBHOOK_SECRET": "s" * 32,
            "PANEL_URL": "https://panel.example.test",
            "BILLING_PUBLIC_URL": self.origin,
            "DESTINATION_CARD": "1111222233334444",
            "CARD_HOLDER": "Synthetic payee",
            "CARD_BANK": "Test bank",
        })
        environment.start()
        self.addCleanup(environment.stop)
        main.initialize()
        self.client = TestClient(main.app, base_url=self.origin)
        self.addCleanup(self.client.close)
        token = "z" * 43
        self.admin = {"Cookie": f"{main.ADMIN_COOKIE}={token}", "Origin": self.origin, "Accept": "application/json"}
        self.alice = {"X-Purchase-Token": "a" * 64}
        self.bob = {"X-Purchase-Token": "b" * 64}
        with main.transaction() as db:
            db.execute("INSERT INTO admin_sessions VALUES (?,?)", (main.admin_session_digest(token), main.now() + 60_000))
        self.plan = self.client.get("/v1/billing/plans", headers=self.alice).json()["plans"][0]["id"]

    def create(self, identity, key=None, plan=None):
        headers = dict(identity, **{"Idempotency-Key": key or str(uuid4())})
        return self.client.post("/v1/billing/orders", headers=headers, json={"plan_id": plan or self.plan})

    @staticmethod
    def image(color="red"):
        out = io.BytesIO()
        Image.new("RGB", (22, 24), color).save(out, "PNG")
        return out.getvalue()

    def submit(self, order, identity=None, image=None, tracking="", last4=""):
        # A multipart body is used even when the optional image is absent, like Android Retrofit.
        parts = [("tracking_number", (None, tracking)), ("payer_card_last4", (None, last4))]
        if image is not None:
            parts.append(("receipt_image", ("proof.png", image, "image/png")))
        return self.client.post(f"/v1/billing/orders/{order}/receipt", headers=identity or self.alice, files=parts)

    def test_create_replays_while_provisioning_is_unavailable(self):
        key = str(uuid4())
        with patch("main.ensure_guest_checkout"):
            created = self.create(self.alice, key)
            self.assertEqual(created.status_code, 200)
        data = created.json()
        with patch("main.ensure_guest_checkout", side_effect=AssertionError("replay touched upstream")):
            self.assertEqual(self.create(self.alice, key).json()["id"], data["id"])
            conflict = self.create(self.alice, key, "different-plan")
        self.assertEqual((conflict.status_code, conflict.json()["detail"]), (409, "ORDER_IDEMPOTENCY_CONFLICT"))
        self.assertEqual(self.client.get("/v1/billing/orders/" + data["id"], headers=self.bob).status_code, 404)
        self.assertEqual(self.client.get("/v1/billing/orders?status=APPROVED", headers=self.alice).json(), {"orders": []})

    def test_receipt_replay_revision_and_private_approval(self):
        with patch("main.ensure_guest_checkout"):
            order = self.create(self.alice).json()["id"]
            other = self.create(self.bob).json()["id"]
        payload = self.image()
        self.assertEqual(self.submit(order, self.bob, payload).status_code, 404)
        with ThreadPoolExecutor(2) as pool:
            responses = list(pool.map(lambda _: self.submit(order, image=payload), range(2)))
        self.assertEqual([r.status_code for r in responses], [200, 200])
        self.assertTrue(all(r.json()["status"] == "PENDING_REVIEW" for r in responses))
        self.assertTrue(all(r.json()["receipt_upload_sha256"] == hashlib.sha256(payload).hexdigest() for r in responses))
        detail = f"/admin/api/orders/{order}"
        receipt = detail + "/receipt"
        self.assertEqual(self.client.get(receipt, headers=self.alice).status_code, 401)
        admin_order = self.client.get(detail, headers=self.admin).json()["order"]
        self.assertEqual(admin_order["receipt_revision"], 1)
        self.assertNotIn("receipt_upload_sha256", admin_order)
        self.assertEqual(self.client.get(receipt + "?revision=1", headers=self.admin).headers["content-type"], "image/jpeg")
        self.assertEqual(self.submit(other, self.bob, payload).json()["detail"], "RECEIPT_ALREADY_USED")
        self.assertEqual(self.submit(order, image=self.image("green")).json()["detail"], "RECEIPT_CONFLICT")
        added = self.submit(order, tracking="۱۲۳۴۵۶", last4="۱۳۷۹")
        self.assertEqual(added.json()["tracking_number"], "123456")
        self.assertEqual(added.json()["payer_card_last4"], "1379")
        self.assertNotIn("receipt_revision", added.json())
        self.assertEqual(self.submit(order, tracking="999999").json()["detail"], "RECEIPT_CONFLICT")
        self.assertEqual(self.client.get(receipt + "?revision=1", headers=self.admin).json()["detail"], "RECEIPT_CHANGED")
        review = f"/admin/orders/{order}"
        decision = {"decision": "APPROVED", "receipt_revision": "1"}
        self.assertEqual(self.client.post(review, headers=self.admin, data=decision).json()["detail"], "RECEIPT_CHANGED")
        decision["receipt_revision"] = "2"
        with ThreadPoolExecutor(2) as pool:
            statuses = sorted(pool.map(lambda _: self.client.post(review, headers=self.admin, data=decision).status_code,
                                       range(2)))
        self.assertEqual(statuses, [204, 409])
        self.assertEqual(self.client.get("/v1/billing/orders/" + order, headers=self.alice).json()["activation_status"], "PENDING")
        with main.transaction(write=False) as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM provisioning_jobs WHERE order_id=?", (order,)).fetchone()[0], 1)
            self.assertEqual(db.execute("SELECT COUNT(*) FROM decisions WHERE order_id=?", (order,)).fetchone()[0], 1)

    def test_rejection_reason_returns_to_owner_and_does_not_provision(self):
        with patch("main.ensure_guest_checkout"):
            order = self.create(self.alice).json()["id"]
        self.assertEqual(self.submit(order, tracking="١٢٣٤").json()["tracking_number"], "1234")
        decision = {"decision": "REJECTED", "reason": "مبلغ تطابق ندارد", "receipt_revision": "1"}
        path = f"/admin/orders/{order}"
        self.assertEqual(self.client.post(path, headers=self.admin, data=decision).status_code, 204)
        details = self.client.get(f"/v1/billing/orders/{order}", headers=self.alice).json()
        self.assertEqual(details["status"], "REJECTED")
        self.assertEqual(details["rejection_reason_fa"], decision["reason"])
        self.assertEqual(self.submit(order, image=self.image()).json()["detail"], "ORDER_CLOSED")
        decision["decision"] = "APPROVED"
        self.assertEqual(self.client.post(path, headers=self.admin, data=decision).status_code, 409)
        with main.transaction(write=False) as db:
            self.assertIsNone(db.execute("SELECT 1 FROM provisioning_jobs WHERE order_id=?", (order,)).fetchone())

    def test_unpaid_expired_order_cannot_receive_evidence(self):
        with patch("main.ensure_guest_checkout"):
            order = self.create(self.alice).json()["id"]
        with main.transaction() as db:
            db.execute("UPDATE orders SET expires=? WHERE id=?", (main.now() - 1, order))
        result = self.submit(order, image=self.image())
        self.assertEqual((result.status_code, result.json()["detail"]), (409, "PAYMENT_WINDOW_EXPIRED"))

    def test_over_limit_uploads_are_bounded_and_report_413(self):
        url = "/v1/billing/orders/" + "f" * 32 + "/receipt"
        response = self.client.post(url, headers=self.alice, content=b"x" * (main.MAX_RECEIPT_BODY + 1))
        self.assertEqual((response.status_code, response.json()["detail"]), (413, "RECEIPT_TOO_LARGE"))

        def stream():
            yield b"--proof\r\nContent-Disposition: form-data; name=\"receipt_image\"; filename=\"proof.jpg\"\r\n\r\n"
            for _ in range(13):
                yield b"x" * 65_536
            yield b"\r\n--proof--\r\n"

        response = self.client.post(url, headers=dict(self.alice, **{"Content-Type": "multipart/form-data; boundary=proof"}),
                                    content=stream())
        self.assertEqual((response.status_code, response.json()["detail"]), (413, "RECEIPT_TOO_LARGE"))

    def test_renewal_worker_preserves_receipt_uploaded_during_external_call(self):
        name = "synthetic-renewal"
        order = "f" * 32
        with main.transaction() as db:
            db.execute("INSERT INTO orders VALUES (?,?,?,?,?,?,?,?)", (
                order, main.secret_digest("purchase:" + self.alice["X-Purchase-Token"]),
                str(uuid4()), 1000, "AWAITING_RECEIPT", main.now(), main.now() + 60_000,
                json.dumps({"payment_method": "CARD_TO_CARD", "renewal_target": name,
                            "purchased_plan": {"duration_days": 30}}),
            ))
            main.decide(db, order, "APPROVED", "SMS_APPROVED")

        def panel_lookup(*_):
            response = self.submit(order, image=self.image(), tracking="123456")
            self.assertEqual(response.status_code, 200)
            return {"status": "active"}

        with (patch("main.provisioning.renewal_account", side_effect=panel_lookup),
              patch("main.provisioning.renewal_changes", return_value=({"expire": 1}, main.now())),
              patch("main.provisioning.apply_renewal")):
            main.process_provisioning_job()
        final = self.client.get("/v1/billing/orders/" + order, headers=self.alice).json()
        self.assertEqual(final["activation_status"], "READY")
        self.assertEqual(final["tracking_number"], "123456")
        self.assertTrue(final["has_receipt_image"])

    def test_startup_migrates_existing_receipt_metadata_and_keeps_orders(self):
        with patch("main.ensure_guest_checkout"):
            existing = self.create(self.alice).json()["id"]
            other = self.create(self.bob).json()["id"]
        payload = self.image()
        self.assertEqual(self.submit(existing, image=payload).status_code, 200)
        with main.transaction() as db:
            db.execute("DROP TABLE receipt_fingerprints")
            db.execute("UPDATE orders SET details=json_remove(details, '$.has_receipt_image') WHERE id=?", (existing,))
        main.initialize()
        self.assertTrue(self.client.get("/v1/billing/orders/" + existing, headers=self.alice).json()["has_receipt_image"])
        self.assertEqual(self.submit(other, self.bob, payload).json()["detail"], "RECEIPT_ALREADY_USED")
