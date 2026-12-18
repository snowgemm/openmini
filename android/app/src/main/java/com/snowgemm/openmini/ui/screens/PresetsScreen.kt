package com.snowgemm.openmini.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.core.Preset
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel

@Composable
fun PresetsScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    onApplied: () -> Unit,
    bottomBarInset: Dp
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var presetDesc by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val filteredPresets = remember(state.presets, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) state.presets
        else state.presets.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.model.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
        }
    }
    val pendingDelete = state.presets.firstOrNull { it.id == pendingDeleteId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = bottomBarInset),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Preset",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${state.presets.size} cấu hình đã lưu",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text(" Lưu cấu hình")
            }
        }

        Text(
            text = "Preset lưu Model ID, system instruction và tham số sinh; nhà cung cấp/API key vẫn được quản lý riêng trong Mô hình. Hãy chọn đúng provider trước khi áp dụng.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.presets.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = { Text("Tìm preset") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (state.presets.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Text(
                        text = "Chưa có preset nào",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Lưu cấu hình hiện tại để tạo phong cách trả lời riêng.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Text(" Tạo preset đầu tiên")
                    }
                }
            }
        } else if (filteredPresets.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Không tìm thấy preset phù hợp.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(filteredPresets, key = { it.id }) { preset ->
                    PresetItem(
                        preset = preset,
                        glass = state.glass,
                        onApply = {
                            viewModel.applyPreset(preset)
                            onApplied()
                        },
                        onDelete = { pendingDeleteId = preset.id }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Lưu cấu hình hiện tại") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Preset sẽ lưu model, system instruction và các tham số sinh hiện tại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Tên preset") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = presetDesc,
                        onValueChange = { presetDesc = it },
                        label = { Text("Mô tả (không bắt buộc)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveCurrentAsPreset(presetName, presetDesc)
                        presetName = ""
                        presetDesc = ""
                        showCreateDialog = false
                    }
                ) { Text("Lưu preset") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Hủy") }
            }
        )
    }

    pendingDelete?.let { preset ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Xóa preset?") },
            text = { Text("“${preset.name}” sẽ bị xóa khỏi danh sách đã lưu.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePreset(preset.id)
                        pendingDeleteId = null
                    }
                ) { Text("Xóa") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("Giữ lại") }
            }
        )
    }
}

@Composable
private fun PresetItem(
    preset: Preset,
    glass: LiquidGlassConfig,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    val thinkingLabel = when (preset.thinkingMode) {
        ThinkingMode.DYNAMIC -> "Tự động"
        ThinkingMode.LEVEL -> "Thinking level"
        ThinkingMode.BUDGET -> "Thinking budget"
        ThinkingMode.OFF -> "Tắt thinking"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                config = glass.copy(
                    tintAlpha = (glass.tintAlpha * 0.58f).coerceIn(0.12f, 0.46f),
                    rimGlow = (glass.rimGlow * 0.68f).coerceAtMost(1f)
                ),
                shape = RoundedCornerShape(18.dp),
                focusX = 0.12f,
                focusY = 0.06f,
                borderWidth = 1.dp
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = preset.model,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Xóa preset",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PresetMeta(label = thinkingLabel)
            PresetMeta(label = "Temp ${"%.2f".format(preset.temperature)}")
            if (preset.enableGoogleSearch) {
                PresetMeta(label = "Search")
            }
        }

        if (preset.description.isNotBlank()) {
            Text(
                text = preset.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        FilledTonalButton(
            onClick = onApply,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Áp dụng preset")
        }
    }
}

@Composable
private fun PresetMeta(label: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
