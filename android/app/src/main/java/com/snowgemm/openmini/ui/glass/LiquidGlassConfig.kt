package com.snowgemm.openmini.ui.glass

import android.os.Build

enum class LiquidGlassMode(val label: String) {
    AGSL_LIQUID("Liquid Glass (AGSL)"),
    FROSTED_FALLBACK("Kính mờ nhẹ"),
    OFF("Tắt kính")
}

enum class AppSurfaceStyle(val label: String) {
    MIDNIGHT("Midnight"),
    AMOLED("AMOLED Đen"),
    LIGHT("Sáng")
}

data class LiquidGlassConfig(
    val mode: LiquidGlassMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidGlassMode.AGSL_LIQUID
    } else {
        LiquidGlassMode.FROSTED_FALLBACK
    },
    val blurRadiusDp: Float = 18f,
    val refraction: Float = 0.42f,
    val chromaticAberration: Float = 0.72f,
    val tintAlpha: Float = 0.24f,
    val rimGlow: Float = 0.88f,
    val accentHex: Long = 0xFF60A5FA,
    val surfaceStyle: AppSurfaceStyle = AppSurfaceStyle.MIDNIGHT
) {
    val agslSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val effectiveMode: LiquidGlassMode
        get() = if (mode == LiquidGlassMode.AGSL_LIQUID && !agslSupported) {
            LiquidGlassMode.FROSTED_FALLBACK
        } else {
            mode
        }
}
