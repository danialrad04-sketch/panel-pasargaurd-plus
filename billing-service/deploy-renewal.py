"""Install the renewal image on an existing billing-v1.0.0 host only."""
import fcntl
import hashlib
import json
import os
import runpy
import shutil
import sqlite3
import sys
import time
from pathlib import Path
from urllib.request import urlopen

HERE = Path(__file__).resolve().parent
SERVICE = Path("/opt/pasarguard-billing/releases/billing-v1.0.0/billing-service")
STATE = Path("/var/lib/pasarguard-billing-updater")
CONTAINER = "billing-service-billing-1"


def deploy(updater):
    output = updater["output"]
    run = updater["run"]
    switch = updater["switch_image"]
    info = json.loads(output("docker", "inspect", CONTAINER))[0]
    labels = info["Config"]["Labels"]
    if (labels.get("com.docker.compose.project.working_dir") != str(SERVICE)
            or labels.get("com.docker.compose.project") != "billing-service"
            or labels.get("com.docker.compose.service") != "billing"
            or (STATE / "deployment.json").exists()):
        sys.exit("Unexpected installation or unfinished update. No change made.")
    if not any(m["Destination"] == "/data" and m.get("Name") == "billing-service_billing-data"
               for m in info["Mounts"]):
        sys.exit("Unexpected database volume. No change made.")
    for name in ("compose.yml", "Dockerfile", "requirements.txt"):
        if (SERVICE / name).read_bytes() != (HERE / name).read_bytes():
            sys.exit(f"Installed {name} differs from billing-v1.0.0. No change made.")
    source = SERVICE / ".env"
    if source.is_symlink() or not source.is_file():
        sys.exit("Missing regular settings file. No change made.")
    live = dict(item.split("=", 1) for item in info["Config"]["Env"])
    configured = json.loads(output("docker", "compose", "-p", "billing-service", "-f",
                                   str(SERVICE / "compose.yml"), "config", "--format", "json"))
    env = configured["services"]["billing"]["environment"]
    if (any(env.get(k) != live.get(k) for k in env)
            or any(not env.get(k) for k in ("BILLING_KEY", "SMS_WEBHOOK_SECRET", "ADMIN_PASSWORD",
                                           "PANEL_URL", "BILLING_PUBLIC_URL"))):
        sys.exit("Saved settings do not match the live service. No change made.")
    updater["check_health"]()
    stamp = str(time.time_ns())
    backup = STATE / ("renewal-" + stamp)
    backup.mkdir(mode=0o700)
    shutil.copyfile(source, backup / ".env")
    previous = "pasarguard-billing-updates:before-" + stamp
    candidate = "pasarguard-billing-updates:renewal-" + stamp
    run("docker", "tag", info["Image"], previous)
    print("Backup:", backup, "Previous image:", previous, flush=True)
    run("docker", "build", "-t", candidate, "-f", "billing-service/Dockerfile", ".", cwd=HERE.parent)
    if output("docker", "inspect", "--format", "{{.Id}}", CONTAINER) != info["Id"]:
        sys.exit("Running container changed during build.")
    # Keep this backup separate from the updater's rotating snapshots.
    updater["backup_database"](CONTAINER, backup / "backups")
    snapshot = next((backup / "backups").glob("billing-*.sqlite3"))
    with sqlite3.connect(snapshot.as_uri() + "?mode=ro", uri=True) as db:
        if db.execute("PRAGMA quick_check").fetchone() != ("ok",):
            sys.exit("SQLite snapshot check failed.")
        db.execute("SELECT id FROM orders LIMIT 1")
    try:
        switch(SERVICE, candidate)
        base = "http://127.0.0.1:8087"
        for route in ("/", "/renew", "/subscription", "/customer"):
            with urlopen(base + route, timeout=8) as response:
                page = response.read(100000)
            if route == "/subscription" and b"panel-origin" not in page:
                raise RuntimeError("Missing renewal page: " + route)
            names = ("checkout.css", "customer.css", "checkout.gateway.js", "customer.js") if route == "/customer" else ("checkout.css", "checkout.gateway.js", "checkout.js")
            if route == "/":
                names = ("store.css", "store.js")
            for name in names:
                expected = (HERE / "web" / name).read_bytes()
                revision = hashlib.sha256(expected).hexdigest()[:16]
                path = f"/{name}?v={revision}"
                if path.encode() not in page:
                    raise RuntimeError("Missing renewal asset reference: " + path)
                with urlopen(base + path, timeout=8) as asset:
                    if asset.read(len(expected) + 1) != expected:
                        raise RuntimeError("Renewal asset mismatch: " + path)
        print("Verified checkout, subscription and customer assets")
    except BaseException:
        print("Restoring previous image", flush=True)
        switch(SERVICE, previous)
        raise
    print("Renewal backend healthy. Payment origin:", live["BILLING_PUBLIC_URL"])
    print("Expected subscription origin:", live.get("PANEL_PUBLIC_URL") or live["PANEL_URL"])


if __name__ == "__main__":
    if os.geteuid() != 0:
        sys.exit("Run as root")
    os.umask(0o077)
    with open("/run/lock/pasarguard-billing.lock", "a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        deploy(runpy.run_path(str(HERE / "update-panel.py")))
