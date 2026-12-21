package dev.pi.hub

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay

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
            val closed = i < lines.size
            if (closed) i++
            // 子代理 acceptance 模式的报告块是流水线元数据，不是给用户的正文：整块不渲染。
            // 只隐藏**闭合**的围栏：未闭合的按普通代码块渲染到文末，避免把后文误吞掉。
            if (closed && lang.equals("acceptance-report", ignoreCase = true)) continue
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
    // 流式光标内联到最后一段正文里（不再单独占一行）：单独一行会在流式结束时整行消失，
    // 让下面的一切突然上移一行 —— 这正是「生成结束 / 段落定稿时位置跳变」的来源之一。
    val lastIndex = blocks.lastIndex
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEachIndexed { index, block ->
            // 按 block 缓存：流式期间只有末尾那个 block 内容变化，前面的 block 内容不变 → 复用已构造好的
            // AnnotatedString，不再每帧重建整段回答。key 里再加 index：同一段 markdown 里可能有两条
            // 完全相同的 block（如重复的 bullet 行），只用 block 作 key 会让兄弟节点撞 key。
            key(index, block) {
                val cursor = streaming && index == lastIndex
                when (block) {
                    is MdBlock.Code -> CodeBlock(block, codeBg, textColor = color)
                    is MdBlock.Table -> TableBlock(block, linkColor, codeBg, color)
                    is MdBlock.Heading -> Text(
                        inlineText(block.text, linkColor, codeBg, cursor),
                        fontSize = when (block.level) { 1 -> 22.sp; 2 -> 19.sp; else -> 17.sp },
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 28.sp,
                        color = color,
                    )
                    is MdBlock.Para -> Text(
                        inlineText(block.text, linkColor, codeBg, cursor),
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
                            inlineText(block.text, linkColor, codeBg, cursor),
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
                            inlineText(block.text, linkColor, codeBg, cursor),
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
    }
}

/**
 * inline 的解析结果按（文本 + 颜色 + 光标）缓存：同一 block 的旧内容在重组时不再重新扫一遍。
 * [cursor] = 这段正文末尾要跟一个流式光标（追加进同一个 AnnotatedString，不额外占一行）。
 */
@Composable
private fun inlineText(
    text: String,
    linkColor: Color,
    codeBg: Color,
    cursor: Boolean = false,
): AnnotatedString = remember(text, linkColor, codeBg, cursor) {
    if (!cursor) inline(text, linkColor, codeBg)
    else buildAnnotatedString {
        append(inline(text, linkColor, codeBg))
        withStyle(SpanStyle(color = linkColor)) { append("▍") }
    }
}

/**
 * 表格：**横向滚动**，不按列平分宽度硬换行。
 *
 * 手机上把 5~7 列表格按 `weight(1f)` 平分后，每列只剩 30~60dp，中文一格一字竖排 —— 完全不可读
 * （用户报的「横向空间不够」）。现在按内容量宽度：每列取「该列最宽一格」的实测宽度，
 * 夹在 [TABLE_CELL_MIN]..[TABLE_CELL_MAX] 之间；整表宽度超出屏幕时横向滚动（与网页 `.table-wrap`
 * 同口径），超长格子仍会在上限处换行。
 */
@Composable
private fun TableBlock(table: MdBlock.Table, linkColor: Color, codeBg: Color, color: Color) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val cellStyle = remember { TextStyle(fontSize = 13.sp, lineHeight = 18.sp) }
    val minPx = with(density) { TABLE_CELL_MIN.roundToPx() }
    val maxPx = with(density) { TABLE_CELL_MAX.roundToPx() }
    // 列间距必须算进列宽：TableRow 里是 `.width(w).padding(end = 12.dp)`，间距从列宽里扣
    // ⇒ 只按文字实测宽度给，实际可排版宽度会少 12dp，4 个字的格子就被挤成两行（真机实测）。
    val gapPx = with(density) { TABLE_CELL_GAP.roundToPx() }
    // 再留一点余量：实测宽度和最终排版宽度差 1~2px 就会让「刚好放下」的格子折成两行（真机实测 历史分页/项目）
    val slackPx = with(density) { 6.dp.roundToPx() }
    val cells = remember(table) { tableCells(table.header, table.rows) }
    // 列宽只跟内容量有关：同一份 markdown 重组（例如流式期间别处变化）不会重算
    val widths = remember(table, linkColor, codeBg) {
        cells.maxOfOrNull { it.size }?.let { cols ->
            List(cols) { ci ->
                val widest = cells.maxOfOrNull { row ->
                    row.getOrNull(ci)?.let { cell ->
                        runCatching {
                            measurer.measure(inline(cell, linkColor, codeBg), cellStyle).size.width
                        }.getOrDefault(0)
                    } ?: 0
                } ?: 0
                (widest + gapPx + slackPx).coerceIn(minPx, maxPx)
            }
        } ?: emptyList()
    }
    val tableWidth = with(density) { widths.sum().toDp() + TABLE_ROW_PADDING.dp * 2 }
    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.04f))
            .horizontalScroll(scroll)
    ) {
        Column(Modifier.width(tableWidth)) {
            TableRow(cells.firstOrNull().orEmpty(), widths, linkColor, codeBg, color, header = true)
            cells.drop(1).forEach { row -> TableRow(row, widths, linkColor, codeBg, color, header = false) }
        }
    }
}

