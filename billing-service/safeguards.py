"""Optional TOTP verification and encrypted daily snapshots."""

import base64
import os
import sqlite3
import tempfile
import time
from pathlib import Path

from cryptography.fernet import Fernet
from cryptography.hazmat.primitives.hashes import SHA1
from cryptography.hazmat.primitives.twofactor import InvalidToken
from cryptography.hazmat.primitives.twofactor.totp import TOTP


def verify(db, code, ms, user):
    key = os.getenv("ADMIN_TOTP_SECRET" if user == "admin" else "ANALYST_TOTP_SECRET", "").strip()
    if not key:
        return True
    try:
        secret = base64.b32decode(key.upper() + "=" * (-len(key) % 8))
        otp = TOTP(secret, 6, SHA1(), 30)
        step = ms // 30000
        otp.verify(code.encode("ascii"), step * 30)
    except (ValueError, InvalidToken, UnicodeError):
        return False
    db.execute("DELETE FROM otp_used WHERE step<?", ((step - 3) * 2,))
    return db.execute("INSERT OR IGNORE INTO otp_used VALUES (?)", (step * 2 + int(user != "admin"),)).rowcount == 1


def daily_backup(path, key):
    cipher = Fernet(key)
    folder = Path(path).parent / "encrypted-backups"
    folder.mkdir(exist_ok=True, mode=0o700)
    target = folder / time.strftime("billing-%Y-%m-%d.enc", time.gmtime())
    if target.exists():
        return
    db = sqlite3.connect(path)
    try:
        payload = cipher.encrypt(db.serialize())
    finally:
        db.close()
    with tempfile.NamedTemporaryFile(dir=folder, delete=False) as tmp:
        tmp.write(payload)
        tmp.flush()
        os.fsync(tmp.fileno())
    os.replace(tmp.name, target)
    for old in sorted(folder.glob("billing-????-??-??.enc"))[:-7]:
        old.unlink()
