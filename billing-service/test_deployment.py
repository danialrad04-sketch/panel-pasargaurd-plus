import io
import json
import runpy
import sqlite3
from pathlib import Path
from unittest.mock import Mock

import pytest


@pytest.mark.parametrize("fail", [False, True])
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
    deploy.__globals__.update(SERVICE=target, STATE=tmp_path, urlopen=lambda *a, **kw: io.BytesIO(
        b"missing" if fail else b"panel-origin /customer.js"))

    def backup(container, directory):
        directory.mkdir()
        with sqlite3.connect(directory / "billing-test.sqlite3") as db:
            db.execute("CREATE TABLE orders (id TEXT)")

    switch = Mock()
    updater = {"output": Mock(side_effect=[json.dumps([info]), json.dumps({
        "services": {"billing": {"environment": env}}}), "cid"]),
        "run": Mock(), "check_health": Mock(), "backup_database": backup, "switch_image": switch}
    if fail:
        with pytest.raises(RuntimeError, match="Missing renewal"):
            deploy(updater)
        assert switch.call_count == 2 and ":before-" in switch.call_args.args[1]
    else:
        deploy(updater)
        assert switch.call_count == 1 and ":renewal-" in switch.call_args.args[1]
