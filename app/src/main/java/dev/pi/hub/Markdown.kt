package dev.pi.hub

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Bullet(val text: String, val ordered: Boolean, val num: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val code: String, val lang: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

fun parseMarkdown(input: String): List<MdBlock> {
    val blocks = ArrayList<MdBlock>()
    val lines = input.replace("\r\n", "\n").split("\n")
    var i = 0
    val para = StringBuilder()

    fun flushPara() {
        if (para.isNotBlank()) {
            blocks += MdBlock.Para(para.toString().trim())
            para.setLength(0)
        }
    }

    while (i < lines.size) {
        val raw = lines[i]
        val line = raw.trimEnd()
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            i++
            val code = StringBuilder()
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks += MdBlock.Code(code.toString(), lang)
            continue
        }
        when {
            trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1]) -> {
                flushPara()
                val rows = ArrayList<List<String>>()
                val header = splitRow(trimmed)
                i += 2
                while (i < lines.size && lines[i].trimStart().startsWith("|")) {
                    rows += splitRow(lines[i].trim())
                    i++
                }
                blocks += MdBlock.Table(header, rows)
                continue
            }
            trimmed.isEmpty() -> flushPara()
            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length
                if (level in 1..6 && trimmed.getOrNull(level) == ' ') {
                    flushPara()
                    blocks += MdBlock.Heading(level, trimmed.drop(level).trim())
                } else para.appendLine(line)
            }
            trimmed == "---" || trimmed == "***" -> {
                flushPara(); blocks += MdBlock.Rule
            }
            trimmed.startsWith("> ") -> {
                flushPara()
                blocks += MdBlock.Quote(trimmed.removePrefix("> ").trim())
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") -> {
                flushPara()
                blocks += MdBlock.Bullet(trimmed.substring(2).trim(), ordered = false, num = 0)
            }
            Regex("^\\d{1,2}[.)]\\s+").containsMatchIn(trimmed) -> {
                flushPara()
                val num = trimmed.takeWhile { it.isDigit() }.toIntOrNull() ?: 1
                blocks += MdBlock.Bullet(trimmed.dropWhile { it.isDigit() }.drop(1).trim(), ordered = true, num = num)
            }
            else -> {
                if (para.isNotEmpty()) para.append('\n')
                para.append(line)
            }
        }
        i++
    }
    flushPara()
    return blocks
}

private fun isTableSeparator(line: String): Boolean {
    val t = line.trim()
    if (!t.startsWith("|")) return false
    return t.filter { it != '|' && it != '-' && it != ':' && it != ' ' }.isEmpty() && t.contains('-')
}

private fun splitRow(line: String): List<String> {
    var t = line.trim()
    if (t.startsWith("|")) t = t.substring(1)
    if (t.endsWith("|")) t = t.dropLast(1)
    return t.split("|").map { it.trim() }
}

private fun inline(text: String, linkColor: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, fontSize = 14.sp)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else { append(c); i++ }
            }
            c == '*' && i + 1 < text.length && text[i + 1] == '*' -> {
                val end = text.indexOf("**", i + 2)
                if (end > i) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { append(c); i++ }
            }
            c == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { append(c); i++ }
            }
            c == '[' -> {
                val close = text.indexOf(']', i + 1)
                if (close > i && close + 1 < text.length && text[close + 1] == '(') {
                    val end = text.indexOf(')', close + 2)
                    if (end > close) {
                        val label = text.substring(i + 1, close)
                        val url = text.substring(close + 2, end)
                        withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
                            append(label)
                        }
                        i = end + 1
                        continue
                    }
                }
                append(c); i++
            }
            else -> { append(c); i++ }
        }
    }
}

/**
 * 流式 markdown 增量解析：只重新解析「最后一个空行之后」的尾巴，已完成的段落按块缓存。
 *
 * 依据：本解析器的块边界就是空行（段落/列表/引用/表格都在空行处结束，代码围栏内除外），
 * 所以在围栏外最后一个空行处切一刀，前缀是稳定的完整块，新增长出来的只是尾巴。
 * 每条消息一个实例；文本被整体替换（非追加）时自动重建。
 */
private class MarkdownBlockCache {
    private var prefix: String = ""
    private var blocks: List<MdBlock> = emptyList()
    private var scanPos = 0
    private var inFence = false
    private var cut = 0
    private var verifyAnnounced = false

