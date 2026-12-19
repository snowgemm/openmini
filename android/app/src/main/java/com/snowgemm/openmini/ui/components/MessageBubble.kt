package com.snowgemm.openmini.ui.components

import android.content.ClipData

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.ChatAppearanceConfig
import com.snowgemm.openmini.ui.state.ChatLayoutMode
import kotlinx.coroutines.launch

@Composable
fun MessageBubble(
    role: String,
    thought: String,
    content: String,
    modelLabel: String,
    isStreaming: Boolean,
    glassConfig: LiquidGlassConfig,
    appearance: ChatAppearanceConfig = ChatAppearanceConfig(),
    onRegenerate: (() -> Unit)? = null
) {
    val isUser = role == "user"
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = (appearance.messageGapDp / 2f).dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (isUser && appearance.layout != ChatLayoutMode.DOCUMENT) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                shape = RoundedCornerShape(
                    appearance.cornerRadiusDp.dp,
                    appearance.cornerRadiusDp.dp,
                    6.dp,
                    appearance.cornerRadiusDp.dp
                ),
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = content,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        } else if (isUser) {
            SelectionContainer {
                Text(
                    text = content,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        } else {
            val assistantShape = RoundedCornerShape(appearance.cornerRadiusDp.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = (appearance.messageGapDp / 2f).dp)
                    .then(
                        if (appearance.layout == ChatLayoutMode.BUBBLE) {
                            Modifier
                                .liquidGlassSurface(
                                    config = glassConfig.copy(
                                        tintAlpha = glassConfig.tintAlpha * 0.58f,
                                        rimGlow = glassConfig.rimGlow * 0.8f
                                    ),
                                    shape = assistantShape,
                                    focusX = 0.18f,
                                    focusY = 0.12f,
                                    borderWidth = 1.dp
                                )
                                .padding(14.dp)
                        } else {
                            Modifier.padding(vertical = 8.dp)
                        }
                    )
            ) {
                if (thought.isNotBlank() || isStreaming) {
                    ThinkingCard(
                        thoughtText = thought,
                        isLive = isStreaming,
                        glassConfig = glassConfig,
                        appearance = appearance
                    )
                    Spacer(Modifier.height(10.dp))
                }

                val displayText = content.ifBlank { if (isStreaming) "..." else "" }
                MarkdownMessageContent(
                    content = displayText,
                    isStreaming = isStreaming,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isStreaming && content.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = modelLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (onRegenerate != null) {
                                IconButton(onClick = onRegenerate, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Tạo lại",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    clipboardScope.launch {
                                        clipboard.setClipEntry(ClipData.newPlainText("Message", content).toClipEntry())
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Sao chép",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
