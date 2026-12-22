"""App release manifests and HTTP range behavior using synthetic data."""

import hashlib
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from fastapi.testclient import TestClient

import main


class AppUpdateTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        self.payload = b"synthetic release fixture"
        self.checksum = hashlib.sha256(self.payload).hexdigest()
        self.origin = "https://billing.example.test"
        self.file = self.directory / "apk" / f"{self.checksum}.apk"
        self.file.parent.mkdir()
        self.file.write_bytes(self.payload)
        self.release = {
            "latest_version": "9.0.0",
            "latest_version_code": 900,
            "package_name": "com.pasarguard.vpn",
            "visible": True,
            "changelog": "",
            "assets": [{
                "abi": "arm64-v8a",
                "download_url": f"{self.origin}/downloads/{self.checksum}.apk",
                "sha256": self.checksum,
            }],
        }
        config = {"BILLING_DB": str(self.directory / "test.sqlite"), "BILLING_PUBLIC_URL": self.origin}
        settings = patch("main.setting", side_effect=config.__getitem__)
        settings.start()
        self.addCleanup(settings.stop)
        with main.transaction() as db:
            main.studio.initialize(db)
        release = patch("main.current_app_release", return_value=self.release)
        release.start()
        self.addCleanup(release.stop)
        self.client = TestClient(main.app, base_url=self.origin)
        self.addCleanup(self.client.close)

    def test_existing_uploaded_asset_exposes_size_for_progress(self):
        response = self.client.get("/v1/app/config", params={
            "platform": "android", "version_code": 899, "abi": "arm64-v8a", "package_name": "com.pasarguard.vpn",
        })
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.headers["cache-control"], "no-store")
        self.assertEqual(response.json()["size_bytes"], len(self.payload))
        self.assertEqual(response.json()["sha256"], self.checksum)
        update = self.client.get(response.json()["download_url"], headers={"Range": "bytes=3-9"})
        self.assertEqual(update.status_code, 206)
        self.assertEqual(update.headers["content-range"], f"bytes 3-9/{len(self.payload)}")
        self.assertEqual(update.content, self.payload[3:10])

    def test_nonmatching_package_and_nonnewer_version_do_not_offer_apk(self):
        query = {"platform": "android", "version_code": 900, "abi": "arm64-v8a", "package_name": "com.pasarguard.vpn"}
        self.assertEqual(self.client.get("/v1/app/config", params=query).status_code, 204)
        query.update(version_code=899, package_name="com.pasarguard.vpn.debug")
        self.assertEqual(self.client.get("/v1/app/config", params=query).status_code, 204)
