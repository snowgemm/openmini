package com.snowgemm.openmini.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel
import com.snowgemm.openmini.ui.glass.liquidGlassSurface

private data class ProviderOption(
    val label: String,
    val detail: String,
    val baseUrl: String,
    val defaultModel: String,
    val icon: ImageVector
)

private val PROVIDER_OPTIONS = listOf(
    ProviderOption(
        "Gemini",
        "Google AI",
        "https://generativelanguage.googleapis.com",
        "gemini-3.8-flash",
        Icons.Rounded.AutoAwesome
    ),
    ProviderOption(
        "OpenRouter",
        "Một API, nhiều model",
        "https://openrouter.ai/api/v1",
        "openrouter/free",
        Icons.Rounded.Hub
    ),
    ProviderOption(
        "OpenAI",
        "OpenAI Chat Completions",
        "https://api.openai.com/v1",
        "gpt-5.6-luna",
        Icons.Rounded.SmartToy
    ),
    ProviderOption(
        "Groq",
        "Inference tối ưu tốc độ",
        "https://api.groq.com/openai/v1",
        "openai/gpt-oss-120b",
        Icons.Rounded.Speed
    ),
    ProviderOption(
        "Together AI",
        "OpenAI-compatible API",
        "https://api.together.ai/v1",
        "deepseek-ai/DeepSeek-V4.1-Flash-1017",
        Icons.Rounded.Cloud
    ),
    ProviderOption(
        "DeepSeek",
        "OpenAI-compatible API",
        "https://api.deepseek.com",
        "deepseek-flash",
        Icons.Rounded.Hub
    ),
    ProviderOption(
        "Mistral",
        "OpenAI-compatible endpoint · preview",
        "https://api.mistral.ai/openai/v1",
        "mistral-small-latest",
        Icons.Rounded.AutoAwesome
    ),
    ProviderOption(
        "Grok (xAI)",
        "Chat Completions · legacy endpoint",
        "https://api.x.ai/v1",
        "grok-4.5",
        Icons.Rounded.SmartToy
    )
)

