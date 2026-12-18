import hmac
import json
from urllib.error import HTTPError

import pytest
import tetrapay

TOKEN = "fixture-test-token"
SECRET = "whsec_fixture-key-used-only-in-tests"
CALLBACK = "https://billing.test/v1/billing/tetrapay/return"
WEBHOOK = "https://billing.test/v1/billing/tetrapay/webhook"


def response(mode):
    host = tetrapay.PAYMENT_HOST[mode]
    return {"token": TOKEN, "amount": "1250000", "payment_url": f"https://{host}/pay/{TOKEN}",
            "expires_at": "2026-12-17T19:00:00Z", "payable_amount": "1256250"}


@pytest.mark.parametrize("mode", ["live", "sandbox"])
def test_create_and_verify_requests(mode, monkeypatch):
    cfg = tetrapay.Config(mode, "fixture-api-key-not-production", SECRET)
    calls = []

    class Response:
        def __enter__(self):
            return self

        def __exit__(self, *_):
            pass

        def read(self, _):
            return json.dumps(response(mode)).encode()

    class Endpoint:
        def open(self, request, timeout):
            assert timeout == 8
            calls.append(request)
            return Response()

    monkeypatch.setattr(tetrapay, "build_opener", lambda redirects: Endpoint())
    payment = tetrapay.create(cfg, "order-test-1", 1_250_000, CALLBACK, WEBHOOK)
    assert payment["token"] == TOKEN
    tetrapay.verify(cfg, TOKEN)
    create, verify = calls
    assert (create.method, create.full_url) == ("POST", tetrapay.API_BASE[mode] + "/payments")
    assert create.get_header("Authorization") == "Bearer fixture-api-key-not-production"
    assert json.loads(create.data) == {
        "amount": "1250000", "order_id": "order-test-1", "callback_url": CALLBACK,
        "webhook_url": WEBHOOK, "description": "Donino Vpn", "allow_partial": False,
    }
    assert verify.full_url == tetrapay.API_BASE[mode] + f"/payments/{TOKEN}/verify"
    assert verify.method == "POST" and verify.data is None


@pytest.mark.parametrize("url", [
    "http://tetrapay.online/pay/fixture-test-token",
    "https://tetrapay.online@malicious.test/pay/fixture-test-token",
    "https://tetrapay.online.malicious.test/pay/fixture-test-token",
    "https://tetrapay.online:8443/pay/fixture-test-token",
    "https://tetrapay.online/pay/another-token",
    "https://sandbox.tetra98.com/pay/fixture-test-token",
])
def test_bad_provider_url(url, monkeypatch):
    monkeypatch.setattr(tetrapay, "_post", lambda *_: {**response("live"), "payment_url": url})
    with pytest.raises(tetrapay.TetraPayError):
        tetrapay.create(tetrapay.Config("live", "fixture-key", SECRET), "fixture", 1_250_000, CALLBACK, WEBHOOK)


def test_disabling_offer_keeps_existing_orders_verifiable(monkeypatch):
    monkeypatch.setenv("TETRAPAY_ENABLED", "false")
    monkeypatch.setenv("TETRAPAY_MODE", "live")
    monkeypatch.setenv("TETRAPAY_API_KEY", "fixture-not-a-production-key")
    monkeypatch.setenv("TETRAPAY_WEBHOOK_SECRET", SECRET)
    assert tetrapay.config().enabled is False
    assert SECRET not in repr(tetrapay.config())


def test_no_redirect_or_unsanitized_provider_errors(monkeypatch):
    class Endpoint:
        def open(self, request, timeout):
            raise HTTPError(request.full_url, 302, SECRET, {"Location": "https://other.test/"}, None)

    assert tetrapay.NoRedirect().redirect_request(None, None, 302, "", {}, "https://other.test/") is None
    monkeypatch.setattr(tetrapay, "build_opener", lambda redirects: Endpoint())
    with pytest.raises(tetrapay.TetraPayError, match=r"^TetraPay returned HTTP 302$"):
        tetrapay.verify(tetrapay.Config("live", "fixture-key", SECRET), TOKEN)


def test_webhook_hmac_raw_bytes_timestamp_and_mode(monkeypatch):
    when = 1_800_000_000
    monkeypatch.setattr(tetrapay.time, "time", lambda: when)
    event_id = "fixture-event"
    event = {"event": "payment.paid", "event_id": event_id, "status": "paid", "sandbox": True}
    raw = json.dumps(event).encode()

    def signature(timestamp, body):
        digest = hmac.digest(SECRET.encode(), str(timestamp).encode() + b"." + body, "sha256").hex()
        return f"t={timestamp},v1={digest}"

    cfg = tetrapay.Config("sandbox", "fixture-key", SECRET)
    assert tetrapay.webhook(cfg, raw, signature(when, raw), event_id) == event
    for signature_header, event_header, payload in (
        (signature(when - 301, raw), event_id, raw),
        (signature(when + 301, raw), event_id, raw),
        (signature(when, raw), event_id, raw + b" "),
        (signature(when, raw), "another-event", raw),
    ):
        with pytest.raises(tetrapay.TetraPayError):
            tetrapay.webhook(cfg, payload, signature_header, event_header)
    with pytest.raises(tetrapay.TetraPayError):
        tetrapay.webhook(tetrapay.Config("live", "fixture-key", SECRET), raw, signature(when, raw), event_id)


def test_amount_returned_by_provider_must_match(monkeypatch):
    monkeypatch.setattr(tetrapay, "_post", lambda *_: {**response("live"), "amount": "100"})
    with pytest.raises(tetrapay.TetraPayError):
        tetrapay.create(tetrapay.Config("live", "fixture-key", SECRET), "fixture", 1_250_000, CALLBACK, WEBHOOK)
