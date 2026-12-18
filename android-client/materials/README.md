# Crystal Core

The Ultra dial caches a single 448 px lens rendered from a sphere on a background thread. Compose projects the rings and animates the reflection on Android 13+ hardware canvases. Balanced uses a gradient lens with the same rings. Lite skips the runtime shader and simplifies the geometry. A low-RAM device always selects Lite. Auto enables Ultra with GLES 3, Android 13+ and a memory class of at least 256 MB.

Rebuild the material from the Android project directory using the official Filament 1.56.0 Linux matc executable. Keep the tool version in sync with the Android library.

```sh
matc -p mobile -a opengl -o app/src/main/assets/core.filamat materials/core.mat
```

## Device profiling

Use the same JDK 17, Gradle 8.10.2 and Xray AAR as the Android CI workflow. Use a dedicated test device, leave animator scale at 1x and disable battery saver. The benchmark build has its own package and a synthetic dial activity. It makes no tunnel or purchase request. The test module is only included with the profiling property.

```sh
gradle -PcrystalBenchmark :benchmark:connectedBenchmarkAndroidTest
```

Check FrameTimingMetric p50/p95/p99 and Perfetto traces for each tier. On a 60 Hz device target 16.7 ms per frame and p95 frame overrun at or below zero on Android 12+. Compare memory, battery and thermal readings against 2.0.8 on the same handset and network, both during handshakes and during a ten-minute idle connection. Check that the renderer exits after generating the lens. Verify cancellation, error, retry, background/resume, a disabled animator scale, Persian RTL, English LTR, and large text on a compact device. The debug preview uses an application ID suffix and can coexist with the installed stable app.
