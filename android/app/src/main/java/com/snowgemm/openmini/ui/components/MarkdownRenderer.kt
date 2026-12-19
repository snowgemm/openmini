package com.snowgemm.openmini.ui.components

import android.app.AlertDialog
import android.content.ClipData
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.ByteArrayInputStream
import kotlinx.coroutines.launch

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Code(val language: String, val source: String, val complete: Boolean) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class ListItem(val text: String, val ordered: Boolean, val number: Int) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Table(val rows: List<List<String>>) : MarkdownBlock
}

private val headingPattern = Regex("""^ {0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
private val listPattern = Regex("""^\s*(?:(\d+)[.)]|([-+*]))\s+(.+)$""")
private val dividerPattern = Regex("""^\s*(?:-{3,}|\*{3,}|_{3,})\s*$""")
private val tableDividerPattern = Regex("""^\s*\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?\s*$""")
private val inlineTokenPattern = Regex("""(\*\*.+?\*\*|~~.+?~~|(?<!\*)\*[^*\n]+\*|`[^`\n]+`)""")

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split("|").map(String::trim)

private fun looksLikeHtml(source: String): Boolean {
    val value = source.trim()
    if (!value.startsWith("<") || !value.contains("</")) return false
    return Regex("""(?is)^<(?:!doctype\s+html|html|body|main|article|section|div|header|footer|nav|table|svg|form|button)\b""")
        .containsMatchIn(value)
}

private fun isBlockStart(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    return line.trimStart().startsWith("```") ||
        headingPattern.matches(line) ||
        dividerPattern.matches(line) ||
        line.trimStart().startsWith(">") ||
        listPattern.matches(line) ||
        (index + 1 < lines.size && line.contains("|") && tableDividerPattern.matches(lines[index + 1]))
}

private val protocolTagPattern = Regex(
    """(?i)</?(?:answer|final|response|assistant|analysis|output)\\s*>"""
)

private fun stripProtocolTags(source: String): String =
    protocolTagPattern.replace(source, "").trim()

private val codeSignalPattern = Regex(
    """(?i)(^\\s*(?:for|while|if|elif|else|def|class|import|from|return|plt\\.|np\\.|print\\(|const |let |var |fun |val |public |private |function )|=\\s*[^=]|\\.(?:plot|title|xlabel|ylabel|legend|show|close)\\s*\\()"""
)

private fun looksLikeUnfencedCode(lines: List<String>): Boolean {
    if (lines.size < 3) return false
    val nonBlank = lines.filter(String::isNotBlank)
    if (nonBlank.size < 3) return false
    val signals = nonBlank.count { codeSignalPattern.containsMatchIn(it) }
    val indented = nonBlank.count { it.startsWith("    ") || it.startsWith("\\t") }
    return signals >= 2 && (indented >= 2 || signals * 2 >= nonBlank.size)
}

private fun parseMarkdown(source: String): List<MarkdownBlock> {
    val cleanedSource = stripProtocolTags(source)
    val lines: List<String> = cleanedSource.lineSequence()
        .map { line -> line.removeSuffix(13.toChar().toString()) }
        .toList()
    val blocks = mutableListOf<MarkdownBlock>()
    var index = 0

    while (index < lines.size) {
        val line = lines[index]
        if (line.isBlank()) {
            index++
            continue
        }

        if (line.trimStart().startsWith("```")) {
            val language = line.trim().removePrefix("```").trim().lowercase().ifBlank { "code" }
            val code = StringBuilder()
            index++
            var complete = false
            while (index < lines.size) {
                if (lines[index].trim() == "```") {
                    complete = true
                    index++
                    break
                }
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[index])
                index++
            }
            blocks += MarkdownBlock.Code(language, code.toString(), complete)
            continue
        }

        val heading = headingPattern.matchEntire(line)
        if (heading != null) {
            blocks += MarkdownBlock.Heading(heading.groupValues[1].length, heading.groupValues[2])
            index++
            continue
        }

        if (dividerPattern.matches(line)) {
            blocks += MarkdownBlock.Divider
            index++
            continue
        }

        if (line.trimStart().startsWith(">")) {
            val quote = mutableListOf<String>()
            while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                quote += lines[index].trimStart().removePrefix(">").removePrefix(" ").trimEnd()
                index++
            }
            blocks += MarkdownBlock.Quote(quote.joinToString("\n"))
            continue
        }

        if (index + 1 < lines.size && line.contains("|") && tableDividerPattern.matches(lines[index + 1])) {
            val rows = mutableListOf(splitTableRow(line))
            index += 2
            while (index < lines.size && lines[index].contains("|") && lines[index].isNotBlank()) {
                rows += splitTableRow(lines[index])
                index++
            }
            blocks += MarkdownBlock.Table(rows)
            continue
        }

        val listMatch = listPattern.matchEntire(line)
        if (listMatch != null) {
            val ordered = listMatch.groupValues[1].isNotEmpty()
            var number = listMatch.groupValues[1].toIntOrNull() ?: 1
            while (index < lines.size) {
                val item = listPattern.matchEntire(lines[index]) ?: break
                val isOrdered = item.groupValues[1].isNotEmpty()
                if (isOrdered != ordered) break
                blocks += MarkdownBlock.ListItem(
                    text = item.groupValues[3],
                    ordered = ordered,
                    number = if (ordered) number++ else 0
                )
                index++
            }
            continue
        }

        val paragraph = mutableListOf<String>()
        while (index < lines.size && lines[index].isNotBlank() && !isBlockStart(lines, index)) {
            paragraph += lines[index]
            index++
        }
        if (paragraph.isEmpty()) {
            paragraph += lines[index]
            index++
        }
        val text = paragraph.joinToString("\n").trim()
        when {
            looksLikeHtml(text) -> blocks += MarkdownBlock.Code("html", text, complete = true)
            looksLikeUnfencedCode(paragraph) -> {
                val language = when {
                    paragraph.any { it.contains("plt.") || it.contains("np.") } -> "python"
                    paragraph.any { it.contains("console.log") || it.contains("const ") || it.contains("let ") } -> "javascript"
                    else -> "code"
                }
                blocks += MarkdownBlock.Code(language, text, complete = true)
            }
            else -> blocks += MarkdownBlock.Paragraph(text)
        }
    }
    return blocks
}

