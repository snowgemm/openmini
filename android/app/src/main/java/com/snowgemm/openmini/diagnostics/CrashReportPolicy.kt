package com.snowgemm.openmini.diagnostics

import android.app.ApplicationExitInfo
import android.os.Build
import java.security.MessageDigest

object CrashReportPolicy {
    fun isSupported(apiLevel: Int): Boolean = apiLevel >= Build.VERSION_CODES.R

    fun reasonForExit(reason: Int): CrashReason? = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> CrashReason.JAVA_CRASH
        ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashReason.NATIVE_CRASH
        ApplicationExitInfo.REASON_ANR -> CrashReason.ANR
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> CrashReason.INITIALIZATION_FAILURE
        else -> null
    }

    fun fingerprint(report: CrashReport): String {
        val identity = listOf(
            report.appVersion,
            report.versionCode,
            report.androidApi,
            report.abi,
            report.reason.wireValue
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }
}
