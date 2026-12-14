package com.snowgemm.openmini.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Zero-recompilation AGSL Liquid Glass shader:
 * Compiled once per Composable via `remember`, updating only GPU float uniforms in `drawBehind`.
 * Renders SDF bevel optics, refractive lens sheen, specular top highlight, and prismatic RGB rim.
 */
private const val LIQUID_GLASS_AGSL = """
uniform float2 iResolution;
uniform float2 iFocus;
uniform float iRefraction;
uniform float iDispersion;
uniform float iTintAlpha;
uniform float iRimGlow;
uniform float4 iTintColor;
uniform float4 iAccentColor;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 size = max(iResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / size;
    float2 centered = fragCoord - 0.5 * size;
    float radius = min(size.x, size.y) * 0.48;
    float d = sdRoundedBox(centered, 0.5 * size - float2(1.5), radius);

    float edgeDist = clamp(-d / max(radius, 1.0), 0.0, 1.0);
    float rim = 1.0 - smoothstep(0.0, 0.34, edgeDist);
    float crispRim = 1.0 - smoothstep(0.0, 0.08, edgeDist);

    // Optical refraction gradient centered on interactive focus point
    float2 focusDelta = (uv - iFocus);
    float focusDist = length(focusDelta * float2(size.x / size.y, 1.0));
    float lensHighlight = exp(-focusDist * focusDist * (2.8 - iRefraction * 1.25));

    // Prismatic chromatic dispersion along curved pill edge (cyan-blue vs warm gold)
    float angle = atan(centered.y, centered.x);
    float coolWave = 0.5 + 0.5 * cos(angle + 0.8 + iFocus.x * 2.4);
    float warmWave = 0.5 + 0.5 * cos(angle - 2.3 - iFocus.x * 2.4);

    float3 coolColor = mix(float3(0.32, 0.74, 1.0), iAccentColor.rgb, 0.45);
    float3 warmColor = float3(1.0, 0.78, 0.44);
    float3 chromaticRim = (coolColor * coolWave + warmColor * warmWave)
        * iDispersion
        * (rim * 0.65 + crispRim * 0.95);

    // Specular top reflection + subtle bottom caustic bounce
    float topSpec = (1.0 - smoothstep(0.0, 0.62, uv.y)) * (0.14 + 0.24 * iRefraction);
    float bottomBounce = smoothstep(0.42, 1.0, uv.y) * 0.12 * iRimGlow;

    float3 color = iTintColor.rgb
        + float3(topSpec + bottomBounce)
        + iAccentColor.rgb * (lensHighlight * (0.12 + 0.28 * iRefraction))
        + chromaticRim * iRimGlow;

    float alpha = clamp(
        iTintAlpha + rim * 0.24 * iRimGlow + crispRim * 0.36 + lensHighlight * 0.11,
        0.08,
        0.92
    );
    return half4(color, alpha);
}
"""

@Composable
fun Modifier.liquidGlassSurface(
    config: LiquidGlassConfig,
    shape: Shape = RoundedCornerShape(28.dp),
    focusX: Float = 0.5f,
    focusY: Float = 0.5f,
    borderWidth: Dp = 1.dp
): Modifier {
    val isLight = config.surfaceStyle == AppSurfaceStyle.LIGHT
    val accent = Color(config.accentHex)

    return when (config.effectiveMode) {
        LiquidGlassMode.AGSL_LIQUID -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Compiled ONCE and reused across all frames (120fps-safe)
                val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
                val shaderBrush = remember(shader) { ShaderBrush(shader) }
                val tint = if (isLight) Color(0xFFEFF4FF) else Color(0xFF151C2F)
                val borderBrush = remember(accent, config.chromaticAberration, config.rimGlow, isLight) {
                    val warm = Color(0xFFFFC773).copy(alpha = 0.55f * config.chromaticAberration * config.rimGlow)
                    val cool = accent.copy(alpha = 0.72f * config.rimGlow)
                    val neutral = (if (isLight) Color.White else Color(0xFFDCEBFF)).copy(alpha = 0.28f * config.rimGlow)
                    Brush.linearGradient(listOf(cool, neutral, warm, cool))
                }

                this
                    .clip(shape)
                    .drawBehind {
                        shader.setFloatUniform("iResolution", size.width, size.height)
                        shader.setFloatUniform("iFocus", focusX.coerceIn(0f, 1f), focusY.coerceIn(0f, 1f))
                        shader.setFloatUniform("iRefraction", config.refraction.coerceIn(0f, 1f))
                        shader.setFloatUniform("iDispersion", config.chromaticAberration.coerceIn(0f, 1f))
                        shader.setFloatUniform("iTintAlpha", config.tintAlpha.coerceIn(0.06f, 0.75f))
                        shader.setFloatUniform("iRimGlow", config.rimGlow.coerceIn(0f, 1f))
                        shader.setFloatUniform("iTintColor", tint.red, tint.green, tint.blue, 1f)
                        shader.setFloatUniform("iAccentColor", accent.red, accent.green, accent.blue, 1f)
                        drawRect(brush = shaderBrush)
                    }
                    .border(borderWidth, borderBrush, shape)
            } else {
                frostedFallback(config, shape, borderWidth, isLight, accent)
            }
        }

        LiquidGlassMode.FROSTED_FALLBACK -> frostedFallback(config, shape, borderWidth, isLight, accent)

        LiquidGlassMode.OFF -> {
            val solid = when (config.surfaceStyle) {
                AppSurfaceStyle.LIGHT -> Color(0xFFF3F5FA)
                AppSurfaceStyle.AMOLED -> Color(0xFF10131A)
                AppSurfaceStyle.MIDNIGHT -> Color(0xFF171E30)
            }
            val border = if (isLight) Color(0x22000000) else Color(0x26FFFFFF)
            this
                .clip(shape)
                .background(solid)
                .border(borderWidth, border, shape)
        }
    }
}

private fun Modifier.frostedFallback(
    config: LiquidGlassConfig,
    shape: Shape,
    borderWidth: Dp,
    isLight: Boolean,
    accent: Color
): Modifier {
    val bg = if (isLight) {
        Color(0xFFF7FAFF).copy(alpha = (config.tintAlpha + 0.52f).coerceIn(0.45f, 0.92f))
    } else {
        Color(0xFF161D31).copy(alpha = (config.tintAlpha + 0.52f).coerceIn(0.45f, 0.90f))
    }
    val borderBrush = Brush.linearGradient(
        listOf(
            accent.copy(alpha = 0.45f * config.rimGlow),
            Color.White.copy(alpha = 0.16f * config.rimGlow),
            Color(0xFFFFC773).copy(alpha = 0.30f * config.chromaticAberration * config.rimGlow)
        )
    )
    return this
        .clip(shape)
        .background(bg)
        .border(borderWidth, borderBrush, shape)
}
