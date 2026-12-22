package com.ujwal.colai.feature.arena

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ujwal.colai.core.ui.components.CupertinoActivityIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private sealed interface MarkdownBlock {
    data class TextBlock(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class ImageBlock(val alt: String, val url: String) : MarkdownBlock
    data class TableBlock(val rows: List<List<String>>) : MarkdownBlock
}

private object ArenaImageCache {
    private val cache = LruCache<String, Bitmap>(24)

    fun get(url: String): Bitmap? = cache.get(url)

    suspend fun load(url: String): Bitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (url.startsWith("data:image/")) {
                return@withContext decodeDataUrl(url)?.also { bmp ->
                    cache.put(url, bmp)
                }
            }
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ColAI")
                }
                if (connection.responseCode !in 200..299) return@withContext null
                val bytes = connection.inputStream.use { it.readBytes() }
                decodeBoundedBytes(bytes)?.also { bmp ->
                    cache.put(url, bmp)
                }
            } catch (_: Exception) {
                null
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun decodeDataUrl(dataUrl: String): Bitmap? {
        val commaIdx = dataUrl.indexOf(',')
        if (commaIdx <= 0) return null
        val header = dataUrl.substring(0, commaIdx)
        if (!header.contains(";base64", ignoreCase = true)) return null
        return try {
            val bytes = Base64.decode(dataUrl.substring(commaIdx + 1), Base64.DEFAULT)
            decodeBoundedBytes(bytes)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBoundedBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1280 || bounds.outHeight / sampleSize > 1280) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }
}

private val IMAGE_LINE_REGEX = Regex("""^!\[([^\]]*)\]\(((?:https?://|data:image/)[^)\s]+)\)$""")
private val TABLE_SEPARATOR_REGEX = Regex("""^\|?(\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?$""")

/**
 * Lightweight Compose Markdown renderer tailored for streaming AI responses.
 * Supports code blocks with copy, inline images with full-screen zoom, tables,
 * headings, bullet items, bold text, and inline code.
 */
