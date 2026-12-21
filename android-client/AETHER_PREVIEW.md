# Aether Android preview

The optional debug build stages Aether 2.5.4 from the PattNG maintainer's [release](https://github.com/patterniha/Aether/releases/tag/v2.5.4). The preparation script verifies the pinned archive digest, checks the executable architecture, and includes the upstream notices. No auxiliary tunnel executables are staged.

```bash
bundle="$(mktemp -d)"
python3 scripts/prepare-aether.py --out "$bundle"
./gradlew -PpasarguardAetherBundle="$bundle" :app:assembleDebug
```

Open **Settings → Network → Aether preview** on Android 10 or later. **Check Aether** runs the bundled executable with the fixed `--version` argument and a four-second deadline. There is no identity registration or tunnel setup in this preview. A regular debug or release build omits the native executable and the preview settings.

Before offering Aether as a connection option, verify the executable on real Android devices and implement VPN-scoped traffic forwarding and process teardown. The connection must remain disconnected or report failure when the native process or forwarding is unavailable.
