package com.snowgemm.openmini.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.components.MessageBubble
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
    val activeTitle = state.conversations
        .firstOrNull { it.id == state.activeConversationId }
        ?.title
        ?: "Cuộc trò chuyện mới"
    val thinkingLabel = when (state.generation.thinkingMode) {
        ThinkingMode.DYNAMIC -> "Thinking tự động"
        ThinkingMode.LEVEL -> "Thinking ${state.generation.thinkingLevel.name.lowercase()}"
        ThinkingMode.BUDGET -> "${state.generation.thinkingBudget} tokens"
        ThinkingMode.OFF -> "Thinking tắt"
    }
    val isCurrentStream = stream.isStreaming &&
        stream.conversationId == state.activeConversationId

    LaunchedEffect(state.messages.size, stream.isStreaming) {
        val total = state.messages.size + if (isCurrentStream) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(bottom = bottomBarInset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { showChatsDialog = true },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Forum,
                    contentDescription = "Lịch sử chat",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${state.generation.model}  ·  $thinkingLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { viewModel.createNewConversation() },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Chat mới",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        state.errorBanner?.let { error ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { viewModel.dismissError() }
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                )
            }
        }

        if (state.messages.isEmpty() && !isCurrentStream) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = "Bạn muốn làm gì hôm nay?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (state.generation.apiKey.isBlank()) {
                            "Thêm API key trong Cài đặt để bắt đầu trò chuyện."
                        } else {
                            "Hỏi bất kỳ điều gì. OpenMini sẽ giúp bạn tìm câu trả lời."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(22.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf(
                            "Giải thích một khái niệm khó",
                            "Lên ý tưởng cho dự án",
                            "Rà soát và cải thiện đoạn code"
                        ).forEach { suggestion ->
                            AssistChip(
                                onClick = { inputText = suggestion },
                                label = { Text(suggestion, maxLines = 1) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
            ) {
                itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
                    val isLastAssistant = !stream.isStreaming &&
                        index == state.messages.lastIndex &&
                        message.role == "model"
                    MessageBubble(
                        role = message.role,
                        thought = message.thought,
                        content = message.content,
                        modelLabel = message.model,
                        isStreaming = false,
                        glassConfig = state.glass,
                        onRegenerate = if (isLastAssistant) {
                            { viewModel.regenerateLast() }
                        } else {
                            null
                        }
                    )
                }
                if (isCurrentStream) {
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(start = 10.dp, end = 7.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Nhắn tin cho OpenMini") },
                maxLines = 5,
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

            IconButton(
                enabled = isCurrentStream || (!stream.isStreaming && inputText.isNotBlank()),
                onClick = {
                    if (isCurrentStream) {
                        viewModel.stopStreaming()
                    } else if (inputText.isNotBlank()) {
                        val message = inputText
                        inputText = ""
                        viewModel.sendMessage(message)
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCurrentStream) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
            ) {
                Icon(
                    imageVector = if (isCurrentStream) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = if (isCurrentStream) "Dừng" else "Gửi",
                    tint = if (isCurrentStream) MaterialTheme.colorScheme.onError
                    else MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }

    if (showChatsDialog) {
        AlertDialog(
            onDismissRequest = { showChatsDialog = false },
            title = { Text("Cuộc trò chuyện") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.conversations.forEach { conversation ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.selectConversation(conversation.id)
                                    showChatsDialog = false
                                }
                                .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = conversation.title,
                                fontWeight = if (conversation.id == state.activeConversationId) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (conversation.id == state.activeConversationId) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.deleteConversation(conversation.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Xóa cuộc trò chuyện",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createNewConversation()
                        showChatsDialog = false
                    }
                ) { Text("Chat mới") }
            },
            dismissButton = {
                TextButton(onClick = { showChatsDialog = false }) { Text("Đóng") }
            }
        )
    }
}