@Composable
fun ModelsScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val generation = state.generation
    val activeProvider = PROVIDER_OPTIONS.firstOrNull { it.baseUrl == generation.baseUrl }
    val isCustomProvider = activeProvider == null
    var revealApiKey by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var customBaseUrl by remember { mutableStateOf("") }
    var customModel by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }

    val providerCatalog = if (state.modelCatalogBaseUrl == generation.baseUrl) {
        state.modelCatalog
    } else {
        emptyList()
    }
    val filteredCatalog = remember(providerCatalog, modelSearch) {
        val query = modelSearch.trim()
        if (query.isEmpty()) providerCatalog
        else providerCatalog.filter { it.contains(query, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = bottomBarInset + 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Mô hình & kết nối",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Chọn nhà cung cấp AI và cấu hình model đang sử dụng.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "NHÀ CUNG CẤP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        config = state.glass.copy(
                            tintAlpha = (state.glass.tintAlpha * 0.58f).coerceIn(0.12f, 0.46f),
                            rimGlow = (state.glass.rimGlow * 0.68f).coerceAtMost(1f)
                        ),
                        shape = RoundedCornerShape(20.dp),
                        focusX = 0.12f,
                        focusY = 0.06f,
                        borderWidth = 1.dp
                    )
                    .padding(horizontal = 12.dp)
            ) {
                PROVIDER_OPTIONS.forEachIndexed { index, provider ->
                    val selected = generation.baseUrl == provider.baseUrl
                    ProviderRow(
                        label = provider.label,
                        detail = provider.detail,
                        icon = provider.icon,
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                viewModel.selectProvider(provider.baseUrl, provider.defaultModel)
                            }
                        }
                    )
                    if (index != PROVIDER_OPTIONS.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 54.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 54.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
                ProviderRow(
                    label = "Endpoint tùy chỉnh",
                    detail = "API tương thích OpenAI",
                    icon = Icons.Rounded.Cloud,
                    selected = isCustomProvider,
                    onClick = {
                        customBaseUrl = if (isCustomProvider) generation.baseUrl else ""
                        customModel = if (isCustomProvider) generation.model else ""
                        showCustomDialog = true
                    }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeProvider?.label ?: "Endpoint tùy chỉnh",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = generation.baseUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "Đang dùng",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            OutlinedTextField(
                value = generation.apiKey,
                onValueChange = { key ->
                    viewModel.updateGeneration { it.copy(apiKey = key) }
                },
                label = { Text("API key") },
                placeholder = { Text("Nhập API key của nhà cung cấp") },
                singleLine = true,
                visualTransformation = if (revealApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { revealApiKey = !revealApiKey }) {
                        Icon(
                            imageVector = if (revealApiKey) Icons.Rounded.VisibilityOff
                            else Icons.Rounded.Visibility,
                            contentDescription = if (revealApiKey) "Ẩn API key" else "Hiện API key"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = generation.model,
                onValueChange = { model ->
                    viewModel.updateGeneration { it.copy(model = model) }
                },
                label = { Text("Model ID") },
                placeholder = { Text("Ví dụ: provider/model-name") },
                singleLine = true,
                trailingIcon = {
                    IconButton(
                        enabled = !state.isLoadingModelCatalog && generation.apiKey.isNotBlank(),
                        onClick = { viewModel.loadModelCatalog() }
                    ) {
                        if (state.isLoadingModelCatalog) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Tải model catalog"
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (providerCatalog.isNotEmpty()) {
                TextButton(
                    onClick = {
                        modelSearch = ""
                        showModelPicker = true
                    }
                ) {
                    Text("Chọn từ catalog · ${providerCatalog.size} model")
                }
            } else if (state.modelCatalogError != null &&
                state.modelCatalogBaseUrl == generation.baseUrl
            ) {
                Text(
                    text = state.modelCatalogError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Text(
                    text = "Nhấn biểu tượng làm mới để tải model ID từ API của provider. Bạn vẫn có thể nhập model thủ công.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val protocolNote = when (generation.baseUrl) {
                "https://api.mistral.ai/openai/v1" ->
                    "Mistral đang dùng endpoint OpenAI-compatible ở chế độ preview."
                "https://api.x.ai/v1" ->
                    "Grok đang dùng Chat Completions tương thích OpenAI; tài liệu xAI hiện khuyến nghị Responses API cho tích hợp mới, giao thức này chưa được OpenMini triển khai."
                "https://api.deepseek.com" ->
                    "DeepSeek đang dùng endpoint Chat Completions gốc của họ."
                else -> null
            }
            Text(
                text = "API key được lưu mã hóa trên thiết bị. Chỉ các model do API trả về mới hiện trong catalog; bạn vẫn có thể nhập ID thủ công.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            protocolNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }

    if (showModelPicker) {
        AlertDialog(
            onDismissRequest = { showModelPicker = false },
            title = { Text("Chọn model từ catalog") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        singleLine = true,
                        label = { Text("Tìm trong catalog") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${filteredCatalog.size} model do API trả về",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Catalog có thể chứa cả model không hỗ trợ Chat Completions. Nếu gửi tin nhắn thất bại, hãy chọn một model chat khác hoặc nhập ID thủ công.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(filteredCatalog, key = { it }) { modelId ->
                            TextButton(
                                onClick = {
                                    viewModel.updateGeneration { it.copy(model = modelId) }
                                    showModelPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = modelId,
                                    modifier = Modifier.fillMaxWidth(),
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPicker = false }) { Text("Đóng") }
            }
        )
    }

    if (showCustomDialog) {
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Endpoint tùy chỉnh") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customBaseUrl,
                        onValueChange = { customBaseUrl = it },
                        label = { Text("API Base URL") },
                        placeholder = { Text("https://api.example.com/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Chỉ dùng endpoint HTTPS đáng tin cậy. API key của bạn sẽ được gửi đến endpoint này.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = customBaseUrl.trim().startsWith("https://") &&
                        customModel.isNotBlank(),
                    onClick = {
                        viewModel.selectProvider(
                            customBaseUrl.trim().trimEnd('/'),
                            customModel.trim()
                        )
                        showCustomDialog = false
                    }
                ) { Text("Sử dụng endpoint") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun ProviderRow(
    label: String,
    detail: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(13.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(40.dp)
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Text(
                text = "Đang chọn",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
