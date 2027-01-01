package com.example.presentmate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal enum class TableAlignment {
    LEFT, CENTER, RIGHT
}

internal sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
    data class UnorderedListItem(val indentLevel: Int, val text: String) : MarkdownBlock()
    data class OrderedListItem(val indentLevel: Int, val number: Int, val text: String) : MarkdownBlock()
    data class BlockQuote(val text: String) : MarkdownBlock()
    data object HorizontalRule : MarkdownBlock()
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlignment>,
        val rows: List<List<String>>
    ) : MarkdownBlock()
}

private val FENCE_OPEN_REGEX = Regex("""^\s*(`{3,}|~{3,})\s*([^\s`~]*)\s*$""")
private val HR_REGEX = Regex("""^\s{0,3}(?:([-*_])(?:\s*\1){2,})\s*$""")
private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+?)(?:\s+#+)?\s*$""")
private val BLOCKQUOTE_REGEX = Regex("""^\s{0,3}>\s?(.*)$""")
private val UNORDERED_LIST_REGEX = Regex("""^([ \t]*)([-*+•])\s+(.+)$""")
private val ORDERED_LIST_REGEX = Regex("""^([ \t]*)(\d{1,9})[.)]\s+(.+)$""")
private val SEPARATOR_CELL_REGEX = Regex("""^:?-{1,}:?$""")

private const val ESCAPABLE_CHARS = """\`*_{}[]()#+-.!~|"""
private const val URL_ANNOTATION_TAG = "URL"

internal fun isValidHttpUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
}

internal fun splitTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith('|')) {
        trimmed = trimmed.substring(1)
    }
    if (trimmed.endsWith('|') && !isEscaped(trimmed, trimmed.lastIndex)) {
        trimmed = trimmed.substring(0, trimmed.length - 1)
    }

    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var i = 0
    while (i < trimmed.length) {
        val ch = trimmed[i]
        if (ch == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
            current.append('|')
            i += 2
        } else if (ch == '|') {
            cells.add(current.toString().trim())
            current.setLength(0)
            i++
        } else {
            current.append(ch)
            i++
        }
    }
    cells.add(current.toString().trim())
    return cells
}

private fun isEscaped(text: String, index: Int): Boolean {
    var backslashes = 0
    var i = index - 1
    while (i >= 0 && text[i] == '\\') {
        backslashes++
        i--
    }
    return backslashes % 2 == 1
}

private fun parseTableSeparator(line: String, expectedCols: Int): List<TableAlignment>? {
    if (!line.contains('|')) return null
    val cells = splitTableRow(line)
    if (cells.isEmpty() || cells.size != expectedCols) return null
    val alignments = mutableListOf<TableAlignment>()
    for (cell in cells) {
        if (!SEPARATOR_CELL_REGEX.matches(cell)) return null
        val alignment = when {
            cell.startsWith(':') && cell.endsWith(':') -> TableAlignment.CENTER
            cell.endsWith(':') -> TableAlignment.RIGHT
            else -> TableAlignment.LEFT
        }
        alignments.add(alignment)
    }
    return alignments
}

private fun isTableStart(lines: List<String>, index: Int): Boolean {
    if (index + 1 >= lines.size) return false
    val headerLine = lines[index]
    val sepLine = lines[index + 1]
    if (!headerLine.contains('|') || !sepLine.contains('|')) return false
    val headers = splitTableRow(headerLine)
    if (headers.isEmpty()) return false
    return parseTableSeparator(sepLine, headers.size) != null
}

private fun isBlockStart(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    if (line.isBlank()) return true
    if (FENCE_OPEN_REGEX.matches(line)) return true
    if (HR_REGEX.matches(line)) return true
    if (HEADING_REGEX.matches(line)) return true
    if (BLOCKQUOTE_REGEX.matches(line)) return true
    if (UNORDERED_LIST_REGEX.matches(line)) return true
    if (ORDERED_LIST_REGEX.matches(line)) return true
    if (isTableStart(lines, index)) return true
    return false
}

