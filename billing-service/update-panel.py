"""Host-side updater for stable PasarGuard Plus billing releases."""
import fcntl
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import Request, urlopen

from panel_updates import read_record, write_record

REPOSITORY = "danialrad04-sketch/panel-pasargaurd-plus"
ROOT = Path("/var/lib/pasarguard-billing-updater")
STATUS = ROOT / "status.json"
JOURNAL = ROOT / "deployment.json"
RELEASE = re.compile(r"billing-v(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})")


def run(*command, **kwargs):
    return subprocess.run(command, check=True, timeout=900, **kwargs)


def output(*command):
    return run(*command, stdout=subprocess.PIPE, text=True).stdout.strip()


def check_health():
    with urlopen("http://127.0.0.1:8087/healthz", timeout=5) as response:
        if json.load(response) != {"status": "ok"}:
            raise RuntimeError("Unexpected local health response")


def version(tag):
    match = RELEASE.fullmatch(tag)
    return tuple(map(int, match.groups())) if match else (0, 0, 0)


def latest_release():
    request = Request(f"https://api.github.com/repos/{REPOSITORY}/releases?per_page=100",
                      headers={"Accept": "application/vnd.github+json", "User-Agent": "PasarGuard-Billing-Updater"})
    with urlopen(request, timeout=15) as response:
        releases = json.loads(response.read(4 * 1024 * 1024))
    tags = [item["tag_name"] for item in releases
            if not item["draft"] and not item["prerelease"] and RELEASE.fullmatch(item["tag_name"])]
    return max(tags, key=version, default="")


def switch_image(service, image):
    # Use the installed Compose file and .env so the SQLite volume and TLS proxy stay in place.
    with TemporaryDirectory(dir=ROOT) as temp:
        override = Path(temp) / "image.yml"
        override.write_text(json.dumps({"services": {"billing": {"image": image}}}))
        run("docker", "compose", "-p", "billing-service", "-f", str(service / "compose.yml"),
            "-f", str(override), "up", "-d", "--no-build", "--no-deps", "--wait",
            "--wait-timeout", "90", "billing", cwd=service)
    check_health()


def backup_database(container, directory=None):
    directory = directory or ROOT / "backups"
    directory.mkdir(mode=0o700, exist_ok=True)
    backup = directory / f"billing-{time.time_ns()}.sqlite3"
    script = """
import os, shutil, sqlite3, sys, tempfile
with tempfile.TemporaryDirectory() as work:
    snapshot = work + '/snapshot.sqlite3'
    with sqlite3.connect(os.environ.get('BILLING_DB', '/data/billing.sqlite3')) as source:
        with sqlite3.connect(snapshot) as destination:
            source.backup(destination)
    with open(snapshot, 'rb') as saved:
        shutil.copyfileobj(saved, sys.stdout.buffer)
"""
    try:
        with backup.open("xb") as target:
            run("docker", "exec", container, "python", "-c", script, stdout=target)
            target.flush()
            os.fsync(target.fileno())
        if not backup.stat().st_size:
            raise RuntimeError("Empty SQLite backup")
    except Exception:
        backup.unlink(missing_ok=True)
        raise
    for old in sorted(directory.glob("billing-*.sqlite3"))[:-5]:
        old.unlink()


def install_release(service, tag):
    container = output("docker", "ps", "--filter", "label=com.docker.compose.project=billing-service",
                       "--filter", "label=com.docker.compose.service=billing", "--format", "{{.ID}}")
    if not container or "\n" in container:
        raise RuntimeError("Could not identify the running billing container")
    check_health()
    previous = output("docker", "inspect", "--format", "{{.Image}}", container)
    rollback = "pasarguard-billing-updates:rollback"
    run("docker", "tag", previous, rollback)
    candidate = f"pasarguard-billing-updates:{tag}"
    with TemporaryDirectory(dir=ROOT) as temp:
        checkout = Path(temp) / "source"
        checkout.mkdir()
        run("git", "init", "-q", cwd=checkout)
        run("git", "fetch", "--depth=1", "--no-tags",
            f"https://github.com/{REPOSITORY}.git", f"refs/tags/{tag}", cwd=checkout)
        run("git", "-c", "core.hooksPath=/dev/null", "checkout", "--detach", "FETCH_HEAD", cwd=checkout)
        commit = run(
            "git", "rev-parse", "HEAD", cwd=checkout, stdout=subprocess.PIPE, text=True).stdout.strip()
        run("docker", "build", "--label", f"org.opencontainers.image.version={tag}",
            "--label", f"org.opencontainers.image.revision={commit}",
            "-t", candidate, "-f", "billing-service/Dockerfile", ".", cwd=checkout)
    backup_database(container)
    write_record(JOURNAL, {"rollback": rollback})
    switch_image(service, candidate)


def request(name):
    value = read_record(ROOT / "requests" / f"{name}.json").get("id")
    return value if isinstance(value, str) and re.fullmatch(r"[a-f0-9]{32}", value) else ""


def maintain(service):
    status = read_record(STATUS)
    status["heartbeat"] = int(time.time())
    if JOURNAL.exists() and status.get("phase") == "installed":
        JOURNAL.unlink()
    if JOURNAL.exists():
        switch_image(service, read_record(JOURNAL)["rollback"])
        status.update(phase="rolled_back", failed=status.get("available"))
        write_record(STATUS, status, 0o644)
        JOURNAL.unlink()
    auto = read_record(ROOT / "requests" / "automatic.json")
    auto_id = auto.get("id")
    changed = (isinstance(auto_id, str) and re.fullmatch(r"[a-f0-9]{32}", auto_id)
               and isinstance(auto.get("enabled"), bool) and auto_id != status.get("automatic_id"))
    if changed:
        status.update(automatic=auto["enabled"], automatic_id=auto_id)
    check, install = request("check"), request("install")
    should_install = bool(install and install != status.get("install_id"))
    should_check = bool(check and check != status.get("check_id"))
    if should_install or should_check or (changed and auto["enabled"]) or time.time() - status.get("checked_at", 0) >= 1800:
        status.update(check_id=check, install_id=install, checked_at=int(time.time()))
        try:
            available = latest_release()
            if available != status.get("failed") or status.get("phase") not in {"rolled_back", "install_failed"}:
                status["phase"] = "idle"
            status["available"] = available
        except Exception as error:
            print(f"GitHub check failed: {error}", file=sys.stderr)
            status["phase"] = "check_failed"
            write_record(STATUS, status, 0o644)
            return
        target = status["available"]
        is_newer = target and version(target) > version(status.get("installed", ""))
        if is_newer and (should_install or (status.get("automatic") and target != status.get("failed"))):
            status["phase"] = "installing"
            write_record(STATUS, status, 0o644)
            try:
                install_release(service, target)
            except Exception as error:
                print(f"Billing upgrade failed: {error}", file=sys.stderr)
                status.update(phase="install_failed", failed=target)
                if JOURNAL.exists():
                    switch_image(service, read_record(JOURNAL)["rollback"])
                    status["phase"] = "rolled_back"
                    write_record(STATUS, status, 0o644)
                    JOURNAL.unlink()
            else:
                status.update(phase="installed", installed=target, failed="")
                write_record(STATUS, status, 0o644)
                JOURNAL.unlink()
    write_record(STATUS, status, 0o644)


if __name__ == "__main__":
    os.umask(0o077)
    with open("/run/lock/pasarguard-billing.lock", "a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            sys.exit(0)
        maintain(Path((ROOT / "service-path").read_text()).resolve())
