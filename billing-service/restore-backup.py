"""Verify an encrypted Studio snapshot, then write a NEW SQLite file offline."""

import argparse
import getpass
import os
from pathlib import Path
import sqlite3

from cryptography.fernet import Fernet


def recover(source: Path, destination: Path, key: str):
    payload = Fernet(key).decrypt(source.read_bytes())
    db = sqlite3.connect(":memory:")
    try:
        db.deserialize(payload)
        if db.execute("PRAGMA integrity_check").fetchall() != [("ok",)]:
            raise ValueError("Database integrity check failed")
        if db.execute("PRAGMA foreign_key_check").fetchone():
            raise ValueError("Foreign key integrity check failed")
        db.execute("SELECT id FROM orders LIMIT 1")
        # A restore must never resurrect authenticated sessions.
        db.execute("PRAGMA foreign_keys=ON")
        # A later cancellation may be absent from an old snapshot. Require fresh opt-in.
        for table in (
            "renewal_snapshot",
            "renewal_rules",
            "admin_identity",
            "admin_sessions",
            "support_devices",
            "service_push",
            "customer_sessions",
            "customer_email_codes",
            "customer_order_transfers",
        ):
            db.execute(f"DELETE FROM {table}")
        db.commit()
        snapshot = db.serialize()
    finally:
        db.close()
    with os.fdopen(os.open(destination, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "wb") as target:
        target.write(snapshot)
        target.flush()
        os.fsync(target.fileno())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("snapshot", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    recover(args.snapshot, args.output, getpass.getpass("Backup key: "))
    print("Verified copy created. Reconcile payments before connecting the restored database.")
