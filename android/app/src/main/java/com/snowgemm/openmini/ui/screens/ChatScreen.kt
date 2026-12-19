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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snowgemm.openmini.core.ConversationSummary
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.ui.components.MessageBubble
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.OpenMiniUiState
import com.snowgemm.openmini.ui.state.OpenMiniViewModel

private data class StarterPrompt(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val prompt: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: OpenMiniUiState,
    viewModel: OpenMiniViewModel,
    bottomBarInset: Dp
) {
    val stream by viewModel.streamingState.collectAsState()
    var inputText by remember { mutableStateOf("") }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }
    var renameConversationId by remember { mutableStateOf<String?>(null) }
    var renameTitle by remember { mutableStateOf("") }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val historySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filteredConversations = remember(state.conversations, historyQuery) {
        val query = historyQuery.trim()
        if (query.isEmpty()) state.conversations
        else state.conversations.filter { it.title.contains(query, ignoreCase = true) }
    }
    val renameTarget = state.conversations.firstOrNull { it.id == renameConversationId }
    val deleteTarget = state.conversations.firstOrNull { it.id == pendingDeleteId }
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

    LaunchedEffect(state.messages.size, stream.isStreaming, state.appearance.reduceMotion) {
        val total = state.messages.size + if (isCurrentStream) 1 else 0
        if (total > 0) {
            if (state.appearance.reduceMotion) listState.scrollToItem(total - 1)
            else listState.animateScrollToItem(total - 1)
        }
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
                onClick = { showHistorySheet = true },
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
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "OPENMINI  ·  ${state.generation.model}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Bạn muốn làm gì hôm nay?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (state.generation.apiKey.isBlank()) {
                            "Thêm API key trong Cài đặt để bắt đầu trò chuyện"
                        } else {
                            "Bắt đầu với một gợi ý hoặc nhập câu hỏi của bạn bên dưới."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(22.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        listOf(
                            StarterPrompt(
                                Icons.Rounded.AutoAwesome,
                                "Giải thích điều khó",
                                "Tìm hiểu một khái niệm mới",
                                "Giải thích giúp mình một khái niệm khó hiểu"
                            ),
                            StarterPrompt(
                                Icons.Rounded.Edit,
                                "Lên ý tưởng",
                                "Khơi gợi hướng đi cho dự án",
                                "Giúp mình lên ý tưởng cho một dự án"
                            ),
                            StarterPrompt(
                                Icons.Rounded.Search,
                                "Cải thiện đoạn code",
                                "Rà soát và đề xuất cách sửa",
                                "Rà soát và đề xuất cách cải thiện đoạn code này:"
                            )
                        ).forEach { suggestion ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlassSurface(
                                        config = state.glass.copy(
                                            tintAlpha = state.glass.tintAlpha * 0.44f,
                                            rimGlow = state.glass.rimGlow * 0.72f
                                        ),
                                        shape = RoundedCornerShape(18.dp),
                                        focusX = 0.14f,
                                        focusY = 0.08f,
                                        borderWidth = 0.75.dp
                                    )
                                    .clickable(enabled = state.generation.apiKey.isNotBlank()) {
                                        inputText = suggestion.prompt
                                    },
                                shape = RoundedCornerShape(18.dp),
                                color = Color.Transparent,
                                tonalElevation = 0.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        modifier = Modifier.size(38.dp),
                                        shape = RoundedCornerShape(13.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = suggestion.icon,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = suggestion.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = suggestion.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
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
                        appearance = state.appearance,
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
                            thought = stream.thought.ifBlank {
                                when {
                                    stream.isThinking -> "thinking"
                                    stream.isStreaming -> "answering"
                                    else -> ""
                                }
                            },
                            content = stream.text,
                            modelLabel = state.generation.model,
                            isStreaming = true,
                            glassConfig = state.glass,
                            appearance = state.appearance
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .liquidGlassSurface(
                    config = state.glass.copy(tintAlpha = state.glass.tintAlpha * 0.9f),
                    shape = RoundedCornerShape(26.dp),
                    borderWidth = 1.dp
                )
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

    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = historySheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.84f)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lịch sử chat",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${state.conversations.size} cuộc trò chuyện",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.createNewConversation()
                            showHistorySheet = false
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Text(" Mới")
                    }
                }

                OutlinedTextField(
                    value = historyQuery,
                    onValueChange = { historyQuery = it },
                    singleLine = true,
                    placeholder = { Text("Tìm cuộc trò chuyện") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    if (filteredConversations.isEmpty()) {
                        item(key = "history_empty") {
                            Text(
                                text = "Không tìm thấy cuộc trò chuyện phù hợp.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        }
                    } else {
                        items(filteredConversations, key = { it.id }) { conversation ->
                            ConversationHistoryItem(
                                conversation = conversation,
                                selected = conversation.id == state.activeConversationId,
                                onSelect = {
                                    viewModel.selectConversation(conversation.id)
                                    showHistorySheet = false
                                },
                                onRename = {
                                    renameTitle = conversation.title
                                    renameConversationId = conversation.id
                                },
                                onDelete = { pendingDeleteId = conversation.id }
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { conversation ->
        AlertDialog(
            onDismissRequest = { renameConversationId = null },
            title = { Text("Đổi tên cuộc trò chuyện") },
            text = {
                OutlinedTextField(
                    value = renameTitle,
                    onValueChange = { renameTitle = it },
                    singleLine = true,
                    label = { Text("Tên cuộc trò chuyện") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameTitle.isNotBlank() &&
                        renameTitle.trim() != conversation.title,
                    onClick = {
                        viewModel.renameConversation(conversation.id, renameTitle)
                        renameConversationId = null
                    }
                ) { Text("Lưu tên") }
            },
            dismissButton = {
                TextButton(onClick = { renameConversationId = null }) { Text("Hủy") }
            }
        )
    }

    deleteTarget?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Xóa cuộc trò chuyện?") },
            text = { Text("“${conversation.title}” và các tin nhắn bên trong sẽ bị xóa.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteConversation(conversation.id)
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
private fun ConversationHistoryItem(
    conversation: ConversationSummary,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
            )
            .clickable(onClick = onSelect)
            .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conversation.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${conversation.messageCount} tin nhắn",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRename, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = "Đổi tên cuộc trò chuyện",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Xóa cuộc trò chuyện",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