private fun computeIndentLevel(leadingWhitespace: String): Int {
    val expanded = leadingWhitespace.replace("\t", "  ")
    return expanded.length / 2
}

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]

        if (line.isBlank()) {
            i++
            continue
        }

        // Fenced code block (handles unclosed trailing fence gracefully)
        val fenceMatch = FENCE_OPEN_REGEX.matchEntire(line)
        if (fenceMatch != null) {
            val fence = fenceMatch.groupValues[1]
            val fenceChar = fence[0]
            val fenceLen = fence.length
            val language = fenceMatch.groupValues[2].trim()
            val closeRegex = Regex("""^\s*${Regex.escape(fenceChar.toString())}{$fenceLen,}\s*$""")
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !closeRegex.matches(lines[i])) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) {
                i++ // consume closing fence
            }
            blocks.add(MarkdownBlock.CodeBlock(language = language, code = codeLines.joinToString("\n")))
            continue
        }

        // Horizontal rule (checked before list items so --- / * * * aren't misread)
        if (HR_REGEX.matches(line)) {
            blocks.add(MarkdownBlock.HorizontalRule)
            i++
            continue
        }

        // Heading (#..######)
        val headingMatch = HEADING_REGEX.matchEntire(line)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length.coerceIn(1, 6)
            val text = headingMatch.groupValues[2].trim()
            blocks.add(MarkdownBlock.Heading(level = level, text = text))
            i++
            continue
        }

        // Table (header + separator + body rows)
        if (isTableStart(lines, i)) {
            val headers = splitTableRow(line)
            val alignments = parseTableSeparator(lines[i + 1], headers.size)!!
            val rows = mutableListOf<List<String>>()
            i += 2
            while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                val rawCells = splitTableRow(lines[i])
                val normalized = List(headers.size) { col -> rawCells.getOrElse(col) { "" } }
                rows.add(normalized)
                i++
            }
            blocks.add(MarkdownBlock.Table(headers = headers, alignments = alignments, rows = rows))
            continue
        }

        // Blockquote (merge consecutive > lines)
        val quoteMatch = BLOCKQUOTE_REGEX.matchEntire(line)
        if (quoteMatch != null) {
            val quoteLines = mutableListOf(quoteMatch.groupValues[1])
            i++
            while (i < lines.size) {
                val nextQuote = BLOCKQUOTE_REGEX.matchEntire(lines[i]) ?: break
                quoteLines.add(nextQuote.groupValues[1])
                i++
            }
            blocks.add(MarkdownBlock.BlockQuote(quoteLines.joinToString("\n")))
            continue
        }

        // Unordered list item
        val unorderedMatch = UNORDERED_LIST_REGEX.matchEntire(line)
        if (unorderedMatch != null) {
            val indentLevel = computeIndentLevel(unorderedMatch.groupValues[1])
            val text = unorderedMatch.groupValues[3].trim()
            blocks.add(MarkdownBlock.UnorderedListItem(indentLevel = indentLevel, text = text))
            i++
            continue
        }

        // Ordered list item
        val orderedMatch = ORDERED_LIST_REGEX.matchEntire(line)
        if (orderedMatch != null) {
            val indentLevel = computeIndentLevel(orderedMatch.groupValues[1])
            val number = orderedMatch.groupValues[2].toIntOrNull() ?: 1
            val text = orderedMatch.groupValues[3].trim()
            blocks.add(MarkdownBlock.OrderedListItem(indentLevel = indentLevel, number = number, text = text))
            i++
            continue
        }

        // Paragraph (accumulate consecutive non-block lines)
        val paragraphLines = mutableListOf(line)
        i++
        while (i < lines.size && !isBlockStart(lines, i)) {
            paragraphLines.add(lines[i])
            i++
        }
        blocks.add(MarkdownBlock.Paragraph(paragraphLines.joinToString("\n")))
    }

    return blocks
}

