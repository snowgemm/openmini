package com.snowgemm.openmini.diagnostics

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportPolicyTest {
    @Test
    fun mapsOnlyReportableProcessExitReasons() {
        assertEquals(CrashReason.JAVA_CRASH, CrashReportPolicy.reasonForExit(ApplicationExitInfo.REASON_CRASH))
        assertEquals(CrashReason.NATIVE_CRASH, CrashReportPolicy.reasonForExit(ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertEquals(CrashReason.ANR, CrashReportPolicy.reasonForExit(ApplicationExitInfo.REASON_ANR))
        assertEquals(
            CrashReason.INITIALIZATION_FAILURE,
            CrashReportPolicy.reasonForExit(ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
        )
    }

    @Test
    fun ignoresNormalAndUnknownExitReasons() {
        assertNull(CrashReportPolicy.reasonForExit(ApplicationExitInfo.REASON_EXIT_SELF))
        assertNull(CrashReportPolicy.reasonForExit(Int.MAX_VALUE))
    }

    @Test
    fun requiresAndroidApi30ForHistoricalExitInformation() {
        assertEquals(false, CrashReportPolicy.isSupported(29))
        assertTrue(CrashReportPolicy.isSupported(30))
    }

    @Test
    fun fingerprintGroupsSameBuildAndFailureAcrossOccurrences() {
        val first = sampleReport(occurredAt = 1000L, traceAvailable = false)
        val second = sampleReport(occurredAt = 2000L, traceAvailable = true)
        assertEquals(CrashReportPolicy.fingerprint(first), CrashReportPolicy.fingerprint(second))
        assertNotEquals(
            CrashReportPolicy.fingerprint(first),
            CrashReportPolicy.fingerprint(first.copy(appVersion = "0.2.1"))
        )
    }

    private fun sampleReport(occurredAt: Long, traceAvailable: Boolean) = CrashReport(
        appVersion = "0.2.0",
        versionCode = 2L,
        androidApi = 33,
        abi = "arm64-v8a",
        reason = CrashReason.NATIVE_CRASH,
        occurredAt = occurredAt,
        traceAvailable = traceAvailable
    )
}
