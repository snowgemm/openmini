package com.snowgemm.openmini.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URI
import com.snowgemm.openmini.core.ThinkingLevel
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.LiquidGlassMode
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.ChatFontPreset
import com.snowgemm.openmini.ui.state.ChatLayoutMode
import com.snowgemm.openmini.ui.state.ThinkingCardStyle
import com.snowgemm.openmini.ui.state.ThinkingDisplayMode
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel
import com.snowgemm.openmini.ui.components.UpdateSettingsCard
import com.snowgemm.openmini.ui.components.CrashDiagnosticsSettingsCard
import kotlin.math.roundToInt

private val ACCENT_SWATCHES = listOf(
    0xFF60A5FA,
    0xFF34D399,
    0xFFA78BFA,
    0xFFF472B6,
    0xFFFBBF24,
    0xFF22D3EE
)

private fun settingsCardGlass(glass: LiquidGlassConfig): LiquidGlassConfig = glass.copy(
    tintAlpha = glass.tintAlpha * 0.58f,
    rimGlow = glass.rimGlow * 0.68f
)

private fun isProviderEndpoint(baseUrl: String, host: String): Boolean = runCatching {
    val trimmed = baseUrl.trim()
    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val uri = URI(candidate)
    (uri.scheme.equals("https", ignoreCase = true) ||
        uri.scheme.equals("http", ignoreCase = true)) &&
        uri.host.equals(host, ignoreCase = true) &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
}.getOrDefault(false)

