package com.pasarguard.vpn.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateRangeTest {
    @Test fun acceptsInclusiveByteRangesAtKnownOffsets() {
        val range = requireNotNull(readApkRange("bytes 1048576-2097151/3145728"))
        assertEquals(1048576L, range.length)
        assertEquals(1048576L, range.start)
        assertEquals(3145728L, range.total)
    }

    @Test fun rejectsAmbiguousAndOversizedResumeHeaders() {
        listOf(
            null, "bytes */200", "bytes 7-6/8", "bytes 0-5/5",
            "bytes 0-5/157286401", "bytes 0-5/9223372036854775808", "bytes 0-5/6, 8-9/10"
        ).forEach { assertNull(readApkRange(it)) }
    }
}