@Composable
fun ArenaMarkdownText(
    markdown: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val textColor = if (isDark) Color(0xFFECECF1) else Color(0xFF18181B)
    val codeInlineBg = if (isDark) Color(0xFF2B2D36) else Color(0xFFEDEAE2)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.CodeBlock -> ArenaCodeBlock(block = block, isDark = isDark)
                is MarkdownBlock.ImageBlock -> ArenaImageBlock(block = block, isDark = isDark)
                is MarkdownBlock.TableBlock -> ArenaTableBlock(block = block, isDark = isDark)
                is MarkdownBlock.TextBlock -> {
                    block.lines.forEach { line ->
                        val trimmed = line.trimStart()
                        when {
                            trimmed.startsWith("### ") -> {
                                Text(
                                    text = buildInlineAnnotated(trimmed.removePrefix("### "), codeInlineBg),
                                    color = textColor,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 20.sp
                                )
                            }
                            trimmed.startsWith("## ") -> {
                                Text(
                                    text = buildInlineAnnotated(trimmed.removePrefix("## "), codeInlineBg),
                                    color = textColor,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 21.sp
                                )
                            }
                            trimmed.startsWith("# ") -> {
                                Text(
                                    text = buildInlineAnnotated(trimmed.removePrefix("# "), codeInlineBg),
                                    color = textColor,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 23.sp
                                )
                            }
                            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "• ",
                                        color = textColor.copy(alpha = 0.7f),
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp
                                    )
                                    Text(
                                        text = buildInlineAnnotated(trimmed.drop(2), codeInlineBg),
                                        color = textColor,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            trimmed.isNotEmpty() -> {
                                Text(
                                    text = buildInlineAnnotated(line, codeInlineBg),
                                    color = textColor,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                )
                            }
                            else -> Spacer(modifier = Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaImageBlock(block: MarkdownBlock.ImageBlock, isDark: Boolean) {
    var zoomOpen by remember { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = ArenaImageCache.get(block.url), block.url) {
        if (value == null) {
            value = ArenaImageCache.load(block.url)
        }
    }
    val placeholderBg = if (isDark) Color(0xFF1F2128) else Color(0xFFF2F2F7)
    val border = if (isDark) Color(0xFF2C2D35) else Color(0xFFE5E5EA)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(placeholderBg)
            .border(0.5.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = bitmap != null) { zoomOpen = true },
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null) {
            val ratio = (loaded.width.toFloat() / loaded.height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.2f)
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = block.alt.ifBlank { "AI response image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .heightIn(max = 260.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CupertinoActivityIndicator(
                    radius = 10.dp,
                    color = if (isDark) Color.White else Color.Black
                )
            }
        }
    }

    if (zoomOpen && bitmap != null) {
        Dialog(
            onDismissRequest = { zoomOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { zoomOpen = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = block.alt.ifBlank { "AI response image" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                )
                IconButton(
                    onClick = { zoomOpen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(20.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close image",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArenaTableBlock(block: MarkdownBlock.TableBlock, isDark: Boolean) {
    if (block.rows.isEmpty()) return
    val bg = if (isDark) Color(0xFF14151B) else Color(0xFFFBF9F5)
    val headerBg = if (isDark) Color(0xFF1E2028) else Color(0xFFF0EDE5)
    val border = if (isDark) Color(0xFF2C2D35) else Color(0xFFE0DDD4)
    val textColor = if (isDark) Color(0xFFEBEBF0) else Color(0xFF1C1C1E)
    val colCount = block.rows.maxOf { it.size }.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(10.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        block.rows.forEachIndexed { rowIdx, cells ->
            if (rowIdx > 0) {
                HorizontalDivider(color = border, thickness = 0.5.dp)
            }
            Row(
                modifier = Modifier
                    .background(if (rowIdx == 0) headerBg else Color.Transparent)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                for (c in 0 until colCount) {
                    val cellText = cells.getOrNull(c).orEmpty()
                    Text(
                        text = cellText,
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (rowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                        lineHeight = 17.sp,
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArenaCodeBlock(block: MarkdownBlock.CodeBlock, isDark: Boolean) {
    val context = LocalContext.current
    val bg = if (isDark) Color(0xFF121318) else Color(0xFFF7F5EF)
    val border = if (isDark) Color(0xFF2B2D36) else Color(0xFFE0DDD4)
    val labelColor = if (isDark) Color(0xFF9899A2) else Color(0xFF6E6D68)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(0.5.dp, border, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isDark) Color(0xFF1A1C23) else Color(0xFFEDEAE2))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = block.language.ifBlank { "code" },
                color = labelColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            IconButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("ColAI Code", block.code))
                },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy code",
                    tint = labelColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            Text(
                text = block.code,
                color = if (isDark) Color(0xFFD6E4FF) else Color(0xFF1C1C1E),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
    val lines = input.lines()
    val result = mutableListOf<MarkdownBlock>()
    val textBuffer = mutableListOf<String>()
    val codeBuffer = mutableListOf<String>()
    val tableBuffer = mutableListOf<List<String>>()
    var inCode = false
    var codeLang = ""

    fun flushText() {
        if (textBuffer.isNotEmpty()) {
            result.add(MarkdownBlock.TextBlock(textBuffer.toList()))
            textBuffer.clear()
        }
    }

    fun flushTable() {
        if (tableBuffer.isNotEmpty()) {
            result.add(MarkdownBlock.TableBlock(tableBuffer.toList()))
            tableBuffer.clear()
        }
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            flushTable()
            if (!inCode) {
                flushText()
                inCode = true
                codeLang = trimmed.removePrefix("```").trim()
            } else {
                result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
                codeBuffer.clear()
                inCode = false
                codeLang = ""
            }
            continue
        }
        if (inCode) {
            codeBuffer.add(line)
            continue
        }

        val imgMatch = IMAGE_LINE_REGEX.matchEntire(trimmed)
        if (imgMatch != null) {
            flushTable()
            flushText()
            result.add(MarkdownBlock.ImageBlock(imgMatch.groupValues[1], imgMatch.groupValues[2]))
            continue
        }

        if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.count { it == '|' } >= 2) {
            if (TABLE_SEPARATOR_REGEX.matches(trimmed)) {
                continue
            }
            flushText()
            val cells = trimmed
                .removePrefix("|")
                .removeSuffix("|")
                .split("|")
                .map { it.trim() }
            tableBuffer.add(cells)
            continue
        }

        flushTable()
        textBuffer.add(line)
    }

    if (inCode && codeBuffer.isNotEmpty()) {
        result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
    }
    flushTable()
    flushText()
    return result
}

private fun buildInlineAnnotated(text: String, codeBg: Color): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end != -1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            fontSize = 12.5.sp
                        )
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                    continue
                }
            }
            append(text[i])
            i++
        }
    }
}