    fun blocksFor(text: String): List<MdBlock> {
        if (text.length < scanPos || !text.startsWith(prefix)) {
            prefix = ""
            blocks = emptyList()
            scanPos = 0
            inFence = false
            cut = 0
        }
        var i = scanPos
        while (i < text.length) {
            val nl = text.indexOf('\n', i)
            if (nl < 0) break
            val line = text.substring(i, nl)
            if (line.trimStart().startsWith("```")) inFence = !inFence
            if (!inFence && line.isBlank()) cut = nl + 1
            i = nl + 1
        }
        scanPos = i
        val stable = text.substring(0, cut)
        if (stable.length > prefix.length && stable.startsWith(prefix)) {
            val delta = parseMarkdown(stable.substring(prefix.length))
            blocks = if (delta.isEmpty()) blocks else blocks + delta
            prefix = stable
        } else if (cut == 0) {
            prefix = ""
            blocks = emptyList()
        }
        val tail = text.substring(cut)
        val result = if (tail.isEmpty()) blocks else blocks + parseMarkdown(tail)
        if (mdVerify) {
            if (!verifyAnnounced) {
                verifyAnnounced = true
                android.util.Log.d("MD_VERIFY", "active")
            }
            val full = parseMarkdown(text)
            if (full != result) {
                android.util.Log.e("MD_VERIFY", "mismatch len=${text.length} inc=${result.size} full=${full.size}")
            }
        }
        return result
    }

    /** 线上自检开关：`adb shell setprop debug.pihub.mdverify 1`，校验增量解析与整段解析一致。 */
    private val mdVerify: Boolean
        get() = runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("getLong", String::class.java, java.lang.Long.TYPE)
            (get.invoke(null, "debug.pihub.mdverify", 0L) as java.lang.Long).toLong() == 1L
        }.getOrDefault(false)
}

@Composable
fun MarkdownText(
    text: String,
    linkColor: Color,
    codeBg: Color,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    streaming: Boolean = false,
) {
    val cache = remember { MarkdownBlockCache() }
    val blocks = remember(text) { cache.blocksFor(text) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEachIndexed { index, block ->
            // 按 block 缓存：流式期间只有末尾那个 block 内容变化，前面的 block 内容不变 → 复用已构造好的
            // AnnotatedString，不再每帧重建整段回答。key 里再加 index：同一段 markdown 里可能有两条
            // 完全相同的 block（如重复的 bullet 行），只用 block 作 key 会让兄弟节点撞 key。
            key(index, block) {
                when (block) {
                    is MdBlock.Code -> CodeBlock(block, codeBg, textColor = color)
                    is MdBlock.Table -> TableBlock(block, linkColor, codeBg, color)
                    is MdBlock.Heading -> Text(
                        inlineText(block.text, linkColor, codeBg),
                        fontSize = when (block.level) { 1 -> 22.sp; 2 -> 19.sp; else -> 17.sp },
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 28.sp,
                        color = color,
                    )
                    is MdBlock.Para -> Text(
                        inlineText(block.text, linkColor, codeBg),
                        fontSize = 16.sp,
                        lineHeight = 26.sp,
                        color = color,
                    )
                    is MdBlock.Bullet -> Row(Modifier.fillMaxWidth()) {
                        Text(
                            if (block.ordered) "${block.num}." else "•",
                            fontSize = 16.sp,
                            lineHeight = 26.sp,
                            color = color,
                            modifier = Modifier.width(22.dp),
                        )
                        Text(
                            inlineText(block.text, linkColor, codeBg),
                            fontSize = 16.sp,
                            lineHeight = 26.sp,
                            color = color,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    is MdBlock.Quote -> Row(Modifier.fillMaxWidth()) {
                        Spacer(
                            Modifier
                                .width(3.dp)
                                .padding(vertical = 2.dp)
                                .background(color.copy(alpha = 0.25f), RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            inlineText(block.text, linkColor, codeBg),
                            fontSize = 15.sp,
                            lineHeight = 24.sp,
                            color = color.copy(alpha = 0.8f),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MdBlock.Rule -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Spacer(
                            Modifier
                                .fillMaxWidth()
                                .background(color.copy(alpha = 0.15f), RoundedCornerShape(1.dp))
                        )
                    }
                }
            }
        }
        if (streaming) {
            Text("▍", fontSize = 16.sp, lineHeight = 26.sp, color = linkColor)
        }
    }
}

/** inline 的解析结果按（文本 + 颜色）缓存：同一 block 的旧内容在重组时不再重新扫一遍。 */
@Composable
private fun inlineText(text: String, linkColor: Color, codeBg: Color): AnnotatedString =
    remember(text, linkColor, codeBg) { inline(text, linkColor, codeBg) }

@Composable
private fun TableBlock(table: MdBlock.Table, linkColor: Color, codeBg: Color, color: Color) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.04f))
    ) {
        TableRow(table.header, linkColor, codeBg, color, header = true)
        table.rows.forEach { row -> TableRow(row, linkColor, codeBg, color, header = false) }
    }
}

@Composable
private fun TableRow(cells: List<String>, linkColor: Color, codeBg: Color, color: Color, header: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
        cells.forEachIndexed { index, cell ->
            Text(
                inlineText(cell, linkColor, codeBg),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = color,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f).padding(end = if (index < cells.lastIndex) 8.dp else 0.dp),
            )
        }
    }
    androidx.compose.material3.HorizontalDivider(color = color.copy(alpha = 0.10f))
}

@Composable
private fun CodeBlock(block: MdBlock.Code, codeBg: Color, textColor: Color) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(codeBg, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        if (block.lang.isNotBlank()) {
            Text(
                block.lang,
                fontSize = 11.sp,
                color = Color.Gray,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Text(
            block.code,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = textColor,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}
