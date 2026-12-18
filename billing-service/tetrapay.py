"""Server-side client for the documented TetraPay v1 payment API."""
import hashlib
import hmac
import json
import os
import re
import time
from dataclasses import dataclass, field
from http.client import HTTPException as HTTPProtocolError
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

API_BASE = {
    "live": "https://api.tetra98.com/api/v1",
    "sandbox": "https://api.sandbox.tetra98.com/api/v1",
}
PAYMENT_HOST = {"live": "tetrapay.online", "sandbox": "sandbox.tetra98.com"}
MAX_RESPONSE = 16_384
TOKEN = re.compile(r"[A-Za-z0-9_-]{1,128}")
ORDER_ID = re.compile(r"[A-Za-z0-9_.:-]{1,64}")
SIGNATURE = re.compile(r"t=([0-9]{1,12}),\s*v1=([a-fA-F0-9]{64})")
EVENT_ID = re.compile(r"[A-Za-z0-9_.:-]{1,128}")


class TetraPayError(Exception):
    """Sanitized provider or configuration failure."""


@dataclass(frozen=True)
class Config:
    mode: str
    api_key: str = field(repr=False)
    webhook_secret: str = field(repr=False)
    enabled: bool = True


def config():
    enabled = os.getenv("TETRAPAY_ENABLED", "false").strip().lower()
    mode = os.getenv("TETRAPAY_MODE", "live").strip().lower()
    api_key = os.getenv("TETRAPAY_API_KEY", "").strip()
    webhook_secret = os.getenv("TETRAPAY_WEBHOOK_SECRET", "").strip()
    if (enabled not in {"true", "false"} or mode not in API_BASE
            or not re.fullmatch(r"[!-~]{16,512}", api_key)
            or not re.fullmatch(r"whsec_[!-~]{12,512}", webhook_secret)):
        return None
    return Config(mode, api_key, webhook_secret, enabled == "true")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _json(raw):
    try:
        data = json.loads(raw)
    except (ValueError, UnicodeError, RecursionError):
        raise TetraPayError("Invalid provider response") from None
    if not isinstance(data, dict):
        raise TetraPayError("Invalid provider response")
    return data


def _post(cfg, path, body=None):
    if cfg.mode not in API_BASE:
        raise TetraPayError("Invalid provider mode")
    headers = {"Authorization": f"Bearer {cfg.api_key}", "Accept": "application/json"}
    payload = None
    if body is not None:
        payload = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    request = Request(API_BASE[cfg.mode] + path, data=payload, headers=headers, method="POST")
    try:
        with build_opener(NoRedirect()).open(request, timeout=8) as response:
            raw = response.read(MAX_RESPONSE + 1)
    except HTTPError as error:
        error.close()
        raise TetraPayError(f"TetraPay returned HTTP {error.code}") from None
    except (URLError, OSError, HTTPProtocolError):
        raise TetraPayError("TetraPay is unavailable") from None
    if len(raw) > MAX_RESPONSE:
        raise TetraPayError("TetraPay response is too large")
    return _json(raw)


def _parts(url):
    if not isinstance(url, str) or len(url) > 2000 or any(not 33 <= ord(c) <= 126 for c in url) or "\\" in url:
        raise TetraPayError("Invalid TetraPay URL")
    try:
        parts = urlsplit(url)
        if parts.scheme != "https" or not parts.hostname or parts.username is not None or parts.password is not None:
            raise ValueError
        if parts.fragment or parts.port not in (443, None):
            raise ValueError
    except ValueError:
        raise TetraPayError("Invalid TetraPay URL") from None
    return parts


def _valid_token(token):
    return isinstance(token, str) and TOKEN.fullmatch(token) is not None


def validate_payment_url(cfg, url, token):
    parts = _parts(url)
    if (parts.hostname != PAYMENT_HOST.get(cfg.mode) or not parts.path
            or not _valid_token(token) or parts.path.rstrip("/").rsplit("/", 1)[-1] != token):
        raise TetraPayError("Unrecognized payment page")
    return url


def create(cfg, order_id, amount_rial, callback_url, webhook_url):
    callback = _parts(callback_url)
    event = _parts(webhook_url)
    if callback.netloc != event.netloc or not ORDER_ID.fullmatch(order_id) or type(amount_rial) is not int or amount_rial <= 0:
        raise TetraPayError("Invalid payment request")
    data = _post(cfg, "/payments", {
        "amount": str(amount_rial),
        "order_id": order_id,
        "callback_url": callback_url,
        "webhook_url": webhook_url,
        "allow_partial": False,
        "description": "Donino Vpn",
    })
    validate_payment_url(cfg, data.get("payment_url"), data.get("token"))
    if data.get("amount") != str(amount_rial) or data.get("order_id", order_id) != order_id:
        raise TetraPayError("Payment creation does not match order")
    return data


def verify(cfg, token):
    if not _valid_token(token):
        raise TetraPayError("Invalid payment token")
    return _post(cfg, f"/payments/{token}/verify")


def webhook(cfg, raw, signature, event_id):
    if (len(raw) > MAX_RESPONSE or not isinstance(signature, str) or len(signature) > 96
            or not isinstance(event_id, str) or not EVENT_ID.fullmatch(event_id)):
        raise TetraPayError("Invalid webhook headers")
    signed = SIGNATURE.fullmatch(signature)
    if not signed or abs(int(time.time()) - int(signed[1])) > 300:
        raise TetraPayError("Invalid webhook timestamp")
    expected = hmac.new(cfg.webhook_secret.encode(), signed[1].encode() + b"." + raw, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, signed[2].lower()):
        raise TetraPayError("Invalid webhook signature")
    event = _json(raw)
    if (event.get("event_id") != event_id or event.get("event") != "payment.paid"
            or event.get("status") != "paid" or event.get("sandbox", False) is not (cfg.mode == "sandbox")):
        raise TetraPayError("Unexpected webhook event or mode")
    return event
