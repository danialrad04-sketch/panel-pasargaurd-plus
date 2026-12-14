import importlib.util
import json
from unittest.mock import patch

import test_receipt_flow
from panel_updates import read_record, write_record

spec = importlib.util.spec_from_file_location("update_panel", __file__.replace("test_panel_updates.py", "update-panel.py"))
updater = importlib.util.module_from_spec(spec)
spec.loader.exec_module(updater)


def test_update_manager_access(tmp_path):
    import panel_updates

    fixture = test_receipt_flow.ReceiptFlowTest()
    fixture.setUp()
    try:
        (tmp_path / "requests").mkdir()
        path = "/admin/api/panel-updates"
        data = {"action": "install"}
        with patch.object(panel_updates, "UPDATE_DIR", tmp_path):
            assert fixture.client.get(path).status_code == 401
            assert fixture.client.post(path, headers={**fixture.admin, "Origin": "https://else.test"}, json=data).status_code == 403
            assert fixture.client.post(path, headers=fixture.admin, json={"action": "arbitrary"}).status_code == 422
            assert fixture.client.post(path, headers=fixture.admin, json=data).status_code == 202
            assert fixture.client.get(path, headers=fixture.admin).json()["pending"]
    finally:
        fixture.doCleanups()


def test_only_newest_stable_panel_release():
    tags = [
        {"tag_name": tag, "draft": False, "prerelease": prerelease}
        for tag, prerelease in [("android-v100.0.0", False), ("billing-v2.9.9", False),
                                ("billing-v2.10.0", False), ("billing-v3.0.0", True)]
    ]
    with patch.object(updater, "urlopen") as opener:
        opener.return_value.__enter__.return_value.read.return_value = json.dumps(tags).encode()
        assert updater.latest_release() == "billing-v2.10.0"


def test_failed_update_rolls_back_and_waits_for_manual_retry(tmp_path):
    requests = tmp_path / "requests"
    requests.mkdir()
    status, journal = tmp_path / "status.json", tmp_path / "deployment.json"
    write_record(requests / "automatic.json", {"enabled": True, "id": "a" * 32})

    def fail_install(service, tag):
        write_record(journal, {"rollback": "previous"})
        raise RuntimeError("unhealthy")

    with (patch.multiple(updater, ROOT=tmp_path, STATUS=status, JOURNAL=journal),
          patch.object(updater, "latest_release", return_value="billing-v1.2.3"),
          patch.object(updater, "install_release", side_effect=fail_install) as install,
          patch.object(updater, "switch_image") as switch):
        updater.maintain(tmp_path)
        assert not journal.exists()
        assert read_record(status)["phase"] == "rolled_back"
        switch.assert_called_once_with(tmp_path, "previous")
        write_record(requests / "check.json", {"id": "b" * 32})
        updater.maintain(tmp_path)
        assert install.call_count == 1
        write_record(requests / "install.json", {"id": "c" * 32})
        updater.maintain(tmp_path)
        assert install.call_count == 2
