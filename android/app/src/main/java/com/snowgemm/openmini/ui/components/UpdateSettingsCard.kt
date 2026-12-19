package com.snowgemm.openmini.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.update.OpenMiniUpdater
import com.snowgemm.openmini.update.UpdateChannel
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun UpdateSettingsCard(glass: LiquidGlassConfig) {
    val context = LocalContext.current
    val updater = remember(context) { OpenMiniUpdater(context.applicationContext) }
    val state by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    val preferences = remember(context) {
        context.getSharedPreferences("openmini_update_prefs", Context.MODE_PRIVATE)
    }
    var channel by rememberSaveable {
        mutableStateOf(
            if (preferences.getString("channel", "stable") == "nightly") {
                UpdateChannel.NIGHTLY
            } else {
                UpdateChannel.STABLE
            }
        )
    }
    var installMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(channel) {
        preferences.edit().putString("channel", channel.wireValue).apply()
        updater.checkForUpdates(channel)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                config = glass.copy(
                    tintAlpha = glass.tintAlpha * 0.58f,
                    rimGlow = glass.rimGlow * 0.68f
                ),
                shape = RoundedCornerShape(20.dp),
                focusX = 0.12f,
                focusY = 0.06f,
                borderWidth = 1.dp
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Cập nhật OpenMini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Phiên bản đang cài: ${updater.installedVersionName} (${updater.installedVersionCode})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Kênh cập nhật", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UpdateChannel.entries.forEach { option ->
                FilterChip(
                    selected = channel == option,
                    onClick = {
                        if (channel != option) {
                            channel = option
                            installMessage = null
                        }
                    },
                    label = { Text(option.label) }
                )
            }
        }

        Text(
            text = when (channel) {
                UpdateChannel.STABLE -> "Stable: chỉ nhận bản phát hành ổn định."
                UpdateChannel.NIGHTLY -> "Nightly: nhận bản thử nghiệm mới nhất; có thể kém ổn định."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = { scope.launch { updater.checkForUpdates(channel) } },
            enabled = !state.isChecking && !state.isDownloading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.isChecking) "Đang kiểm tra…" else "Kiểm tra cập nhật")
        }

        state.available?.let { update ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "OpenMini ${update.manifest.versionName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Version code ${update.manifest.versionCode} · ${update.tagName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (update.releaseNotes.isNotBlank()) {
                    Text(
                        update.releaseNotes.take(1_500),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (state.isDownloading) {
                    LinearProgressIndicator(
                        progress = { state.downloadProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "${(state.downloadProgress * 100).toInt()}% · Đang tải APK",
                        style = MaterialTheme.typography.labelSmall
                    )
                } else if (state.downloadedApkPath != null) {
                    Text(
                        "Đã tải và xác minh SHA-256. Chữ ký ứng dụng sẽ được kiểm tra trước khi mở trình cài đặt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = {
                            installMessage = runCatching { updater.installDownloadedUpdate() }
                                .getOrElse { it.message ?: "Không thể mở trình cài đặt." }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cài đặt bản cập nhật")
                    }
                } else {
                    OutlinedButton(
                        onClick = { scope.launch { updater.downloadUpdate() } },
                        enabled = !state.isDownloading,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Tải APK") }
                }
            }
        }

        Text(
            state.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        installMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "APK chỉ được cài khi đúng package, version code, SHA-256 và trùng chữ ký với ứng dụng hiện tại. Android vẫn yêu cầu bạn xác nhận cài đặt.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
