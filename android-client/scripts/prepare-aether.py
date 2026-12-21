#!/usr/bin/env python3
"""Stage pinned Aether Android executables for an opt-in Donino development build."""
import argparse
import hashlib
import io
import struct
import tarfile
from pathlib import Path
from urllib.request import urlopen

VERSION = "2.5.4"
UPSTREAM = "https://github.com/patterniha/Aether"
ASSETS = {
    "arm64-v8a": ("arm64", 183, 2, "6e39bf29d07fe5da5424a0a3ce804a830989cc69badacb49c49b346dd1a7ee0a"),
    "armeabi-v7a": ("armv7", 40, 1, "d274b1e680fbbfbb7a6b1d56cd4ceb1cceae034bf0f8df43c822d6aac4de31aa"),
    "x86_64": ("x86_64", 62, 2, "4b1c2434d4acf1263ebf48728bd4bd638209d3a9b6b7448780f92d2d49928377"),
}
MAX_ARCHIVE_BYTES = 30_000_000


def stage(root, abi):
    asset, machine, elf_class, digest = ASSETS[abi]
    url = f"{UPSTREAM}/releases/download/v{VERSION}/aether-android-{asset}.tar.gz"
    with urlopen(url, timeout=30) as response:
        payload = response.read(MAX_ARCHIVE_BYTES + 1)
    if len(payload) > MAX_ARCHIVE_BYTES or hashlib.sha256(payload).hexdigest() != digest:
        raise ValueError(f"{abi}: Aether archive does not match the pinned digest")
    with tarfile.open(fileobj=io.BytesIO(payload), mode="r:gz") as archive:
        member = archive.getmember("aether")
        if not member.isfile() or not 1 <= member.size <= 64 * 1024 * 1024:
            raise ValueError(f"{abi}: invalid Aether executable")
        binary = archive.extractfile(member).read()
        if (len(binary) < 20 or binary[:6] != b"\x7fELF" + bytes([elf_class, 1])
                or struct.unpack_from("<HH", binary, 16) != (3, machine)):
            raise ValueError(f"{abi}: expected an Android PIE for this ABI")
        notices = root / "assets" / "aether" / abi
        notices.mkdir(parents=True, exist_ok=True)
        for notice in ("aether-LICENSE.txt", "THIRD-PARTY-NOTICES.txt"):
            entry = archive.getmember("LICENSES/" + notice)
            if not entry.isfile() or entry.size > 2_000_000:
                raise ValueError(f"{abi}: invalid {notice}")
            (notices / notice).write_bytes(archive.extractfile(entry).read())
        (notices / "source.txt").write_text(f"{UPSTREAM}/tree/v{VERSION}\n", encoding="utf-8")
    target = root / "jniLibs" / abi / "libdonino_aether.so"
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(".tmp")
    temporary.write_bytes(binary)
    temporary.replace(target)
    print(f"{abi}: {VERSION} · {len(binary):,} bytes")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, required=True, help="directory supplied as Gradle's pasarguardAetherBundle")
    parser.add_argument("--abi", choices=ASSETS, action="append", help="repeat to select architectures (default: all)")
    args = parser.parse_args()
    for abi in args.abi or ASSETS:
        stage(args.out, abi)


if __name__ == "__main__":
    main()