/** 表格单元格归一：行不足补空串、超出表头列数的格子并进最后一列（不丢内容）。 */
internal fun tableCells(header: List<String>, rows: List<List<String>>): List<List<String>> {
    val cols = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    if (cols == 0) return emptyList()
    fun norm(cells: List<String>): List<String> = List(cols) { i ->
        if (i == cols - 1 && cells.size > cols) cells.drop(cols - 1).joinToString(" | ") else cells.getOrElse(i) { "" }
    }
    return listOf(norm(header)) + rows.map(::norm)
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<Int>,
    linkColor: Color,
    codeBg: Color,
    color: Color,
    header: Boolean,
) {
    val density = LocalDensity.current
    Row(
        Modifier
            .padding(horizontal = TABLE_ROW_PADDING.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        cells.forEachIndexed { index, cell ->
            val w = widths.getOrNull(index)
            val modifier = if (w != null) with(density) { Modifier.width(w.toDp()) } else Modifier
            Text(
                inlineText(cell, linkColor, codeBg),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = color,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                softWrap = true,
                modifier = modifier.padding(end = if (index < cells.lastIndex) TABLE_CELL_GAP else 0.dp),
            )
        }
    }
    androidx.compose.material3.HorizontalDivider(color = color.copy(alpha = 0.10f))
}

/** 单元格最小宽度：够放 3~4 个字，不会被挤成一列一字。 */
private val TABLE_CELL_MIN = 56.dp

/** 单元格最大宽度：再长的格子就在上限处换行（整表仍然横滑）。 */
private val TABLE_CELL_MAX = 220.dp

/** 列间距（同时是列宽里的预留量，见 TableBlock 的 gapPx）。 */
private val TABLE_CELL_GAP = 12.dp

/** 表格左右内边距（dp）。 */
private const val TABLE_ROW_PADDING = 10

@Composable
private fun CodeBlock(block: MdBlock.Code, codeBg: Color, textColor: Color) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // B-30（U6=A）：复制成功给 1.5s 提示（时长常量在 CodeBlockCopy.kt，与 web 同口径）。
    var copied by remember(block.code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(CODE_COPY_HINT_MS)
            copied = false
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(codeBg, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (block.lang.isNotBlank()) {
                Text(
                    block.lang,
                    fontSize = 11.sp,
                    color = Color.Gray,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        // 复制内容只走纯函数：只含代码原文（不含语言标签/围栏/行号，B-30 夹具）。
                        clipboard.setText(AnnotatedString(codeBlockCopy(lang = block.lang, code = block.code)))
                        Toast.makeText(context, Strings.t("common.copied"), Toast.LENGTH_SHORT).show()
                        copied = true
                    }
                    .semantics { contentDescription = Strings.t("common.copy") }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) textColor else Color.Gray,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (copied) Strings.t("common.copied") else Strings.t("common.copy"),
                    fontSize = 11.sp,
                    color = if (copied) textColor else Color.Gray,
                )
            }
        }
        if (block.lang.isNotBlank()) Spacer(Modifier.size(6.dp))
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
