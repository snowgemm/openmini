package com.snowgemm.openmini.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.ChatAppearanceConfig
import com.snowgemm.openmini.ui.state.ChatLayoutMode

private sealed interface ContentBlock {
    data class TextBlock(val text: String) : ContentBlock
    data class CodeBlock(val language: String, val code: String) : ContentBlock
}

private val CODE_BLOCK_REGEX = Regex("""```([a-zA-Z0-9_+\-#.]*)\n?([\s\S]*?)```""")
private val INLINE_TOKEN_REGEX = Regex("""(\*\*[^*]+\*\*|`[^`]+`)""")

private fun splitMarkdownBlocks(raw: String): List<ContentBlock> {
    if (!raw.contains("```")) return listOf(ContentBlock.TextBlock(raw))
    val blocks = mutableListOf<ContentBlock>()
    var cursor = 0
    for (match in CODE_BLOCK_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            val before = raw.substring(cursor, match.range.first).trim()
            if (before.isNotEmpty()) blocks.add(ContentBlock.TextBlock(before))
        }
        val lang = match.groupValues[1].ifBlank { "code" }
        val code = match.groupValues[2].trimEnd()
        blocks.add(ContentBlock.CodeBlock(lang, code))
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        val tail = raw.substring(cursor).trim()
        if (tail.isNotEmpty()) blocks.add(ContentBlock.TextBlock(tail))
    }
    return blocks
}

private fun formatInlineMarkdown(text: String, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var idx = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        if (match.range.first > idx) {
            append(text.substring(idx, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("`") && token.endsWith("`") -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg))
                append(token.substring(1, token.length - 1))
                pop()
            }
            else -> append(token)
        }
        idx = match.range.last + 1
    }
    if (idx < text.length) {
        append(text.substring(idx))
    }
}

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
    val clipboard = LocalClipboardManager.current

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
                                        tintAlpha = (glassConfig.tintAlpha * 0.58f).coerceIn(0.12f, 0.52f),
                                        rimGlow = (glassConfig.rimGlow * 0.8f).coerceAtMost(1f)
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
                if (thought.isNotBlank()) {
                    ThinkingCard(
                        thoughtText = thought,
                        isLive = isStreaming && content.isBlank(),
                        glassConfig = glassConfig,
                        appearance = appearance
                    )
                    Spacer(Modifier.height(10.dp))
                }

                val displayText = content.ifBlank { if (isStreaming) "..." else "" }
                val blocks = remember(displayText) { splitMarkdownBlocks(displayText) }
                val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    blocks.forEach { block ->
                        when (block) {
                            is ContentBlock.TextBlock -> {
                                SelectionContainer {
                                    Text(
                                        text = formatInlineMarkdown(block.text, inlineCodeBg),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp)
                                    )
                                }
                            }
                            is ContentBlock.CodeBlock -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF0A0F1D))
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = block.language,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF93C5FD)
                                        )
                                        IconButton(
                                            onClick = { clipboard.setText(AnnotatedString(block.code)) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Sao chép code",
                                                tint = Color(0xFFCBD5E1),
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                    SelectionContainer {
                                        Text(
                                            text = block.code,
                                            color = Color(0xFFE2E8F0),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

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
                                IconButton(
                                    onClick = onRegenerate,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Tạo lại",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(content)) },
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
