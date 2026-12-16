package com.snowgemm.openmini.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snowgemm.openmini.core.ThinkingLevel
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.LiquidGlassMode
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel
import kotlin.math.roundToInt

private val QUICK_MODELS = listOf(
    "gemini-3.8-flash",
    "gemini-3.1-pro",
    "gemini-3.5-flash-lite"
)

private data class ProviderOption(val label: String, val baseUrl: String, val model: String)

private val PROVIDERS = listOf(
    ProviderOption("Gemini", "https://generativelanguage.googleapis.com", "gemini-3.8-flash"),
    ProviderOption("OpenRouter", "https://openrouter.ai/api/v1", "openrouter/auto"),
    ProviderOption("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
    ProviderOption("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    ProviderOption("Together", "https://api.together.ai/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo")
)

private val ACCENT_SWATCHES = listOf(
    0xFF60A5FA, // Sky Blue
    0xFF34D399, // Emerald
    0xFFA78BFA, // Violet
    0xFFF472B6, // Pink
    0xFFFBBF24, // Amber
    0xFF22D3EE  // Cyan
)

@Composable
fun SettingsScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val g = state.generation
    val glass = state.glass
    var jsonPreview by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = bottomBarInset + 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Cài đặt OpenMini",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp)
        )

        // 1. Gemini API & Model
        SettingsCard(title = "Nhà cung cấp AI", glass = glass) {
            Text(
                text = "Chọn dịch vụ. API key được lưu riêng và mã hóa trên thiết bị.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PROVIDERS.forEach { provider ->
                    FilterChip(
                        selected = g.baseUrl == provider.baseUrl,
                        onClick = { viewModel.selectProvider(provider.baseUrl, provider.model) },
                        label = { Text(provider.label) }
                    )
                }
            }
            OutlinedTextField(
                value = g.apiKey,
                onValueChange = { key -> viewModel.updateGeneration { it.copy(apiKey = key) } },
                label = { Text("API Key") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = g.model,
                onValueChange = { m -> viewModel.updateGeneration { it.copy(model = m) } },
                label = { Text("Model ID (có thể nhập tùy chỉnh)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            if (g.baseUrl.contains("generativelanguage.googleapis.com")) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUICK_MODELS.forEach { m ->
                        FilterChip(
                            selected = g.model == m,
                            onClick = { viewModel.updateGeneration { it.copy(model = m) } },
                            label = { Text(m) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = g.baseUrl,
                onValueChange = { url -> viewModel.updateGeneration { it.copy(baseUrl = url) } },
                label = { Text("API Base URL (HTTPS)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Dùng HTTPS. API key chỉ được gửi tới endpoint bạn chọn. Các provider OpenAI-compatible dùng chung giao thức Chat Completions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2. Thinking Studio
        SettingsCard(title = "Tùy biến Thinking (Suy luận)", glass = glass) {
            if (g.baseUrl.contains("generativelanguage.googleapis.com")) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThinkingMode.entries
                        .filterNot { mode ->
                            !g.model.startsWith("gemini-2.5") &&
                                (mode == ThinkingMode.BUDGET || mode == ThinkingMode.OFF)
                        }
                        .forEach { mode ->
                        val label = when (mode) {
                            ThinkingMode.DYNAMIC -> "Tự động"
                            ThinkingMode.LEVEL -> "Level (Gemini 3+)"
                            ThinkingMode.BUDGET -> "Budget (2.5 legacy)"
                            ThinkingMode.OFF -> "Tắt"
                        }
                        FilterChip(
                            selected = g.thinkingMode == mode,
                            onClick = { viewModel.updateGeneration { it.copy(thinkingMode = mode) } },
                            label = { Text(label) }
                        )
                    }
                }
    
                if (g.thinkingMode == ThinkingMode.LEVEL) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThinkingLevel.entries.forEach { lvl ->
                            FilterChip(
                                selected = g.thinkingLevel == lvl,
                                onClick = { viewModel.updateGeneration { it.copy(thinkingLevel = lvl) } },
                                label = { Text(lvl.name) }
                            )
                        }
                    }
                }
    
                if (g.thinkingMode == ThinkingMode.BUDGET) {
                    Spacer(Modifier.height(8.dp))
                    Text("Thinking Budget: ${g.thinkingBudget} tokens", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = g.thinkingBudget.toFloat(),
                        onValueChange = { v ->
                            viewModel.updateGeneration {
                                it.copy(thinkingBudget = (v / 256f).roundToInt().coerceAtLeast(0).toUInt() * 256u)
                            }
                        },
                        valueRange = 0f..32768f
                    )
                }
    
                Spacer(Modifier.height(6.dp))
                ToggleRow(
                    label = "Hiển thị khung suy luận (includeThoughts)",
                    checked = g.includeThoughts,
                    onCheckedChange = { v -> viewModel.updateGeneration { it.copy(includeThoughts = v) } }
                )
                ToggleRow(
                    label = "Bật Google Search Grounding",
                    checked = g.enableGoogleSearch,
                    onCheckedChange = { v -> viewModel.updateGeneration { it.copy(enableGoogleSearch = v) } }
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { jsonPreview = viewModel.buildPayloadPreview() },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Xem JSON Request")
                }
    
            } else {
                Text(
                    text = "Thinking và Search Grounding phụ thuộc API/model. Tùy chọn này hiện chỉ được gửi qua Gemini API.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. Generation & System Prompt
        SettingsCard(title = "Tham số sinh & System Prompt", glass = glass) {
            OutlinedTextField(
                value = g.systemInstruction,
                onValueChange = { s -> viewModel.updateGeneration { it.copy(systemInstruction = s) } },
                label = { Text("System Instruction") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text("Temperature: ${"%.2f".format(g.temperature)}", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = g.temperature,
                onValueChange = { v -> viewModel.updateGeneration { it.copy(temperature = v) } },
                valueRange = 0f..2f
            )
            Text("Top-P: ${"%.2f".format(g.topP)}", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = g.topP,
                onValueChange = { v -> viewModel.updateGeneration { it.copy(topP = v) } },
                valueRange = 0.05f..1f
            )
            Text("Max Output Tokens: ${g.maxOutputTokens}", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = g.maxOutputTokens.toFloat(),
                onValueChange = { v ->
                    viewModel.updateGeneration {
                        it.copy(maxOutputTokens = (v / 256f).roundToInt().coerceAtLeast(1).toUInt() * 256u)
                    }
                },
                valueRange = 512f..32768f
            )
        }

        // 4. Liquid Glass Studio (with live preview pill)
        SettingsCard(title = "Liquid Glass Studio", glass = glass) {
            if (!glass.agslSupported) {
                Text(
                    text = "Thiết bị chạy Android < 13: tự động dùng chế độ Kính mờ nhẹ thay cho AGSL RuntimeShader.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
            }

            // Live Liquid Glass preview capsule
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .liquidGlassSurface(
                        config = glass,
                        shape = RoundedCornerShape(27.dp),
                        focusX = 0.35f,
                        focusY = 0.35f,
                        borderWidth = 1.4.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Xem trước Liquid Glass (${glass.effectiveMode.label})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassMode.entries.forEach { mode ->
                    FilterChip(
                        selected = glass.mode == mode,
                        onClick = { viewModel.updateGlass { it.copy(mode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppSurfaceStyle.entries.forEach { style ->
                    FilterChip(
                        selected = glass.surfaceStyle == style,
                        onClick = { viewModel.updateGlass { it.copy(surfaceStyle = style) } },
                        label = { Text(style.label) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Màu nhấn", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ACCENT_SWATCHES.forEach { hex ->
                    val selected = glass.accentHex == hex
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { viewModel.updateGlass { it.copy(accentHex = hex) } }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Khúc xạ thấu kính (Refraction): ${(glass.refraction * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = glass.refraction,
                onValueChange = { v -> viewModel.updateGlass { it.copy(refraction = v) } },
                valueRange = 0f..1f
            )

            Text("Tán sắc cầu vồng viền (Chromatic): ${(glass.chromaticAberration * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = glass.chromaticAberration,
                onValueChange = { v -> viewModel.updateGlass { it.copy(chromaticAberration = v) } },
                valueRange = 0f..1f
            )

            Text("Độ sáng viền kính (Rim Glow): ${(glass.rimGlow * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = glass.rimGlow,
                onValueChange = { v -> viewModel.updateGlass { it.copy(rimGlow = v) } },
                valueRange = 0f..1f
            )

            Text("Độ đậm kính (Tint Alpha): ${(glass.tintAlpha * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = glass.tintAlpha,
                onValueChange = { v -> viewModel.updateGlass { it.copy(tintAlpha = v) } },
                valueRange = 0.08f..0.65f
            )
        }
    }

    jsonPreview?.let { json ->
        AlertDialog(
            onDismissRequest = { jsonPreview = null },
            title = { Text("JSON Request Preview") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = json,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { jsonPreview = null }) { Text("Đóng") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    glass: com.snowgemm.openmini.ui.glass.LiquidGlassConfig,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.66f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f),
                shape = RoundedCornerShape(22.dp)
            )
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
