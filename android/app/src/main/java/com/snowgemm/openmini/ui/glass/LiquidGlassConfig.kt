package com.snowgemm.openmini.ui.glass

import android.os.Build

enum class LiquidGlassMode(val label: String) {
    AGSL_LIQUID("AGSL Optical"),
    FROSTED_FALLBACK("Kính mờ"),
    OFF("Tắt kính")
}

enum class AppSurfaceStyle(val label: String) {
    MIDNIGHT("Obsidian"),
    AMOLED("AMOLED"),
    LIGHT("Pure Light"),
    CATPPUCCIN("Catppuccin"),
    NORD("Nord Frost"),
    CYBER("Cyber Neon"),
    PAPER("Warm Paper");

    val isLight: Boolean
        get() = this == LIGHT || this == PAPER
}

data class LiquidGlassConfig(
    val mode: LiquidGlassMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidGlassMode.AGSL_LIQUID
    } else {
        LiquidGlassMode.FROSTED_FALLBACK
    },
    val blurRadiusDp: Float = 18f,
    val refraction: Float = 0.32f,
    val chromaticAberration: Float = 0.34f,
    val tintAlpha: Float = 0.50f,
    val rimGlow: Float = 0.42f,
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
