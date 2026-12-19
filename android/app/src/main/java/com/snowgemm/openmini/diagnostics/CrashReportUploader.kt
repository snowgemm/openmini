package com.snowgemm.openmini.diagnostics

import com.snowgemm.openmini.BuildConfig
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class CrashReportUploader(private val repository: CrashDiagnosticsRepository) {
    fun uploadPending(): Int {
        if (!repository.isAutoUploadEnabled()) return 0
        val endpoint = runCatching { URL(BuildConfig.CRASH_REPORT_ENDPOINT) }.getOrNull() ?: return 0
        if (endpoint.protocol != "https") return 0

        var uploaded = 0
        for (report in repository.pendingReports()) {
            val connection = runCatching { endpoint.openConnection() as? HttpsURLConnection }
                .getOrNull() ?: return uploaded
            try {
                val payload = JSONObject()
                    .put("schemaVersion", 1)
                    .put("appVersion", report.appVersion)
                    .put("versionCode", report.versionCode)
                    .put("androidApi", report.androidApi)
                    .put("abi", report.abi)
                    .put("reason", report.reason.wireValue)
                    .put("occurredAt", report.occurredAt)
                    .put("traceAvailable", report.traceAvailable)
                    .toString()
                    .toByteArray(Charsets.UTF_8)

                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json")
                connection.setFixedLengthStreamingMode(payload.size)
                connection.outputStream.use { it.write(payload) }

                if (connection.responseCode !in 200..299) return uploaded
                repository.removePending(report)
                uploaded++
            } catch (_: Exception) {
                return uploaded
            } finally {
                connection.disconnect()
            }
        }
        return uploaded
    }

    private companion object {
        const val TIMEOUT_MS = 8_000
    }
}
