package com.pasarguard.benchmark

import android.content.Intent
import android.os.SystemClock
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrystalBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Test fun ultra() = trace("ULTRA")
    @Test fun balanced() = trace("BALANCED")
    @Test fun lite() = trace("LITE")

    private fun trace(quality: String) {
        val target = "com.pasarguard.vpn.benchmark"
        benchmark.measureRepeated(
            packageName = target, metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Full(), iterations = 5,
            setupBlock = { pressHome() }
        ) {
            startActivityAndWait(Intent().setClassName(target, "com.pasarguard.vpn.CrystalBenchmarkActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("quality", quality))
            SystemClock.sleep(5000)
        }
    }
}
