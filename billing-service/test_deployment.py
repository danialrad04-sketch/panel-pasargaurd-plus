import hashlib
import io
import json
import runpy
import sqlite3
from pathlib import Path
from unittest.mock import Mock

import pytest


@pytest.mark.parametrize("fail", [False, "html", "asset"])
def test_deploy(tmp_path, fail):
    deploy = runpy.run_path(str(Path(__file__).with_name("deploy-renewal.py")))["deploy"]
    service = Path(__file__).parent.resolve()
    target = tmp_path / "live"
    target.mkdir()
    for name in ("compose.yml", "Dockerfile", "requirements.txt"):
        (target / name).write_bytes((service / name).read_bytes())
    (target / ".env").write_text("synthetic")
    env = dict.fromkeys(["BILLING_KEY", "SMS_WEBHOOK_SECRET", "ADMIN_PASSWORD", "PANEL_URL", "BILLING_PUBLIC_URL"], "test")
    info = {"Id": "cid", "Image": "old", "Mounts": [{"Destination": "/data", "Name": "billing-service_billing-data"}],
            "Config": {"Env": [k + "=test" for k in env], "Labels": {
                "com.docker.compose.project.working_dir": str(target),
                "com.docker.compose.project": "billing-service", "com.docker.compose.service": "billing"}}}

    def fetch(url, timeout):
        name = url.split("/")[-1].split("?")[0]
        if "?v=" in url:
            return io.BytesIO(b"stale" if fail == "asset" else (service / "web" / name).read_bytes())
        page = "panel-origin"
        for asset in ("store.css", "store.js", "checkout.gateway.js", "checkout.css", "checkout.js", "customer.css", "customer.js"):
            digest = hashlib.sha256((service / "web" / asset).read_bytes()).hexdigest()[:16]
            page += f" /{asset}?v={digest}"
        return io.BytesIO(b"missing" if fail == "html" else page.encode())

    deploy.__globals__.update(SERVICE=target, STATE=tmp_path, urlopen=fetch)

    def backup(container, directory):
        directory.mkdir()
        with sqlite3.connect(directory / "billing-test.sqlite3") as db:
            db.execute("CREATE TABLE orders (id TEXT)")

    switch = Mock()
    updater = {"output": Mock(side_effect=[json.dumps([info]), json.dumps({
        "services": {"billing": {"environment": env}}}), "cid"]),
        "run": Mock(), "check_health": Mock(), "backup_database": backup, "switch_image": switch}
    if fail:
        with pytest.raises(RuntimeError, match="Missing renewal|Renewal asset mismatch"):
            deploy(updater)
        assert switch.call_count == 2 and ":before-" in switch.call_args.args[1]
    else:
        deploy(updater)
        assert switch.call_count == 1 and ":renewal-" in switch.call_args.args[1]