@Composable
fun MarkdownText(
    content: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    val blocks = remember(content) { parseMarkdownBlocks(content) }
    val codeBgColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val (style, headingColor) = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold) to color
                        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) to color
                        3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold) to color
                        4 -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold) to color
                        5 -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold) to color
                        else -> MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold) to color.copy(alpha = 0.85f)
                    }
                    InlineMarkdownText(
                        text = block.text,
                        style = style.copy(color = headingColor),
                        linkColor = linkColor,
                        codeBgColor = codeBgColor,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp)
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    InlineMarkdownText(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = color,
                            lineHeight = 20.sp
                        ),
                        linkColor = linkColor,
                        codeBgColor = codeBgColor
                    )
                }

                is MarkdownBlock.CodeBlock -> {
                    MarkdownCodeBlock(
                        language = block.language,
                        code = block.code
                    )
                }

                is MarkdownBlock.UnorderedListItem -> {
                    val bullet = when (block.indentLevel) {
                        0 -> "•"
                        1 -> "◦"
                        else -> "▪"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 16).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                lineHeight = 20.sp
                            ),
                            color = linkColor,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = color,
                                lineHeight = 20.sp
                            ),
                            linkColor = linkColor,
                            codeBgColor = codeBgColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.OrderedListItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 16).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${block.number}.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 20.sp
                            ),
                            color = linkColor,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = color,
                                lineHeight = 20.sp
                            ),
                            linkColor = linkColor,
                            codeBgColor = codeBgColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    val quoteBg = linkColor.copy(alpha = 0.08f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                            .background(quoteBg)
                            .drawBehind {
                                drawRect(
                                    color = linkColor,
                                    size = Size(3.dp.toPx(), size.height)
                                )
                            }
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        InlineMarkdownText(
                            text = block.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = color.copy(alpha = 0.9f),
                                fontStyle = FontStyle.Italic,
                                lineHeight = 20.sp
                            ),
                            linkColor = linkColor,
                            codeBgColor = codeBgColor
                        )
                    }
                }

                MarkdownBlock.HorizontalRule -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }

                is MarkdownBlock.Table -> {
                    MarkdownTable(
                        table = block,
                        color = color,
                        linkColor = linkColor,
                        codeBgColor = codeBgColor
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlock(
    language: String,
    code: String
) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            clipboardManager.setText(AnnotatedString(code))
                            copied = true
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = if (copied) "Copied" else "Copy code",
                        tint = if (copied) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copied) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            SelectionContainer {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun MarkdownTable(
    table: MarkdownBlock.Table,
    color: Color,
    linkColor: Color,
    codeBgColor: Color
) {
    val columnWidths = remember(table) {
        table.headers.indices.map { col ->
            val maxLen = maxOf(
                table.headers[col].length,
                table.rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0
            )
            (maxLen * 8 + 28).coerceIn(84, 220).dp
        }
    }
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val headerBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    val zebraBg = MaterialTheme.colorScheme.surfaceContainerLow

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
        ) {
            // Header row
            Row(modifier = Modifier.background(headerBg)) {
                table.headers.forEachIndexed { colIndex, headerText ->
                    val textAlign = table.alignments.getOrElse(colIndex) { TableAlignment.LEFT }.toTextAlign()
                    Box(
                        modifier = Modifier
                            .width(columnWidths[colIndex])
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        InlineMarkdownText(
                            text = headerText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                textAlign = textAlign
                            ),
                            linkColor = linkColor,
                            codeBgColor = codeBgColor,
                            modifier = Modifier.fillMaxWidth(),
                            fillWidth = true
                        )
                    }
                }
            }

            // Body rows
            table.rows.forEachIndexed { rowIndex, row ->
                HorizontalDivider(thickness = 0.5.dp, color = borderColor)
                val rowBg = if (rowIndex % 2 == 1) zebraBg else Color.Transparent
                Row(modifier = Modifier.background(rowBg)) {
                    table.headers.indices.forEach { colIndex ->
                        val cellText = row.getOrElse(colIndex) { "" }
                        val textAlign = table.alignments.getOrElse(colIndex) { TableAlignment.LEFT }.toTextAlign()
                        Box(
                            modifier = Modifier
                                .width(columnWidths[colIndex])
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            InlineMarkdownText(
                                text = cellText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = color,
                                    lineHeight = 18.sp,
                                    textAlign = textAlign
                                ),
                                linkColor = linkColor,
                                codeBgColor = codeBgColor,
                                modifier = Modifier.fillMaxWidth(),
                                fillWidth = true
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun TableAlignment.toTextAlign(): TextAlign = when (this) {
    TableAlignment.LEFT -> TextAlign.Start
    TableAlignment.CENTER -> TextAlign.Center
    TableAlignment.RIGHT -> TextAlign.End
}

@Composable
private fun InlineMarkdownText(
    text: String,
    style: TextStyle,
    linkColor: Color,
    codeBgColor: Color,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false
) {
    val uriHandler = LocalUriHandler.current
    val annotated = remember(text, linkColor, codeBgColor) {
        buildInlineMarkdown(text = text, linkColor = linkColor, codeBgColor = codeBgColor)
    }
    val hasLinks = remember(annotated) {
        annotated.getStringAnnotations(tag = URL_ANNOTATION_TAG, start = 0, end = annotated.length).isNotEmpty()
    }
    val textFillModifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier

    if (hasLinks) {
        var layoutResult by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = annotated,
            style = style,
            onTextLayout = { layoutResult = it },
            modifier = modifier.then(textFillModifier).pointerInput(annotated) {
                detectTapGestures { pos ->
                    val layout = layoutResult ?: return@detectTapGestures
                    val offset = layout.getOffsetForPosition(pos)
                    val url = annotated
                        .getStringAnnotations(tag = URL_ANNOTATION_TAG, start = offset, end = offset)
                        .firstOrNull()
                        ?.item
                        ?: return@detectTapGestures
                    if (isValidHttpUrl(url)) {
                        try {
                            uriHandler.openUri(url)
                        } catch (_: Exception) {
                            // No activity/browser available to open URL
                        }
                    }
                }
            }
        )
    } else {
        SelectionContainer(modifier = modifier) {
            Text(
                text = annotated,
                style = style,
                modifier = textFillModifier
            )
        }
    }
}

private fun buildInlineMarkdown(
    text: String,
    linkColor: Color,
    codeBgColor: Color
): AnnotatedString = buildAnnotatedString {
    appendInlineMarkdown(text, linkColor, codeBgColor)
}

private fun isWordChar(ch: Char?): Boolean = ch != null && (ch.isLetterOrDigit() || ch == '_')

private fun countRun(text: String, start: Int, ch: Char): Int {
    var count = 0
    while (start + count < text.length && text[start + count] == ch) {
        count++
    }
    return count
}

private fun findClosingDelimiter(
    text: String,
    startIndex: Int,
    delimiterChar: Char,
    delimiterLen: Int,
    requireWordBoundary: Boolean
): Int {
    if (startIndex >= text.length) return -1
    if (text[startIndex].isWhitespace()) return -1

    var i = startIndex
    while (i < text.length) {
        val ch = text[i]
        if (ch == '\\' && i + 1 < text.length) {
            i += 2
            continue
        }
        if (ch == '`') {
            val tickLen = countRun(text, i, '`')
            val closeTick = text.indexOf("`".repeat(tickLen), startIndex = i + tickLen)
            if (closeTick != -1) {
                i = closeTick + tickLen
                continue
            }
        }
        if (ch == delimiterChar) {
            val runLen = countRun(text, i, delimiterChar)
            val prevChar = if (i > 0) text[i - 1] else null
            val candidateIndex = when {
                delimiterLen == 1 && runLen % 2 == 1 -> i + runLen - 1
                delimiterLen == 2 && runLen >= 2 -> i + runLen - 2
                delimiterLen == 3 && runLen >= 3 -> i + runLen - 3
                else -> -1
            }
            if (candidateIndex != -1 && candidateIndex > startIndex && !prevChar!!.isWhitespace()) {
                val afterIdx = candidateIndex + delimiterLen
                val afterChar = if (afterIdx < text.length) text[afterIdx] else null
                if (!requireWordBoundary || !isWordChar(afterChar)) {
                    return candidateIndex
                }
            }
            i += runLen
            continue
        }
        i++
    }
    return -1
}

private fun findClosingBracket(text: String, openIndex: Int): Int {
    var depth = 0
    var i = openIndex
    while (i < text.length) {
        val ch = text[i]
        if (ch == '\\' && i + 1 < text.length) {
            i += 2
            continue
        }
        if (ch == '[') {
            depth++
        } else if (ch == ']') {
            depth--
            if (depth == 0) return i
        }
        i++
    }
    return -1
}

private fun findClosingParen(text: String, openIndex: Int): Int {
    var depth = 0
    var i = openIndex
    while (i < text.length) {
        val ch = text[i]
        if (ch == '\\' && i + 1 < text.length) {
            i += 2
            continue
        }
        if (ch == '(') {
            depth++
        } else if (ch == ')') {
            depth--
            if (depth == 0) return i
        }
        i++
    }
    return -1
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    linkColor: Color,
    codeBgColor: Color
) {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        val prevChar = if (i > 0) text[i - 1] else null

        // Escaped character
        if (ch == '\\' && i + 1 < text.length && ESCAPABLE_CHARS.contains(text[i + 1])) {
            append(text[i + 1])
            i += 2
            continue
        }

        // Inline code (`code` or ``code``)
        if (ch == '`') {
            val tickLen = countRun(text, i, '`')
            val closeTick = text.indexOf("`".repeat(tickLen), startIndex = i + tickLen)
            if (closeTick != -1) {
                val rawCode = text.substring(i + tickLen, closeTick)
                val codeContent = if (rawCode.length >= 2 && rawCode.startsWith(' ') && rawCode.endsWith(' ')) {
                    rawCode.substring(1, rawCode.length - 1)
                } else {
                    rawCode
                }
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBgColor,
                        fontSize = 0.92.em
                    )
                )
                append(codeContent)
                pop()
                i = closeTick + tickLen
                continue
            }
            append(ch)
            i++
            continue
        }

        // Markdown link [label](url)
        if (ch == '[') {
            val closeBracket = findClosingBracket(text, i)
            if (closeBracket != -1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                val closeParen = findClosingParen(text, closeBracket + 1)
                if (closeParen != -1) {
                    val label = text.substring(i + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (isValidHttpUrl(url)) {
                        pushStringAnnotation(tag = URL_ANNOTATION_TAG, annotation = url)
                        pushStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline
                            )
                        )
                        appendInlineMarkdown(label, linkColor, codeBgColor)
                        pop()
                        pop()
                    } else {
                        appendInlineMarkdown(label, linkColor, codeBgColor)
                    }
                    i = closeParen + 1
                    continue
                }
            }
            append(ch)
            i++
            continue
        }

        // Strikethrough ~~text~~
        if (ch == '~' && text.startsWith("~~", i)) {
            val closeIdx = findClosingDelimiter(text, i + 2, '~', 2, requireWordBoundary = false)
            if (closeIdx != -1) {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInlineMarkdown(text.substring(i + 2, closeIdx), linkColor, codeBgColor)
                pop()
                i = closeIdx + 2
                continue
            }
            append("~~")
            i += 2
            continue
        }

        // Bold + Italic / Bold / Italic with * or _
        if (ch == '*' || ch == '_') {
            val requireWordBoundary = ch == '_'
            if (requireWordBoundary && isWordChar(prevChar)) {
                append(ch)
                i++
                continue
            }

            val runLen = countRun(text, i, ch)
            if (runLen >= 3) {
                val closeIdx = findClosingDelimiter(text, i + 3, ch, 3, requireWordBoundary)
                if (closeIdx != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                    appendInlineMarkdown(text.substring(i + 3, closeIdx), linkColor, codeBgColor)
                    pop()
                    i = closeIdx + 3
                    continue
                }
            }
            if (runLen >= 2) {
                val closeIdx = findClosingDelimiter(text, i + 2, ch, 2, requireWordBoundary)
                if (closeIdx != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    appendInlineMarkdown(text.substring(i + 2, closeIdx), linkColor, codeBgColor)
                    pop()
                    i = closeIdx + 2
                    continue
                }
            }
            if (runLen == 1) {
                val closeIdx = findClosingDelimiter(text, i + 1, ch, 1, requireWordBoundary)
                if (closeIdx != -1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineMarkdown(text.substring(i + 1, closeIdx), linkColor, codeBgColor)
                    pop()
                    i = closeIdx + 1
                    continue
                }
            }

            append(ch)
            i++
            continue
        }

        // Auto-link plain http:// or https:// URLs
        if ((prevChar == null || !prevChar.isLetterOrDigit()) &&
            (text.startsWith("https://", i, ignoreCase = true) ||
                text.startsWith("http://", i, ignoreCase = true))
        ) {
            var end = i
            while (end < text.length && !text[end].isWhitespace()) {
                end++
            }
            var rawUrl = text.substring(i, end)
            var trailing = ""
            while (rawUrl.isNotEmpty() && rawUrl.last() in listOf('.', ',', ';', ':', '!', '?')) {
                trailing = rawUrl.last() + trailing
                rawUrl = rawUrl.dropLast(1)
            }
            while (rawUrl.endsWith(')') && rawUrl.count { it == ')' } > rawUrl.count { it == '(' }) {
                trailing = ')' + trailing
                rawUrl = rawUrl.dropLast(1)
            }
            while (rawUrl.endsWith(']') && rawUrl.count { it == ']' } > rawUrl.count { it == '[' }) {
                trailing = ']' + trailing
                rawUrl = rawUrl.dropLast(1)
            }
            if (isValidHttpUrl(rawUrl) && rawUrl.length > 8) {
                pushStringAnnotation(tag = URL_ANNOTATION_TAG, annotation = rawUrl)
                pushStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline
                    )
                )
                append(rawUrl)
                pop()
                pop()
                append(trailing)
                i = end
                continue
            }
        }

        append(ch)
        i++
    }
}
