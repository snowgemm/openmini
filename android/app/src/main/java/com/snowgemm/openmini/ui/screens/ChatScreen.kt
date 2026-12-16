package com.snowgemm.openmini.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.components.MessageBubble
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel

@Composable
fun ChatScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val stream by viewModel.streamingState.collectAsState()
    var inputText by remember { mutableStateOf("") }
    var showChatsDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, stream.isStreaming) {
        val total = state.messages.size + if (stream.isStreaming) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(bottom = bottomBarInset)
    ) {
        // Floating Liquid Glass Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .liquidGlassSurface(
                    config = state.glass,
                    shape = RoundedCornerShape(24.dp),
                    focusX = 0.5f,
                    focusY = 0.2f
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { showChatsDialog = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Forum, contentDescription = "Lịch sử chat", tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "OpenMini",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val thinkBadge = when (state.generation.thinkingMode) {
                    ThinkingMode.DYNAMIC -> "Thinking: Tự động"
                    ThinkingMode.LEVEL -> "Thinking: ${state.generation.thinkingLevel.name}"
                    ThinkingMode.BUDGET -> "Thinking: ${state.generation.thinkingBudget} tok"
                    ThinkingMode.OFF -> "Thinking: Tắt"
                }
                val usageText = if (state.lastUsage.outputTokens > 0) {
                    " • ${state.lastUsage.thoughtTokens}th/${state.lastUsage.outputTokens}out"
                } else {
                    ""
                }
                Text(
                    text = "${state.generation.model} • $thinkBadge$usageText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { viewModel.createNewConversation() },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Chat mới", tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        state.errorBanner?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clickable { viewModel.dismissError() }
            ) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Messages list
        if (state.messages.isEmpty() && !stream.isStreaming) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Sẵn sàng trò chuyện",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (state.generation.apiKey.isBlank()) {
                            "Mở tab Cài đặt để dán Gemini API Key và tùy biến Thinking + Liquid Glass."
                        } else {
                            "Đang dùng ${state.generation.model} trên lõi Rust + UniFFI."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                itemsIndexed(state.messages, key = { _, m -> m.id }) { index, msg ->
                    val isLastAssistant = !stream.isStreaming &&
                        index == state.messages.lastIndex &&
                        msg.role == "model"
                    MessageBubble(
                        role = msg.role,
                        thought = msg.thought,
                        content = msg.content,
                        modelLabel = msg.model,
                        isStreaming = false,
                        glassConfig = state.glass,
                        onRegenerate = if (isLastAssistant) ({ viewModel.regenerateLast() }) else null
                    )
                }
                if (stream.isStreaming && stream.conversationId == state.activeConversationId) {
                    item(key = "streaming_live") {
                        MessageBubble(
                            role = "model",
                            thought = stream.thought,
                            content = stream.text,
                            modelLabel = state.generation.model,
                            isStreaming = true,
                            glassConfig = state.glass
                        )
                    }
                }
            }
        }

        // Liquid Glass Input Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .liquidGlassSurface(
                    config = state.glass,
                    shape = RoundedCornerShape(28.dp),
                    focusX = 0.85f,
                    focusY = 0.5f
                )
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Nhắn cho Gemini...") },
                maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.weight(1f)
            )

            Surface(
                shape = CircleShape,
                color = if (stream.isStreaming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp)
            ) {
                IconButton(
                    onClick = {
                        if (stream.isStreaming && stream.conversationId == state.activeConversationId) {
                            viewModel.stopStreaming()
                        } else if (inputText.isNotBlank()) {
                            val toSend = inputText
                            inputText = ""
                            viewModel.sendMessage(toSend)
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (stream.isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                        contentDescription = if (stream.isStreaming) "Dừng" else "Gửi",
                        tint = if (stream.isStreaming) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }

    if (showChatsDialog) {
        AlertDialog(
            onDismissRequest = { showChatsDialog = false },
            title = { Text("Cuộc trò chuyện") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.conversations.forEach { conv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.selectConversation(conv.id)
                                    showChatsDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = conv.title,
                                fontWeight = if (conv.id == state.activeConversationId) FontWeight.Bold else FontWeight.Normal,
                                color = if (conv.id == state.activeConversationId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.deleteConversation(conv.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createNewConversation()
                    showChatsDialog = false
                }) { Text("Tạo mới") }
            },
            dismissButton = {
                TextButton(onClick = { showChatsDialog = false }) { Text("Đóng") }
            }
        )
    }
}