private fun formatInlineMarkdown(value: String, inlineCodeBackground: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    inlineTokenPattern.findAll(value).forEach { match ->
        if (match.range.first > cursor) append(value.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("*") && token.endsWith("*") -> {
                pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                append(token.substring(1, token.length - 1))
                pop()
            }
            token.startsWith("`") && token.endsWith("`") -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = inlineCodeBackground))
                append(token.substring(1, token.length - 1))
                pop()
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < value.length) append(value.substring(cursor))
}

@Composable
fun MarkdownMessageContent(
    content: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    val blocks = remember(content) { parseMarkdown(content) }
    val inlineCodeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 25.sp
                        2 -> 22.sp
                        3 -> 19.sp
                        4 -> 17.sp
                        else -> 15.sp
                    }
                    Text(
                        text = formatInlineMarkdown(block.text, inlineCodeBackground),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = size,
                        lineHeight = size * 1.35f,
                        fontWeight = FontWeight.Bold
                    )
                }
                is MarkdownBlock.Paragraph -> {
                    SelectionContainer {
                        Text(
                            text = formatInlineMarkdown(block.text, inlineCodeBackground),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp)
                        )
                    }
                }
                is MarkdownBlock.Code -> {
                    if (block.language in setOf("html", "htm", "xhtml") && block.complete) {
                        HtmlPreviewCard(block.source)
                    } else {
                        CodeBlockCard(block.language, block.source)
                    }
                }
                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            Modifier
                                .size(width = 3.dp, height = 38.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = formatInlineMarkdown(block.text, inlineCodeBackground),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                }
                is MarkdownBlock.ListItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (block.ordered) "${block.number}." else "•",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 9.dp)
                        )
                        Text(
                            text = formatInlineMarkdown(block.text, inlineCodeBackground),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                MarkdownBlock.Divider -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    )
                }
                is MarkdownBlock.Table -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(8.dp)
                    ) {
                        block.rows.forEachIndexed { rowIndex, row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { cell ->
                                    Text(
                                        text = formatInlineMarkdown(cell, inlineCodeBackground),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(vertical = 5.dp)
                                    )
                                }
                            }
                            if (rowIndex == 0) {
                                Box(
                                    Modifier.fillMaxWidth().height(1.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (isStreaming && content.isBlank()) {
            Text("...", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


private val syntaxTokenPattern = Regex("""(//[^\n]*|/\*[\s\S]*?\*/|<!--[\s\S]*?-->|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\b(?:class|object|interface|fun|val|var|const|let|function|return|if|else|when|for|while|do|try|catch|throw|new|this|super|import|package|public|private|protected|static|async|await|def|from|as|fn|mut|struct|enum|match|export|default|true|false|null|None|undefined)\b|\b\d+(?:\.\d+)?\b|</?[A-Za-z][^>]*>)""")

private fun highlightCode(source: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    syntaxTokenPattern.findAll(source).forEach { match ->
        if (match.range.first > cursor) append(source.substring(cursor, match.range.first))
        val token = match.value
        val color = when {
            token.startsWith("//") || token.startsWith("/*") || token.startsWith("<!--") ->
                Color(0xFF94A3B8)
            token.startsWith("\"") || token.startsWith("'") ->
                Color(0xFF86EFAC)
            token.startsWith("<") ->
                Color(0xFF7DD3FC)
            token.firstOrNull()?.isDigit() == true ->
                Color(0xFFFCD34D)
            else -> Color(0xFFC4B5FD)
        }
        pushStyle(SpanStyle(color = color))
        append(token)
        pop()
        cursor = match.range.last + 1
    }
    if (cursor < source.length) append(source.substring(cursor))
}

@Composable
private fun CodeBlockCard(language: String, source: String) {
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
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
            Text(language, style = MaterialTheme.typography.labelSmall, color = Color(0xFF93C5FD))
            TextButton(onClick = {
                clipboardScope.launch {
                    clipboard.setClipEntry(ClipData.newPlainText("Code", source).toClipEntry())
                }
            }) {
                Text("Sao chép", color = Color(0xFFCBD5E1))
            }
        }
        SelectionContainer {
            Text(
                text = highlightCode(source),
                color = Color(0xFFE2E8F0),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            )
        }
    }
}

@Composable
private fun HtmlPreviewCard(source: String) {
    var showEditor by remember(source) { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var editorText by remember(source) { mutableStateOf(source) }
    var activeSource by remember(source) { mutableStateOf(source) }
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("HTML Preview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { showEditor = !showEditor }) {
                    Text(if (showEditor) "Ẩn sửa" else "Chỉnh sửa")
                }
                TextButton(onClick = {
                    clipboardScope.launch {
                        clipboard.setClipEntry(ClipData.newPlainText("HTML", activeSource).toClipEntry())
                    }
                }) {
                    Text("Sao chép")
                }
                TextButton(onClick = { expanded = true }) {
                    Text("Mở rộng")
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
        ) {
            IsolatedHtmlWebView(activeSource, Modifier.fillMaxSize())
        }
        if (showEditor) {
            OutlinedTextField(
                value = editorText,
                onValueChange = { editorText = it },
                label = { Text("HTML, CSS và JavaScript") },
                minLines = 5,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth()
            )
            FilledTonalButton(
                onClick = {
                    activeSource = editorText
                    showEditor = false
                },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Cập nhật Preview")
            }
        }
    }

    if (expanded) {
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("HTML Preview", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { expanded = false }) { Text("Đóng") }
                    }
                    IsolatedHtmlWebView(activeSource, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun IsolatedHtmlWebView(source: String, modifier: Modifier = Modifier) {
    val html = remember(source) { createSandboxedHtmlDocument(source) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.WHITE)
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                settings.safeBrowsingEnabled = true
                setDownloadListener { _, _, _, _, _ -> }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        return request.url.host != "openmini.invalid"
                    }

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val scheme = request.url.scheme?.lowercase()
                        if (
                            scheme == "data" ||
                            scheme == "blob" ||
                            scheme == "about" ||
                            request.url.host == "openmini.invalid"
                        ) return null
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                        AlertDialog.Builder(view.context)
                            .setMessage(message.take(1000))
                            .setPositiveButton("OK") { _, _ -> result.confirm() }
                            .setOnCancelListener { result.cancel() }
                            .show()
                        return true
                    }

                    override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                        AlertDialog.Builder(view.context)
                            .setMessage(message.take(1000))
                            .setPositiveButton("Đồng ý") { _, _ -> result.confirm() }
                            .setNegativeButton("Hủy") { _, _ -> result.cancel() }
                            .setOnCancelListener { result.cancel() }
                            .show()
                        return true
                    }

                    override fun onJsPrompt(
                        view: WebView,
                        url: String,
                        message: String,
                        defaultValue: String,
                        result: JsPromptResult
                    ): Boolean {
                        result.cancel()
                        return true
                    }
                }
            }
        },
        update = { webView ->
            if (webView.tag != html) {
                webView.tag = html
                webView.loadDataWithBaseURL(
                    "https://openmini.invalid/",
                    html,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }
    )
}

private fun createSandboxedHtmlDocument(source: String): String {
    val securityMeta = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' data: blob:; style-src 'unsafe-inline' data:; img-src data: blob:; font-src data:; media-src data: blob:; connect-src 'none'; frame-src 'none'; child-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'; navigate-to 'none'">"""
    val viewportMeta = """<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">"""
    val headContent = """<meta charset="utf-8">$viewportMeta$securityMeta"""
    val trimmed = source.trim()
    val headTag = Regex("""(?i)<head\b[^>]*>""").find(trimmed)
    val htmlTag = Regex("""(?i)<html\b[^>]*>""").find(trimmed)

    return when {
        headTag != null -> trimmed.replaceRange(
            headTag.range.first,
            headTag.range.last + 1,
            "${headTag.value}$headContent"
        )
        htmlTag != null -> trimmed.replaceRange(
            htmlTag.range.first,
            htmlTag.range.last + 1,
            "${htmlTag.value}<head>$headContent</head>"
        )
        else -> "<!doctype html><html><head>$headContent</head><body>$trimmed</body></html>"
    }
}
