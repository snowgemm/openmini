package com.snowgemm.openmini.diagnostics

enum class CrashReason(val wireValue: String) {
    JAVA_CRASH("java_crash"),
    NATIVE_CRASH("native_crash"),
    ANR("anr"),
    INITIALIZATION_FAILURE("initialization_failure")
}

data class CrashReport(
    val appVersion: String,
    val versionCode: Long,
    val androidApi: Int,
    val abi: String,
    val reason: CrashReason,
    val occurredAt: Long,
    val traceAvailable: Boolean
)
