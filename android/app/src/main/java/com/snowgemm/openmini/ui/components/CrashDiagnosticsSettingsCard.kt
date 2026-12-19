package com.snowgemm.openmini.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.diagnostics.CrashDiagnosticsRepository
import com.snowgemm.openmini.diagnostics.CrashReportUploader
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CrashDiagnosticsSettingsCard(glass: LiquidGlassConfig) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { CrashDiagnosticsRepository(context) }
    val scope = rememberCoroutineScope()
    var enabled by remember(repository) { mutableStateOf(repository.isAutoUploadEnabled()) }
    var pendingCount by remember(repository) { mutableIntStateOf(repository.pendingReports().size) }
    var showConsent by remember { mutableStateOf(false) }

    LaunchedEffect(repository) {
        pendingCount = withContext(Dispatchers.IO) { repository.pendingReports().size }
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Báo cáo sự cố",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                "Android có thể lưu thông tin về lần ứng dụng thoát bất thường trước đó. OpenMini sẽ đọc metadata khi mở lại."
            } else {
                "Thiết bị cần Android 11 trở lên để đọc lịch sử thoát tiến trình."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Đang chờ gửi: $pendingCount báo cáo",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Tự động gửi lên GitHub", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (enabled) "Đã bật" else "Đang tắt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        showConsent = true
                    } else {
                        repository.setAutoUploadEnabled(false)
                        enabled = false
                    }
                }
            )
        }
        if (enabled && pendingCount > 0) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            CrashReportUploader(repository).uploadPending()
                        }
                        pendingCount = repository.pendingReports().size
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Gửi báo cào đang chờ")
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Chỉ gửi phiên bản OpenMini, version code, Android API, ABI, loại sự cố, thời điểm và cờ cho biết trace hệ thống có sẵn hay không. Không gửi trace thô hoặc dữ liệu hội thoại/API.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text("Bật gửi báo cáo công khai?") },
            text = {
                Text(
                    "Báo cáo đã lọc sẽ được gửi đến GitHub và tạo hoặc cập nhật Issue công khai trong snowgemm/openmini. Các báo cáo đang chờ trên thiết bị cũng sẽ được gửi. Không có lịch sử chat, prompt, API key hay trace thô trong báo cáo. Bạn có thể tắt bất cứ lúc nào."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        repository.setAutoUploadEnabled(true)
                        enabled = true
                        showConsent = false
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                CrashReportUploader(repository).uploadPending()
                            }
                            pendingCount = repository.pendingReports().size
                        }
                    }
                ) { Text("Đồng ý bật") }
            },
            dismissButton = {
                TextButton(onClick = { showConsent = false }) { Text("Hủy") }
            }
        )
    }
}
