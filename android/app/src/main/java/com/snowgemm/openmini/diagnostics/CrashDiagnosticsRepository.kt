package com.snowgemm.openmini.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject

class CrashDiagnosticsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun isAutoUploadEnabled(): Boolean = preferences.getBoolean(KEY_AUTO_UPLOAD, false)

    fun setAutoUploadEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AUTO_UPLOAD, enabled).commit()
    }

    fun pendingReports(): List<CrashReport> = synchronized(processLock) {
        readPendingReports()
    }

    fun removePending(report: CrashReport) = synchronized(processLock) {
        val retained = readPendingReports().filterNot {
            it.occurredAt == report.occurredAt && it.reason == report.reason
        }
        writePendingReports(retained)
    }

    fun collectPreviousExits(): Int {
        if (!CrashReportPolicy.isSupported(Build.VERSION.SDK_INT)) return 0
        return collectApi30Exits()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun collectApi30Exits(): Int = synchronized(processLock) {
        val activityManager = appContext.getSystemService(ActivityManager::class.java) ?: return@synchronized 0
        val exits = runCatching {
            activityManager.getHistoricalProcessExitReasons(appContext.packageName, 0, MAX_EXIT_HISTORY)
        }.getOrDefault(emptyList())
        val seenKeys = readSeenKeys()
        val reports = readPendingReports()
        var collected = 0

        for (exit in exits) {
            val processName = exit.processName ?: continue
            if (processName != appContext.packageName &&
                !processName.startsWith("${appContext.packageName}:")) continue

            val reason = CrashReportPolicy.reasonForExit(exit.reason) ?: continue
            val identity = "${exit.timestamp}:${reason.wireValue}:$processName"
            if (!seenKeys.add(identity)) continue

            val report = createReport(exit, reason)
            if (reports.none { it.occurredAt == report.occurredAt && it.reason == report.reason }) {
                reports.add(report)
                collected++
            }
            while (reports.size > MAX_PENDING_REPORTS) reports.removeAt(0)
        }

        writeSeenKeys(seenKeys)
        writePendingReports(reports)
        collected
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun createReport(exit: ApplicationExitInfo, reason: CrashReason): CrashReport {
        val packageInfo = runCatching {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        }.getOrNull()
        val versionCode = packageInfo?.let(::readVersionCode) ?: 1L
        val rawVersion = packageInfo?.versionName.orEmpty()
        val safeVersion = rawVersion
            .replace(Regex("[^A-Za-z0-9.+_-]"), "-")
            .take(MAX_VERSION_LENGTH)
            .ifBlank { "unknown" }
        val safeAbi = Build.SUPPORTED_ABIS.firstOrNull { it in ALLOWED_ABIS } ?: "unknown"
        val traceAvailable = runCatching {
            exit.traceInputStream?.use { true } ?: false
        }.getOrDefault(false)

        return CrashReport(
            appVersion = safeVersion,
            versionCode = versionCode.coerceAtLeast(1L),
            androidApi = Build.VERSION.SDK_INT,
            abi = safeAbi,
            reason = reason,
            occurredAt = exit.timestamp,
            traceAvailable = traceAvailable
        )
    }

    private fun readVersionCode(packageInfo: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

    private fun readPendingReports(): MutableList<CrashReport> {
        val array = runCatching {
            JSONArray(preferences.getString(KEY_PENDING, "[]"))
        }.getOrDefault(JSONArray())
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val reason = CrashReason.entries.firstOrNull {
                    it.wireValue == item.optString("reason")
                } ?: continue
                val version = item.optString("appVersion")
                val versionCode = item.optLong("versionCode", -1)
                val androidApi = item.optInt("androidApi", -1)
                val abi = item.optString("abi")
                val timestamp = item.optLong("occurredAt", -1)
                if (version.isBlank() || version.length > MAX_VERSION_LENGTH ||
                    versionCode < 1 || androidApi < 30 || abi !in ALLOWED_ABIS || timestamp < 1) continue
                add(
                    CrashReport(
                        appVersion = version,
                        versionCode = versionCode,
                        androidApi = androidApi,
                        abi = abi,
                        reason = reason,
                        occurredAt = timestamp,
                        traceAvailable = item.optBoolean("traceAvailable", false)
                    )
                )
            }
        }.toMutableList()
    }

    private fun writePendingReports(reports: List<CrashReport>) {
        val array = JSONArray()
        reports.takeLast(MAX_PENDING_REPORTS).forEach { report ->
            array.put(
                JSONObject()
                    .put("appVersion", report.appVersion)
                    .put("versionCode", report.versionCode)
                    .put("androidApi", report.androidApi)
                    .put("abi", report.abi)
                    .put("reason", report.reason.wireValue)
                    .put("occurredAt", report.occurredAt)
                    .put("traceAvailable", report.traceAvailable)
            )
        }
        preferences.edit().putString(KEY_PENDING, array.toString()).commit()
    }

    private fun readSeenKeys(): LinkedHashSet<String> {
        val array = runCatching {
            JSONArray(preferences.getString(KEY_SEEN_EXITS, "[]"))
        }.getOrDefault(JSONArray())
        return LinkedHashSet<String>().apply {
            for (index in 0 until array.length()) {
                array.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }

    private fun writeSeenKeys(keys: Set<String>) {
        val array = JSONArray()
        keys.toList().takeLast(MAX_SEEN_EXIT_KEYS).forEach(array::put)
        preferences.edit().putString(KEY_SEEN_EXITS, array.toString()).commit()
    }

    private companion object {
        const val PREFERENCES = "openmini_crash_diagnostics"
        const val KEY_AUTO_UPLOAD = "auto_upload_enabled"
        const val KEY_PENDING = "pending_reports"
        const val KEY_SEEN_EXITS = "seen_exit_keys"
        const val MAX_EXIT_HISTORY = 20
        const val MAX_PENDING_REPORTS = 10
        const val MAX_SEEN_EXIT_KEYS = 100
        const val MAX_VERSION_LENGTH = 64
        val ALLOWED_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64", "riscv64", "unknown")
        val processLock = Any()
    }
}
