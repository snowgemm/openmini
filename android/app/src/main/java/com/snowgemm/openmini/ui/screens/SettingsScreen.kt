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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

private val ACCENT_SWATCHES = listOf(
    0xFF60A5FA,
    0xFF34D399,
    0xFFA78BFA,
    0xFFF472B6,
    0xFFFBBF24,
    0xFF22D3EE
)

@Composable
fun SettingsScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val generation = state.generation
    val glass = state.glass
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    var jsonPreview by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = bottomBarInset),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Cài đặt",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Tùy chỉnh cách OpenMini hoạt động và hiển thị.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Suy luận", "Sinh nội dung", "Giao diện").forEachIndexed { index, label ->
                FilterChip(
                    selected = selectedSection == index,
                    onClick = { selectedSection = index },
                    label = { Text(label) }
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (selectedSection) {
                0 -> SettingsCard(title = "Thinking & công cụ") {
                    if (generation.baseUrl.contains("generativelanguage.googleapis.com")) {
                        Text(
                            text = "Chế độ suy luận được gửi theo khả năng của model Gemini đang chọn.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThinkingMode.entries
                                .filterNot { mode ->
                                    !generation.model.startsWith("gemini-2.5") &&
                                        (mode == ThinkingMode.BUDGET || mode == ThinkingMode.OFF)
                                }
                                .forEach { mode ->
                                    val label = when (mode) {
                                        ThinkingMode.DYNAMIC -> "Tự động"
                                        ThinkingMode.LEVEL -> "Mức độ"
                                        ThinkingMode.BUDGET -> "Ngân sách"
                                        ThinkingMode.OFF -> "Tắt"
                                    }
                                    FilterChip(
                                        selected = generation.thinkingMode == mode,
                                        onClick = {
                                            viewModel.updateGeneration { it.copy(thinkingMode = mode) }
                                        },
                                        label = { Text(label) }
                                    )
                                }
                        }

                        if (generation.thinkingMode == ThinkingMode.LEVEL) {
                            Spacer(Modifier.height(10.dp))
                            Text("Mức suy luận", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThinkingLevel.entries.forEach { level ->
                                    FilterChip(
                                        selected = generation.thinkingLevel == level,
                                        onClick = {
                                            viewModel.updateGeneration { it.copy(thinkingLevel = level) }
                                        },
                                        label = { Text(level.name) }
                                    )
                                }
                            }
                        }

                        if (generation.thinkingMode == ThinkingMode.BUDGET) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Thinking budget: ${generation.thinkingBudget} tokens",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Slider(
                                value = generation.thinkingBudget.toFloat(),
                                onValueChange = { value ->
                                    viewModel.updateGeneration {
                                        it.copy(
                                            thinkingBudget = (value / 256f)
                                                .roundToInt().coerceAtLeast(0).toUInt() * 256u
                                        )
                                    }
                                },
                                valueRange = 0f..32768f
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        ToggleRow(
                            label = "Hiển thị phần suy luận",
                            checked = generation.includeThoughts,
                            onCheckedChange = { enabled ->
                                viewModel.updateGeneration { it.copy(includeThoughts = enabled) }
                            }
                        )
                        ToggleRow(
                            label = "Google Search Grounding",
                            checked = generation.enableGoogleSearch,
                            onCheckedChange = { enabled ->
                                viewModel.updateGeneration { it.copy(enableGoogleSearch = enabled) }
                            }
                        )
                        OutlinedButton(
                            onClick = { jsonPreview = viewModel.buildPayloadPreview() },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Xem JSON request")
                        }
                    } else {
                        Text(
                            text = "Thinking controls và Google Search Grounding hiện chỉ được gửi qua Gemini API. Provider đang chọn dùng thiết lập mặc định của model.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                1 -> SettingsCard(title = "Tham số sinh") {
                    OutlinedTextField(
                        value = generation.systemInstruction,
                        onValueChange = { value ->
                            viewModel.updateGeneration { it.copy(systemInstruction = value) }
                        },
                        label = { Text("System instruction") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Temperature · ${"%.2f".format(generation.temperature)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = generation.temperature,
                        onValueChange = { value ->
                            viewModel.updateGeneration { it.copy(temperature = value) }
                        },
                        valueRange = 0f..2f
                    )
                    Text(
                        text = "Top-P · ${"%.2f".format(generation.topP)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = generation.topP,
                        onValueChange = { value ->
                            viewModel.updateGeneration { it.copy(topP = value) }
                        },
                        valueRange = 0.05f..1f
                    )
                    Text(
                        text = "Max output tokens · ${generation.maxOutputTokens}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = generation.maxOutputTokens.toFloat(),
                        onValueChange = { value ->
                            viewModel.updateGeneration {
                                it.copy(
                                    maxOutputTokens = (value / 256f)
                                        .roundToInt().coerceAtLeast(1).toUInt() * 256u
                                )
                            }
                        },
                        valueRange = 512f..32768f
                    )
                }

                else -> SettingsCard(title = "Giao diện & hiệu ứng kính") {
                    if (!glass.agslSupported) {
                        Text(
                            text = "Thiết bị này dùng lớp kính mờ dự phòng vì AGSL yêu cầu Android 13 trở lên.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .liquidGlassSurface(
                                config = glass,
                                shape = RoundedCornerShape(20.dp),
                                focusX = 0.34f,
                                focusY = 0.28f,
                                borderWidth = 1.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Xem trước hiệu ứng hiện tại",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Chế độ hiệu ứng", style = MaterialTheme.typography.labelMedium)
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

                    Text("Bề mặt ứng dụng", style = MaterialTheme.typography.labelMedium)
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

                    Spacer(Modifier.height(6.dp))
                    Text("Màu nhấn", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ACCENT_SWATCHES.forEach { colorHex ->
                            val selected = glass.accentHex == colorHex
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        viewModel.updateGlass { it.copy(accentHex = colorHex) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorHex))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface
                                            else Color.Transparent,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }

                    Text(
                        text = "Độ mạnh highlight · ${(glass.refraction * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = glass.refraction,
                        onValueChange = { value ->
                            viewModel.updateGlass { it.copy(refraction = value) }
                        },
                        valueRange = 0f..1f
                    )
                    Text(
                        text = "Tán sắc viền · ${(glass.chromaticAberration * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = glass.chromaticAberration,
                        onValueChange = { value ->
                            viewModel.updateGlass { it.copy(chromaticAberration = value) }
                        },
                        valueRange = 0f..1f
                    )
                    Text(
                        text = "Độ sáng viền · ${(glass.rimGlow * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = glass.rimGlow,
                        onValueChange = { value ->
                            viewModel.updateGlass { it.copy(rimGlow = value) }
                        },
                        valueRange = 0f..1f
                    )
                    Text(
                        text = "Độ đậm lớp màu · ${(glass.tintAlpha * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = glass.tintAlpha,
                        onValueChange = { value ->
                            viewModel.updateGlass { it.copy(tintAlpha = value) }
                        },
                        valueRange = 0.08f..0.65f
                    )

                    Text(
                        text = "Lưu ý: shader hiện vẽ lớp màu, highlight và viền trên bề mặt; chưa lấy mẫu nội dung phía sau để tạo khúc xạ nền thực.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    jsonPreview?.let { json ->
        AlertDialog(
            onDismissRequest = { jsonPreview = null },
            title = { Text("JSON request preview") },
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
                TextButton(onClick = { jsonPreview = null }) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