@Composable
fun SettingsScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val generation = state.generation
    val glass = state.glass
    val appearance = state.appearance
    val isGeminiProvider = isProviderEndpoint(
        generation.baseUrl,
        "generativelanguage.googleapis.com"
    )
    val isOpenRouterProvider = isProviderEndpoint(generation.baseUrl, "openrouter.ai")
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    var jsonPreview by remember { mutableStateOf<String?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            backupMessage = runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(viewModel.exportSettingsJson())
                } ?: error("Không thể mở file để ghi.")
                "Đã xuất cấu hình. API key và lịch sử chat không nằm trong file sao lưu."
            }.getOrElse { "Xuất cấu hình thất bại: ${it.message}" }
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            backupMessage = runCatching {
                val json = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() }
                    ?: error("Không thể đọc file.")
                viewModel.importSettingsJson(json)
                    ?: "Đã khôi phục cài đặt. API key được giữ từ kho lưu trữ bảo mật của thiết bị."
            }.getOrElse { "Khôi phục thất bại: ${it.message}" }
        }
    }
    var accentInput by rememberSaveable(glass.accentHex) {
        mutableStateOf("#%06X".format(glass.accentHex and 0xFFFFFF))
    }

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
            listOf("Thinking", "Sinh nội dung", "Giao diện", "Kiểu chữ", "Sao lưu", "Cập nhật", "Chẩn đoán").forEachIndexed { index, label ->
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
                0 -> SettingsCard(title = "Thinking & công cụ", glass = glass) {
                    if (isGeminiProvider || isOpenRouterProvider) {
                        Text(
                            text = if (isOpenRouterProvider) {
                                "OpenRouter nhận mức reasoning hoặc budget. Tự động sẽ để model/provider tự quyết định."
                            } else {
                                "Chế độ suy luận được gửi theo khả năng của model Gemini đang chọn."
                            },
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
                                    (isGeminiProvider && !generation.model.startsWith("gemini-2.5") &&
                                        (mode == ThinkingMode.BUDGET || mode == ThinkingMode.OFF)) ||
                                        (isOpenRouterProvider && mode == ThinkingMode.OFF)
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
                        if (isGeminiProvider) {
                            ToggleRow(
                                label = "Google Search Grounding",
                                checked = generation.enableGoogleSearch,
                                onCheckedChange = { enabled ->
                                    viewModel.updateGeneration { it.copy(enableGoogleSearch = enabled) }
                                }
                            )
                        }
                        Text(
                            text = "OpenMini chỉ hiển thị trạng thái Thinking, không hiển thị nội dung suy luận nội bộ của model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { jsonPreview = viewModel.buildPayloadPreview() },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Xem JSON request")
                        }
                    } else {
                        Text(
                            text = "Provider hiện tại chưa có adapter reasoning chuyên biệt. Tham số không được hỗ trợ sẽ không bị gửi kèm request.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("Kiểu hiển thị Thinking", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThinkingCardStyle.entries.forEach { style ->
                            FilterChip(
                                selected = appearance.thinkingStyle == style,
                                onClick = { viewModel.updateAppearance { it.copy(thinkingStyle = style) } },
                                label = { Text(style.label) }
                            )
                        }
                    }
                    Text("Trạng thái mặc định", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThinkingDisplayMode.entries.forEach { mode ->
                            FilterChip(
                                selected = appearance.thinkingDisplayMode == mode,
                                onClick = { viewModel.updateAppearance { it.copy(thinkingDisplayMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }

                1 -> SettingsCard(title = "Tham số sinh", glass = glass) {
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
                        text = "Thông thường nên tinh chỉnh Temperature hoặc Top-P, không cần tăng cả hai cùng lúc.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isGeminiProvider || isOpenRouterProvider) {
                        Text(
                            text = "Top-K · " + if (generation.topK == 0u) "Tắt" else generation.topK.toString(),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = generation.topK.toFloat(),
                            onValueChange = { value ->
                                viewModel.updateGeneration {
                                    it.copy(topK = value.roundToInt().coerceIn(0, 128).toUInt())
                                }
                            },
                            valueRange = 0f..128f,
                            steps = 15
                        )
                    }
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

                2 -> SettingsCard(title = "Giao diện & hiệu ứng kính", glass = glass) {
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
                                onClick = {
                                    val presetAccent = when (style) {
                                        AppSurfaceStyle.CATPPUCCIN -> 0xFFCBA6F7L
                                        AppSurfaceStyle.NORD -> 0xFF88C0D0L
                                        AppSurfaceStyle.CYBER -> 0xFF00F5D4L
                                        AppSurfaceStyle.PAPER -> 0xFFB45309L
                                        AppSurfaceStyle.LIGHT -> 0xFF4F46E5L
                                        AppSurfaceStyle.AMOLED, AppSurfaceStyle.MIDNIGHT -> 0xFF7C5CFFL
                                    }
                                    viewModel.updateGlass { it.copy(surfaceStyle = style, accentHex = presetAccent) }
                                },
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

                    OutlinedTextField(
                        value = accentInput,
                        onValueChange = { accentInput = it },
                        label = { Text("Màu nhấn tùy chỉnh · #RRGGBB") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            val hex = accentInput.trim().removePrefix("#")
                            if (hex.matches(Regex("[0-9A-Fa-f]{6}"))) {
                                hex.toLongOrNull(16)?.let { value ->
                                    viewModel.updateGlass { it.copy(accentHex = 0xFF000000L or value) }
                                }
                            }
                        }
                    ) { Text("Áp dụng màu") }

                    Text("Bố cục chat", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChatLayoutMode.entries.forEach { layout ->
                            FilterChip(
                                selected = appearance.layout == layout,
                                onClick = { viewModel.updateAppearance { it.copy(layout = layout) } },
                                label = { Text(layout.label) }
                            )
                        }
                    }
                    Text(
                        text = "Bo góc tin nhắn · " + appearance.cornerRadiusDp.roundToInt() + " dp",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = appearance.cornerRadiusDp,
                        onValueChange = { value -> viewModel.updateAppearance { it.copy(cornerRadiusDp = value) } },
                        valueRange = 0f..28f
                    )
                    Text(
                        text = "Khoảng cách tin nhắn · " + appearance.messageGapDp.roundToInt() + " dp",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = appearance.messageGapDp,
                        onValueChange = { value -> viewModel.updateAppearance { it.copy(messageGapDp = value) } },
                        valueRange = 8f..40f
                    )
                    Text(
                        text = "Độ mờ kính · " + glass.blurRadiusDp.roundToInt() + " dp",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = glass.blurRadiusDp,
                        onValueChange = { value -> viewModel.updateGlass { it.copy(blurRadiusDp = value) } },
                        valueRange = 0f..30f
                    )
                    ToggleRow(
                        label = "Giảm chuyển động",
                        checked = appearance.reduceMotion,
                        onCheckedChange = { enabled ->
                            viewModel.updateAppearance { it.copy(reduceMotion = enabled) }
                        }
                    )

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

                3 -> SettingsCard(title = "Kiểu chữ", glass = glass) {
                    Text("Font nội dung", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChatFontPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = appearance.fontPreset == preset,
                                onClick = { viewModel.updateAppearance { it.copy(fontPreset = preset) } },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    Text(
                        text = "Cỡ chữ · " + "%.1f".format(appearance.fontSizeSp) + " sp",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = appearance.fontSizeSp,
                        onValueChange = { value -> viewModel.updateAppearance { it.copy(fontSizeSp = value) } },
                        valueRange = 12f..22f
                    )
                    Text(
                        text = "Chiều cao dòng · " + "%.2f".format(appearance.lineHeightMultiplier),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = appearance.lineHeightMultiplier,
                        onValueChange = { value -> viewModel.updateAppearance { it.copy(lineHeightMultiplier = value) } },
                        valueRange = 1.3f..2f
                    )
                    Text(
                        text = "Font code tiếp tục dùng monospace để giữ định dạng mã nguồn.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                4 -> SettingsCard(title = "Sao lưu & khôi phục", glass = glass) {
                    Text(
                        text = "Xuất hoặc nhập theme, bố cục chat, Thinking và tham số sinh. API key và nội dung hội thoại không được đưa vào file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { exportBackupLauncher.launch("openmini-config.json") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Xuất cấu hình JSON") }
                    OutlinedButton(
                        onClick = {
                            importBackupLauncher.launch(arrayOf("application/json", "text/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Nhập cấu hình JSON") }
                    Text(
                        text = "Khi chuyển provider, OpenMini giữ API key đã lưu an toàn trên thiết bị thay vì nhập key từ file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                5 -> UpdateSettingsCard(glass = glass)
                6 -> CrashDiagnosticsSettingsCard(glass = glass)
            }
        }
    }

    backupMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { backupMessage = null },
            title = { Text("Sao lưu cấu hình") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { backupMessage = null }) { Text("Đóng") }
            }
        )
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
    glass: LiquidGlassConfig,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                config = settingsCardGlass(glass),
                shape = RoundedCornerShape(20.dp),
                focusX = 0.12f,
                focusY = 0.06f,
                borderWidth = 1.dp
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
