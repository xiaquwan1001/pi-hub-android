package dev.pi.hub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 会话右侧进度条（chat-scroll-r1 S1–S4，chat-scroll-r2 去吸附，**r5 全局刻度**）。口径见
 * `docs/archive/r5-paging-focus/PLAN.md` §0.1：
 *
 * - 刻度集合来自**服务端** `GET /v1/sessions/:id/marks`（[ChatMark]），与客户端已加载多少页无关；
 * - 刻度位置**按序号均分**：`ratio_k = (k + 0.5) / N`（[markRatio]，k 从 0 = 最旧）——
 *   不按内容像素长度。短内容/长内容的触点因此均匀分布，不再挤在一起；
 * - 拖动只决定**序号**：`p = clamp(y / railH)`，`k = clamp(floor(p * N), 0, N - 1)`（[dragMarkIndex]），
 *   不吸附到像素位置；
 * - 跳转：该 `entryId` 已加载 ⇒ 直接滚过去（[ScrollLanding]）；没加载 ⇒ 交回调用方按位置拉
 *   `history?around=`（[onLoadAround]），落地后再滚（[pendingJumpId]）；
 * - 窗口块按「视口首/末可见刻度序号」算：`top = i / N`、`bottom = (j + 1) / N`（[markWindow]），
 *   高度下限沿用 [SCROLL_BAR_WINDOW_MIN_RATIO]；
 * - 服务端 marks 拿不到（老 hub / 断网）时**降级**到已加载区的 [tickMarks]：刻度按本地序号均分，
 *   轨道顶端画一枚**超小点**作降级标识，拖动退回 r2 的线性映射（[dragScrollOffset]）。
 *
 * 列表是 reverseLayout（第 0 项 = 最底部），所以「内容里的位置」一律从**底部**量。
 * 几何/映射全是纯函数（单测 `ChatScrollBarTest`），Compose 层只负责订阅布局与画图。
 */

/** 手势命中区宽度：只有这条竖条内起手才被进度条接管，其它区域照常滚动列表。 */
internal const val SCROLL_BAR_TOUCH_WIDTH_DP = 18f

/** 常态轨道宽（用户要求「细」）。 */
internal const val SCROLL_BAR_RAIL_IDLE_DP = 3f

/** 按下/拖动中的轨道宽（比常态粗一点点）。 */
internal const val SCROLL_BAR_RAIL_ACTIVE_DP = 6f

/** 轨道上下留白（dp），避免顶到屏幕边缘。 */
internal const val SCROLL_BAR_VERTICAL_PADDING_DP = 8f

/** 刻度线高度（dp）；按下才画，平时不留噪点。 */
internal const val SCROLL_BAR_TICK_HEIGHT_DP = 2f

/** 回答（ai）刻度线长度（dp）：比 user 刻度（轨道宽 + 2dp）短，两种一眼可分。 */
internal const val SCROLL_BAR_AI_TICK_WIDTH_DP = 4f

/** 拖动预览气泡最大宽度（dp）。 */
internal const val SCROLL_BAR_PREVIEW_MAX_WIDTH_DP = 180f

/** 预览文案最多字符数（超出加省略号）。 */
internal const val SCROLL_BAR_PREVIEW_MAX_CHARS = 40

/** 还没测得高度的条目用的估值（px）。 */
internal const val SCROLL_BAR_ESTIMATED_ROW_PX = 200f

/** 可见窗口块的最小/最大高度比例（块不短于 6dp 视觉，最长不超过半屏）。 */
internal const val SCROLL_BAR_WINDOW_MIN_RATIO = 0.06f
internal const val SCROLL_BAR_WINDOW_MAX_RATIO = 0.55f

/**
 * 窗口块的**像素**上限/下限（history-reach-r1 A1，与 web 的 `PROGRESS_WINDOW_MAX_PX` 同口径）：
 * 比例只决定「相对长短」，实际高度还要过一道像素闸 —— 否则 `count <= 6` 时块高恒为轨道 55%，
 * 两三条刻度的短会话上就是半屏长的一条（用户 2026-12-13 反馈「又长又笨重」）。
 */
internal const val SCROLL_BAR_WINDOW_MAX_PX = 96f
internal const val SCROLL_BAR_WINDOW_MIN_PX = 6f

/** 刻度数超过它就不再压像素上限（长会话仍按比例，保住「块 = 可见范围」的语义）。 */
internal const val SCROLL_BAR_WINDOW_MAX_PX_TICKS = 12

/** 滑块长度按「一屏大致能装几个检查点」折算：长度 = 本值 / 检查点个数（再夹到 MIN..MAX）。 */
internal const val SCROLL_BAR_VIEWPORT_TICKS = 6f

/**
 * 滑块长度（scrollbar-r1）：**只由「这一轮有几个检查点」决定**，与滚动位置无关 ⇒ 拖动/滚动全程长度不变。
 *
 * 旧口径按「视口里首/末可见刻度的跨度」算（`(kMax-kMin+1)/N`），每跨过一枚刻度就跳 `1/N`；
 * 切会话时 `N` 又从「本地刻度数」换成「服务端 marks 数」，于是长度来回伸缩（用户 2026-12-11 反馈）。
 * 检查点越多，滑块越短（负相关）；上下限与旧常量一致。
 */
internal fun windowHeightFor(count: Int): Float =
    if (count <= 0) SCROLL_BAR_WINDOW_MIN_RATIO
    else (SCROLL_BAR_VIEWPORT_TICKS / count).coerceIn(SCROLL_BAR_WINDOW_MIN_RATIO, SCROLL_BAR_WINDOW_MAX_RATIO)

/**
 * 像素上限按刻度数取舍（history-reach-r1 A1）：`count <= SCROLL_BAR_WINDOW_MAX_PX_TICKS` 才有 96px 的
 * 天花板；更长的会话退回纯比例（`+∞` = 不压），保证「块高 ∝ 可见范围」不被像素闸破坏。
 */
internal fun windowMaxPx(tickCount: Int, maxPx: Float = SCROLL_BAR_WINDOW_MAX_PX): Float =
    if (tickCount <= SCROLL_BAR_WINDOW_MAX_PX_TICKS) maxPx else Float.POSITIVE_INFINITY

/**
 * 窗口块的实际像素高度（history-reach-r1 A1）：比例优先 —— `ratio * railPx` 落在
 * `[minPx, maxPx]` 区间里就原样用（长会话的比例下限不被 96 反压），只有越界才夹。
 *
 * 上界还必须是**轨道本身**（`min(maxPx, railPx)`，与 web 的 `windowBoxPx` 同口径）：
 * `railPx=5` 这种轨道被挤扁的帧上，只夹 96px 会算出比轨道还长的块（画出轨道外）。
 * 下限同理不能反超上界（[Float.coerceIn] 要求 min <= max）。
 *
 * `railPx <= 0`（还没测得轨道高度 / 轨道被挤没）返回 0，不抛：画图前的那一帧必须安全。
 */
internal fun windowHeightPx(
    ratio: Float,
    railPx: Float,
    maxPx: Float = SCROLL_BAR_WINDOW_MAX_PX,
    minPx: Float = SCROLL_BAR_WINDOW_MIN_PX,
): Float {
    if (railPx <= 0f) return 0f
    val proportional = (ratio.coerceAtLeast(0f) * railPx)
    val upper = minOf(maxPx, railPx)
    return proportional.coerceIn(minOf(minPx, upper), upper)
}

/** 降级标识（服务端 marks 不可用）那枚超小点的半径（dp）。 */
internal const val SCROLL_BAR_DEGRADED_DOT_DP = 1.5f

/** 抬手后轨道保持粗的时长（ms）。 */
internal const val SCROLL_BAR_ACTIVE_HOLD_MS = 300L

/** 刻度种类：`USER` = 用户发言（该轮轮首），`AI` = 该轮正式回答（轮内最后一条定稿有正文的 assistant）。 */
enum class TickKind { USER, AI }

/** 一个刻度：`index` 是**逆序列表下标**（升序 = 从新到旧，与 `reversed` 同序）。 */
internal data class TickMark(
    val index: Int,
    val kind: TickKind,
    /** 拖动预览：该条正文首行（≤40 字；无正文用「（附件）」）。 */
    val preview: String,
)

/**
 * 服务端全局刻度（PLAN r5 §0.1 / `GET /v1/sessions/:id/marks`）：`{entryId, kind, preview, turnIndex}`。
 * 这是进度条刻度的**唯一真源**；`k` 升序 = 从最旧到最新，`N` = 列表长度。
 */
data class ChatMark(
    val entryId: String,
    val kind: TickKind,
    val preview: String,
    /** 同轮 user/ai 共享的轮序号（从 0 起）；只用于预览/排查，不参与落点。 */
    val turnIndex: Int = 0,
)

/** 一个段：`index` 是**逆序列表下标**（升序 = 从新到旧，与 `reversed` 同序）。 */
internal data class ScrollSegment(
    val index: Int,
    /** 该刻度所在项**上边缘**距内容底部的 px = `Σ_{j<=index} h_j`。 */
    val startPxFromBottom: Float,
    /** 拖动预览：该条正文首行（≤40 字；无正文用「（附件）」）。 */
    val preview: String,
    /** 刻度种类（决定长度/颜色）。 */
    val kind: TickKind = TickKind.USER,
)

/** 整份内容的布局：每行高度（下标同逆序列表）、段首列表、总高。 */
internal data class ScrollLayout(
    val segments: List<ScrollSegment>,
    val rowHeights: List<Float>,
    val contentPx: Float,
)

/** 可见窗口块（比例，0 = 最旧/顶部，1 = 最新/底部）：块顶与块高。 */
internal data class ScrollWindow(val topRatio: Float, val heightRatio: Float)

/** 进度条一帧所需的全部几何：布局 + 视口 + 窗口块。 */
internal data class ScrollBarFrame(
    val layout: ScrollLayout,
    val viewportPx: Float,
    val window: ScrollWindow,
)

/** 段首下标（逆序列表里 role == "user" 的条目），升序 = 从新到旧。 */
internal fun segmentStarts(items: List<DisplayItem>): List<Int> =
    items.indices.filter { index ->
        val item = items[index]
        item is DisplayItem.Single && item.msg.role == "user"
    }

/**
 * 每轮的两个刻度（PLAN r4-web-update §6.1，与 `TurnActions.kt#turnTails` 同口径）：
 *
 * - `USER`：该轮 `role == "user"` 的条目（轮首，[segmentStarts] 同一判据）；
 * - `AI`：该轮**最后一条有正文的 assistant**。同一轮多条回答只标最后那条；正文为空的（只有思考/工具）
 *   不标；该条还在流式（`ChatMessage.streaming`，即 `turnTails` 里「不挂操作行」的那条）时**整轮不标**
 *   ——刻度跟着文本变长没有意义，还会跳。
 *
 * r5 起这条只在**降级路径**用（服务端 `/marks` 不可用时）。`items` 是**逆序**列表（第 0 项 =
 * 最底部/最新），所以「轮内最后一条」= 该轮区间里**下标最小**的 assistant（先扫到的那个）。
 * 返回按 index 升序（= 从新到旧）。
 */
internal fun tickMarks(items: List<DisplayItem>): List<TickMark> {
    val out = ArrayList<TickMark>()
    // 当前轮（还没遇到轮首 user 的那一段）里最后一条有正文的回答：先扫到的就是最新/最后那条。
    var replyIndex = -1
    var replyStreaming = false
    items.forEachIndexed { index, item ->
        if (item !is DisplayItem.Single) return@forEachIndexed
        val msg = item.msg
        if (replyIndex < 0 && msg.role == "assistant" && msg.text.isNotBlank()) {
            replyIndex = index
            replyStreaming = msg.streaming
        }
        if (msg.role == "user") {
            out += TickMark(index, TickKind.USER, previewOf(item))
            if (replyIndex >= 0 && !replyStreaming) {
                out += TickMark(replyIndex, TickKind.AI, previewOf(items[replyIndex]))
            }
            replyIndex = -1
            replyStreaming = false
        }
    }
    // 最老的一段前面没有 user（会话首条就是 assistant）：与 `buildTurns` 一样自成一轮。
    if (replyIndex >= 0 && !replyStreaming) {
        out += TickMark(replyIndex, TickKind.AI, previewOf(items[replyIndex]))
    }
    return out.sortedBy { it.index }
}

/**
 * 刻度位置：**按序号均分**（PLAN r5 §0.1）—— `ratio_k = (k + 0.5) / N`，`k` 从 0 = 最旧。
 * 一条刻度都没有（`count <= 0`）返回 0（调用方本来也不画刻度）。
 */
internal fun markRatio(index: Int, count: Int): Float =
    if (count <= 0) 0f else (index + 0.5f) / count

/**
 * 手指 y（轨道内坐标）→ 刻度序号（PLAN r5 §0.1）：`p = clamp(y / railH)`，
 * `k = clamp(floor(p * N), 0, N - 1)`。**`p` 只决定序号、不吸附像素**；没有刻度返回 -1。
 */
internal fun dragMarkIndex(fingerY: Float, railHeightPx: Float, count: Int): Int {
    if (count <= 0 || railHeightPx <= 0f) return -1
    val p = (fingerY / railHeightPx).coerceIn(0f, 1f)
    return (p * count).toInt().coerceIn(0, count - 1)
}

/**
 * 每个刻度在**逆序**展示列表里的下标（同序返回；-1 = 该刻度还没加载）。
 * 供窗口块与跳转共用：一次 O(N·items) 的换算，只在 `items`/`marks` 变化时重算。
 */
internal fun markDisplayIndices(items: List<DisplayItem>, marks: List<ChatMark>): List<Int> =
    marks.map { markDisplayIndex(items, it.entryId) }

/**
 * 刻度 [entryId] 在**逆序**展示列表里的下标：优先命中正文单条（user 轮首 / 有正文的回答都是
 * `DisplayItem.Single`），其次组内成员（回答也可能同时出现在过程组里）；都没命中返回 -1（= 未加载）。
 */
internal fun markDisplayIndex(items: List<DisplayItem>, entryId: String): Int {
    if (entryId.isBlank()) return -1
    items.forEachIndexed { index, item ->
        if (item is DisplayItem.Single && item.msg.entryId == entryId) return index
    }
    items.forEachIndexed { index, item ->
        if (item is DisplayItem.Process && item.group.messages.any { it.entryId == entryId }) return index
    }
    return -1
}

/** 点到第 k 个刻度时的裁决（PLAN §0.1）：已加载给落点下标，未加载给 entryId 让调用方拉 `around`。 */
internal sealed interface MarkSeek {
    /** 该刻度在逆序列表里的下标（≥ 0）。 */
    data class Loaded(val index: Int) : MarkSeek

    /** 该刻度还没加载 ⇒ 调用方按 `history?around=<entryId>` 取回邻域，落地后再滚（不许「点了没反应」）。 */
    data class Unloaded(val entryId: String) : MarkSeek

    /** 序号越界（服务端刻度列表换过一轮）：什么都不做。 */
    data object None : MarkSeek
}

/** [MarkSeek] 的纯判据（单测 `ChatScrollBarTest`）：刻度序号 → 已加载下标 / 待加载 entryId。 */
internal fun markSeekTarget(items: List<DisplayItem>, marks: List<ChatMark>, k: Int): MarkSeek {
    val mark = marks.getOrNull(k) ?: return MarkSeek.None
    val index = markDisplayIndex(items, mark.entryId)
    return if (index >= 0) MarkSeek.Loaded(index) else MarkSeek.Unloaded(mark.entryId)
}

/**
 * 滑动块位置（PLAN r5 §0.1）：`top = i / N`，i = 视口里**首个可见刻度**的序号（一块刻度都没看到时
 * 按离视口最近的那个推）。
 *
 * **高度不再参与**（scrollbar-r1）：块高一律走 [windowHeightFor]，只由检查点个数决定，
 * 这样拖动时长短恒定（旧实现 `bottom = (j+1)/N` 让每跨一枚刻度就跳一档，用户可见的「长度伸缩」）。
 */
internal fun markWindow(
    displayIndices: List<Int>,
    firstVisibleIndex: Int,
    lastVisibleIndex: Int,
    count: Int,
): ScrollWindow {
    if (count <= 0) return ScrollWindow(0f, SCROLL_BAR_WINDOW_MIN_RATIO)
    val lo = minOf(firstVisibleIndex, lastVisibleIndex)
    val hi = maxOf(firstVisibleIndex, lastVisibleIndex)
    var kMin = -1
    displayIndices.forEachIndexed { k, index ->
        if (kMin < 0 && index in lo..hi) kMin = k
    }
    if (kMin < 0) {
        val nearest = displayIndices.withIndex()
            .filter { it.value >= 0 }
            .minByOrNull { abs(it.value - lo) }
        val top = if (nearest == null) 0f else (nearest.index.toFloat() / count).coerceIn(0f, 1f)
        return ScrollWindow(top, windowHeightFor(count))
    }
    val top = (kMin.toFloat() / count).coerceIn(0f, 1f)
    return ScrollWindow(top, windowHeightFor(count))
}

/** 跳转落点：`scrollToItem(index, offsetPx)` 的两个入参。 */
internal data class ScrollLanding(val index: Int, val offsetPx: Int)

/**
 * 让第 [index] 项落在视口**顶部**的落点（PLAN r5 §0.1「目标条目上边缘贴视口顶部」）。
 *
 * 列表是 reverseLayout（下标越大越旧、越靠屏幕上方），所以要从 [index] 往**新**的方向（下标减小）
 * 逐条回退，直到这些条目的高度和刚好盖住一屏：第一可见项 = a、偏移 = 多出来的那截。
 * 从 target **自己**算起（`Σ_{j=a..target} h_j - viewport`）: 落在 `off_a` 时 target 的上边缘正好贴视口顶。
 * 回退到 0 就停（内容不够一屏 ⇒ 偏移 0 = 贴底，与「目标就是最新那条」等价）。高度取自 [rowHeights]
 * （未测得的用中位数估，与窗口块同源），所以落点是**一次性**的，跳完不做二次纠偏。
 */
internal fun landingForMark(rowHeights: List<Float>, index: Int, viewportPx: Float): ScrollLanding {
    if (rowHeights.isEmpty()) return ScrollLanding(index.coerceAtLeast(0), 0)
    val target = index.coerceIn(0, rowHeights.lastIndex)
    if (viewportPx <= 0f) return ScrollLanding(target, 0)
    var sum = rowHeights[target].coerceAtLeast(0f)
    var a = target
    while (a > 0 && sum < viewportPx) {
        a--
        sum += rowHeights[a].coerceAtLeast(0f)
    }
    val offset = (sum - viewportPx).coerceIn(0f, rowHeights[a].coerceAtLeast(0f)).roundToInt()
    return ScrollLanding(a, offset)
}

/**
 * 每项高度：已测得的直接抄 `heights`（key -> px），未测得的用**已测得项的中位数**估；
 * 一个都没测得（首帧）用 [SCROLL_BAR_ESTIMATED_ROW_PX]。
 */
internal fun estimatedRowHeights(items: List<DisplayItem>, heights: Map<Long, Float>): List<Float> {
    val measured = items.mapNotNull { heights[it.key] }.sorted()
    val fallback = if (measured.isEmpty()) SCROLL_BAR_ESTIMATED_ROW_PX else measured[measured.size / 2]
    return items.map { heights[it.key] ?: fallback }
}

/**
 * 内容布局：累计高度给出每个段首距底部的像素位置（PLAN §1.2，r5 起只做高度真源与降级刻度）。
 * 空内容 ⇒ `contentPx = 0`、无段首（进度条不画窗口块）。
 */
internal fun layoutScrollSegments(items: List<DisplayItem>, heights: Map<Long, Float>): ScrollLayout {
    val rows = estimatedRowHeights(items, heights)
    var contentPx = 0f
    rows.forEach { contentPx += it }
    if (contentPx <= 0f) return ScrollLayout(emptyList(), rows, 0f)
    val marks = tickMarks(items)
    val segments = ArrayList<ScrollSegment>(marks.size)
    var sum = 0f
    var next = 0
    rows.forEachIndexed { index, height ->
        sum += height
        if (next < marks.size && marks[next].index == index) {
            segments += ScrollSegment(index, sum, marks[next].preview, marks[next].kind)
            next++
        }
    }
    return ScrollLayout(segments, rows, contentPx)
}

/**
 * 拖动预览文案：取该条正文的**首个非空行**（user = 提问，ai = 回答正文），超过
 * [SCROLL_BAR_PREVIEW_MAX_CHARS] 截断加省略号；正文为空（只有附件）给「（附件）」——
 * ai 刻度只落在有正文的回答上（见 [tickMarks]），所以两种刻度的预览都不会空白。非 Single 条目返回空串。
 */
internal fun previewOf(item: DisplayItem): String {
    val msg = (item as? DisplayItem.Single)?.msg ?: return ""
    val line = msg.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    if (line.isEmpty()) return Strings.t("scroll.preview.attachment")
    return if (line.length > SCROLL_BAR_PREVIEW_MAX_CHARS) line.take(SCROLL_BAR_PREVIEW_MAX_CHARS) + "…" else line
}

/**
 * 手指 y（轨道内坐标）→ 内容里距底部的目标位置（chat-scroll-r2 §1.1 的**线性**映射，r5 起只用于
 * 降级路径——服务端 marks 拿不到时）：
 * `p = clamp(fingerY / railH)`，`o = (1 - p) * maxScroll`，`maxScroll = contentPx - viewportPx`（下限 0）。
 * `p = 0` → 最旧端（`o = maxScroll`），`p = 1` → 贴底（`o = 0`）。
 *
 * 用 `maxScroll` 而不是 r1 的 `(1-p)*contentPx - viewportPx`：后者会让轨道最后 `viewport/content`
 * 那一段变成**死区**（content 2721 / viewport 655 ⇒ 底部 24% 轨道拖了不动）。
 *
 * 不读 `layout.segments`：同一 layout 下 fingerY 等差 ⇒ 目标偏移等差，换任何一组段首结果都不变。
 */
internal fun dragScrollOffset(
    layout: ScrollLayout,
    fingerY: Float,
    railHeightPx: Float,
    viewportPx: Float,
): Float {
    val contentPx = layout.contentPx
    if (railHeightPx <= 0f || contentPx <= 0f) return 0f
    val maxScroll = (contentPx - viewportPx).coerceAtLeast(0f)
    val p = (fingerY / railHeightPx).coerceIn(0f, 1f)
    return ((1f - p) * maxScroll).coerceIn(0f, maxScroll)
}

/** 离目标位置最近的刻度的逆序下标（**仅供拖动预览文案**，不参与落点）；无刻度返回 -1。
 *  user / ai 两种刻度等价参与：预览就是「离手指最近的那个点位」的正文首行。 */
internal fun nearestSegmentIndex(segments: List<ScrollSegment>, targetFromBottomPx: Float): Int =
    segments.minByOrNull { abs(it.startPxFromBottom - targetFromBottomPx) }?.index ?: -1

/**
 * 可见窗口块（r2 口径，r5 起只用于**降级路径**：服务端 marks 不可用时没有序号可均分）：
 * `offsetFromBottomPx = Σ_{j<first} h_j + firstVisibleItemScrollOffset`，
 * 块顶 = `1 - (offsetFromBottom + viewport) / content`，块高 = `viewport / content`（clamp 0.06..0.55）。
 */
internal fun visibleWindow(
    layout: ScrollLayout,
    firstVisibleIndex: Int,
    firstVisibleOffsetPx: Int,
    viewportPx: Float,
): ScrollWindow {
    if (layout.contentPx <= 0f || viewportPx <= 0f) return ScrollWindow(0f, SCROLL_BAR_WINDOW_MIN_RATIO)
    val index = firstVisibleIndex.coerceIn(0, layout.rowHeights.lastIndex.coerceAtLeast(0))
    var above = 0f
    for (j in 0 until index) above += layout.rowHeights[j]
    val offsetFromBottom = above + firstVisibleOffsetPx
    val top = (1f - (offsetFromBottom + viewportPx) / layout.contentPx).coerceIn(0f, 1f)
    val height = (viewportPx / layout.contentPx)
        .coerceIn(SCROLL_BAR_WINDOW_MIN_RATIO, SCROLL_BAR_WINDOW_MAX_RATIO)
    return ScrollWindow(top, height)
}

/** 段首刻度在轨道上的 y 比例（0 = 顶）：段首在该项**上边缘**（r5 起只在降级路径/单测里用）。 */
internal fun tickRatio(segment: ScrollSegment, contentPx: Float): Float =
    if (contentPx <= 0f) 0f else (1f - segment.startPxFromBottom / contentPx).coerceIn(0f, 1f)

/** 一次拖动落点：有服务端刻度时按序号（[markIndex] ≥ 0）落，降级时按线性偏移（[offsetFromBottom]）。 */
private data class SeekTarget(val markIndex: Int, val offsetFromBottom: Float)

/** 拖动预览气泡：轨道比例（0 = 顶） + 文案。 */
private data class PreviewHint(val ratio: Float, val text: String)

/**
 * 会话右侧进度条叠层（r1 S1–S4 / r2 去吸附 / **r5 全局刻度**）。放在列表的 `Box` 里，
 * `Alignment.CenterEnd` + 18dp 宽：视觉轨道细（3dp），按下变粗（6dp），拖动时左侧浮出该刻度的预览；
 * 刻度分两种（user 轮首 = 亮色长刻度，ai 回答 = 暗色短刻度），位置**按序号均分**（[markRatio]）。
 */
@Composable
internal fun ChatScrollBar(
    listState: LazyListState,
    items: List<DisplayItem>,
    /**
     * 服务端全局刻度（`/v1/sessions/:id/marks`，PLAN r5 §0.1）。空 = 降级到已加载区的 [tickMarks]
     * （轨道顶端画一枚超小点标识）。
     */
    marks: List<ChatMark>,
    modifier: Modifier = Modifier,
    /** 手势/线性拖拽进行中（MessageList 据此暂停阅读锚点 Restore，不把程序滚动又拽回去）。 */
    activeState: MutableState<Boolean>? = null,
    /**
     * 展开补偿进行中（mobile-r15 #1）：这一段的可见高度/窗口是跳变的中间帧，不进高度表
     * （否则进度条会把中间值当成真高度，段位与窗口块跟着偏）。补偿结束那一帧再落账。
     */
    expandingState: State<Boolean>? = null,
    /** 本次落点在逆序列表里的下标（0 = 贴底）：>0 表示用户已离开底部（调用方据此关跟随闸）。 */
    onSeek: (Int) -> Unit = {},
    /**
     * 跳到**还没加载**的刻度：调用方按位置拉 `history?around=<entryId>`（PLAN §0.1「必须能触发懒加载」）。
     * 落地后 `items` 里出现该 entryId 时本组件自动补一次滚动。
     */
    onLoadAround: (String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val padPx = with(density) { SCROLL_BAR_VERTICAL_PADDING_DP.dp.toPx() }
    // 已测得的高度按 key 记住：滑出屏幕的条目仍然有真值，未测得的用中位数估（PLAN §1.2）。
    val heights = remember(items) { mutableStateMapOf<Long, Float>() }
    LaunchedEffect(listState, items, expandingState) {
        // expanding 帧只暂存不落账：等它变 false 的那一帧把最后的真高度写进去（不需要再滚动一次）。
        var pending: Map<Long, Float> = emptyMap()
        snapshotFlow {
            (expandingState?.value == true) to listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                (info.key as? Long)?.let { key -> key to info.size.toFloat() }
            }
        }.collect { (expanding, measured) ->
            if (expanding) {
                pending = measured.toMap()
            } else {
                (measured + pending.toList()).forEach { (key, px) -> heights[key] = px }
                pending = emptyMap()
            }
        }
    }
    // 服务端刻度 → 每个刻度在逆序列表里的下标（-1 = 还没加载）；只在 items/marks 变化时重算。
    val markIndices = remember(items, marks) { markDisplayIndices(items, marks) }
    // 降级：服务端 marks 不可用 ⇒ 用已加载区的刻度（本地序号均分）+ 轨道顶端的超小点标识。
    val degraded = marks.isEmpty()
    // 无障碍文案随 locale 重组（读 LocalStrings）；semantics lambda 非组合期，先在这里取值。
    val barAria = if (degraded) t("scroll.bar.ariaDegraded") else t("scroll.bar.aria")
    val localTicks = remember(items, degraded) { if (degraded) tickMarks(items) else emptyList() }
    val tickCount = if (degraded) localTicks.size else marks.size
    val marksRef by rememberUpdatedState(marks)
    val itemsRef by rememberUpdatedState(items)
    val onSeekRef by rememberUpdatedState(onSeek)
    val onLoadAroundRef by rememberUpdatedState(onLoadAround)
    // 滑块长度：只由检查点个数决定（scrollbar-r1）。两套路径共用同一个值 ⇒ 切会话时不再「公式互切」。
    // marks 还没回来时用本地刻度数顶上；两者都按同一夹取区间，长度差别最多一次收敛。
    val barHeight = windowHeightFor(tickCount)
    // 只在「高度表 / 可见窗口 / 刻度」变化时重算，不每帧重排（PLAN §4）。
    val frame by remember(listState, items, marks) {
        derivedStateOf {
            val info = listState.layoutInfo
            val viewportPx = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
            val layout = layoutScrollSegments(items, heights)
            val visible = info.visibleItemsInfo
            val firstIndex = visible.firstOrNull()?.index ?: listState.firstVisibleItemIndex
            val lastIndex = visible.lastOrNull()?.index ?: firstIndex
            ScrollBarFrame(
                layout = layout,
                viewportPx = viewportPx,
                // 窗口块：有服务端刻度就按「首/末可见刻度序号」算（PLAN §0.1），否则退回 r2 的像素口径。
                window = ScrollWindow(
                    topRatio = if (degraded) {
                        visibleWindow(
                            layout,
                            listState.firstVisibleItemIndex,
                            listState.firstVisibleItemScrollOffset,
                            viewportPx,
                        ).topRatio
                    } else {
                        markWindow(markIndices, firstIndex, lastIndex, marks.size).topRatio
                    },
                    // 高度与位置无关：拖动/滚动过程中恒定（用户口径：长短不变、与检查点数负相关）
                    heightRatio = barHeight,
                ),
            )
        }
    }
    val frameRef by rememberUpdatedState(frame)

    var trackHeightPx by remember { mutableStateOf(0f) }
    val trackHeightRef by rememberUpdatedState(trackHeightPx)
    var boxHeightPx by remember { mutableStateOf(0f) }
    var active by remember { mutableStateOf(false) }
    // 让 MessageList 的锚点循环知道「现在是进度条在动」：否则 scrollToItem 被当成内容插入，
    // 非滚动帧的 Restore 会把刚跳到的位置又拽回原处（真机 S4 回弹的根因）。
    //
    // 必须**同步**写（chat-scroll-r2 B3）：`LaunchedEffect(active)` 要等下一次组合才生效，而 seek
    // 在同一帧就落地 ⇒ 真机实测那一帧 `barActive` 还是 false，锚点循环按非滚动帧 Restore，
    // 把刚跳到的位置拽了回去（`following == true` 时尤其明显：i=0/off=6141 → 被拉回 off=0）。
    fun setActive(next: Boolean) {
        active = next
        activeState?.value = next
    }
    // 兜底：容器销毁导致 `active` 没走抬手分支时，别把「进度条在动」永远留在锚点循环里。
    DisposableEffect(activeState) { onDispose { activeState?.value = false } }
    // 手指当前指向的刻度（拖动预览只拿它查文案与气泡高度，不影响落点）。
    var fingerHint by remember { mutableStateOf<PreviewHint?>(null) }
    var releaseJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val railWidthDp by animateFloatAsState(
        targetValue = if (active) SCROLL_BAR_RAIL_ACTIVE_DP else SCROLL_BAR_RAIL_IDLE_DP,
        animationSpec = tween(220),
        label = "chatScrollBarRailWidth",
    )

    /**
     * 把第 [index] 项滚到视口顶部（PLAN §0.1 的单向落点语义，跳完不纠偏），并把「用户已离开底部」
     * 同步告诉调用方（[onSeek]）——否则 `following` 仍是 true，下一条流式 delta 会把人拽回底部。
     */
    suspend fun jumpToIndex(index: Int) {
        val current = frameRef
        val landing = landingForMark(current.layout.rowHeights, index, current.viewportPx)
        // 落点即「用户已离开底部」（index 0 例外，那就是贴底）：当场关跟随闸（AUDIT A8/S9）。
        onSeekRef(landing.index.coerceAtLeast(0))
        runCatching { listState.scrollToItem(landing.index, landing.offsetPx) }
    }

    /**
     * 跳到第 [k] 个刻度（PLAN §0.1）：已加载 ⇒ 直接滚；没加载 ⇒ 交回调用方按位置拉 `around`，
     * 落地后由 [pendingJumpId] 那条 LaunchedEffect 补一次滚动（用户点了必须有反应）。
     */
    var pendingJumpId by remember { mutableStateOf<String?>(null) }
    suspend fun seekToMark(k: Int) {
        when (val target = markSeekTarget(itemsRef, marksRef, k)) {
            is MarkSeek.Loaded -> {
                pendingJumpId = null
                jumpToIndex(target.index)
            }
            // 没加载 ⇒ 交回调用方按位置拉 `around`；`pendingJumpId` 让落地后补一次滚动。
            is MarkSeek.Unloaded -> {
                pendingJumpId = target.entryId
                onLoadAroundRef(target.entryId)
            }
            MarkSeek.None -> Unit
        }
    }

    /** 轨道内 y（含 8dp 上留白）→ 落点：有服务端刻度给序号，降级给线性偏移。 */
    fun seekTargetAt(y: Float): SeekTarget {
        val trackHeight = trackHeightRef
        if (trackHeight <= 0f) return SeekTarget(-1, 0f)
        val inTrack = (y - padPx).coerceIn(0f, trackHeight)
        val server = marksRef
        if (server.isNotEmpty()) {
            return SeekTarget(dragMarkIndex(inTrack, trackHeight, server.size), 0f)
        }
        // 降级（服务端 marks 不可用）：没有全局序号可映射，退回 r2 的线性落点。
        val current = frameRef
        return SeekTarget(-1, dragScrollOffset(current.layout, inTrack, trackHeight, current.viewportPx))
    }

    /**
     * 拖动预览：气泡在轨道上的比例 + 文案。有服务端刻度就取手指所指的**序号**那条；
     * 降级时退回 r2 口径（离手指最近的那一轮）。
     */
    fun previewHintAt(y: Float): PreviewHint? {
        val trackHeight = trackHeightRef
        if (trackHeight <= 0f) return null
        val inTrack = (y - padPx).coerceIn(0f, trackHeight)
        val server = marksRef
        if (server.isNotEmpty()) {
            val k = dragMarkIndex(inTrack, trackHeight, server.size)
            val mark = server.getOrNull(k) ?: return null
            return PreviewHint(markRatio(k, server.size), mark.preview)
        }
        val current = frameRef
        val offset = dragScrollOffset(current.layout, inTrack, trackHeight, current.viewportPx)
        val segment = current.layout.segments
            .firstOrNull { it.index == nearestSegmentIndex(current.layout.segments, offset) }
            ?: return null
        return PreviewHint(tickRatio(segment, current.layout.contentPx), segment.preview)
    }

    /**
     * 把「距底部的目标位置」滚到位（r2 口径，r5 起**只用于降级路径**）：在高度表里找到包含
     * [targetFromBottom] 的条目，`scrollToItem(index, offset)` 落到「该条目已有 offset px 滚出视口下沿」。
     */
    suspend fun seekToOffsetFromBottom(targetFromBottom: Float) {
        val current = frameRef
        val layout = current.layout
        if (layout.contentPx <= 0f || layout.rowHeights.isEmpty()) return
        val target = targetFromBottom.coerceIn(0f, (layout.contentPx - current.viewportPx).coerceAtLeast(0f))
        var index = 0
        var above = 0f
        while (index < layout.rowHeights.lastIndex && above + layout.rowHeights[index] <= target) {
            above += layout.rowHeights[index]
            index++
        }
        val within = (target - above).coerceIn(0f, layout.rowHeights[index].coerceAtLeast(0f)).roundToInt()
        onSeekRef(if (target <= 0f) 0 else index.coerceAtLeast(1))
        runCatching { listState.scrollToItem(index, within) }
    }

    // 手势每帧只发「最新目标」：CONFLATED 通道串行消费，拖动不会被上一条 seek 的收尾拖住。
    val seekRequests = remember { Channel<SeekTarget>(Channel.CONFLATED) }
    LaunchedEffect(listState) {
        for (target in seekRequests) {
            if (target.markIndex >= 0) {
                runCatching { seekToMark(target.markIndex) }
            } else {
                runCatching { seekToOffsetFromBottom(target.offsetFromBottom) }
            }
        }
    }
    // around 页落地（items 变化）后补一次跳转：目标那条已经在列表里就滚过去（PLAN §0.1）。
    LaunchedEffect(items, marks) {
        val want = pendingJumpId ?: return@LaunchedEffect
        val index = markDisplayIndex(items, want)
        if (index < 0) return@LaunchedEffect
        pendingJumpId = null
        runCatching { jumpToIndex(index) }
    }

    Box(
        modifier = modifier.onSizeChanged { boxHeightPx = it.height.toFloat() },
    ) {
        val railPx = with(density) { railWidthDp.dp.toPx() }
        val tickHeightPx = with(density) { SCROLL_BAR_TICK_HEIGHT_DP.dp.toPx() }
        val aiTickWidthPx = with(density) { SCROLL_BAR_AI_TICK_WIDTH_DP.dp.toPx() }
        val degradedDotPx = with(density) { SCROLL_BAR_DEGRADED_DOT_DP.dp.toPx() }
        val windowMinPx = with(density) { SCROLL_BAR_WINDOW_MIN_PX.dp.toPx() }
        val blockMaxPx = windowMaxPx(tickCount, with(density) { SCROLL_BAR_WINDOW_MAX_PX.dp.toPx() })
        val trackTopPx = padPx
        val visible = frame
        val window = visible.window
        val contentPx = visible.layout.contentPx
        // 手势与轨道只占右缘 18dp；预览气泡放到它**左边**（满宽可用）。
        // 旧写法把预览放在 18dp 容器里 + padding(end=18dp) ⇒ 可用宽度 0，真机 S3 实测不可见。
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(SCROLL_BAR_TOUCH_WIDTH_DP.dp)
                .clearAndSetSemantics {
                    contentDescription = barAria
                },
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { trackHeightPx = (it.height - 2 * padPx).coerceAtLeast(0f) }
                    .pointerInput(listState) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            releaseJob?.cancel()
                            setActive(true)
                            var target = seekTargetAt(down.position.y)
                            fingerHint = previewHintAt(down.position.y)
                            // 按下/拖动都走同一条映射（单击 = 一次按下）：手势块是 RestrictedSuspend
                            // scope，滚动交给上面的 CONFLATED 通道串行消费。
                            seekRequests.trySend(target)
                            val slop = viewConfiguration.touchSlop
                            var dragging = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                if (!dragging && abs(change.position.y - down.position.y) > slop) dragging = true
                                if (dragging) {
                                    target = seekTargetAt(change.position.y)
                                    fingerHint = previewHintAt(change.position.y)
                                    seekRequests.trySend(target)
                                    change.consume()
                                }
                            }
                            // 抬手后轨道保持粗 300ms 再回落（PLAN §1.3）：这段也算「用户主动」，
                            // 阅读锚点不得把刚跳到的位置拽回去。
                            releaseJob = scope.launch {
                                delay(SCROLL_BAR_ACTIVE_HOLD_MS)
                                setActive(false)
                                fingerHint = null
                            }
                        }
                    },
            ) {
                val trackHeight = (size.height - 2 * padPx).coerceAtLeast(0f)
                if (trackHeight <= 0f) return@Canvas
                val centerX = size.width / 2f
                val left = centerX - railPx / 2f
                val radius = CornerRadius(railPx / 2f)
                drawRoundRect(
                    color = scheme.onSurfaceVariant.copy(alpha = 0.18f),
                    topLeft = Offset(left, trackTopPx),
                    size = Size(railPx, trackHeight),
                    cornerRadius = radius,
                )
                if (active && tickCount > 0) {
                    // 刻度：按下/拖动中才显示，按**序号均分**（[markRatio]，PLAN §0.1）——
                    // user = 轨道宽 + 2dp 的亮色（primary），ai = 4dp 的暗色半透明（onSurfaceVariant 55%）。
                    val userTickWidth = railPx + 2.dp.toPx()
                    for (k in 0 until tickCount) {
                        val y = trackTopPx + markRatio(k, tickCount) * trackHeight
                        val kind = if (degraded) localTicks[k].kind else marks[k].kind
                        val (width, color) = when (kind) {
                            TickKind.USER -> userTickWidth to scheme.primary
                            TickKind.AI -> aiTickWidthPx to scheme.onSurfaceVariant.copy(alpha = 0.55f)
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(centerX - width / 2f, y - tickHeightPx / 2f),
                            size = Size(width, tickHeightPx),
                            cornerRadius = CornerRadius(tickHeightPx / 2f),
                        )
                    }
                    if (degraded) {
                        // 降级标识（PLAN §0.1）：服务端 marks 不可用 ⇒ 刻度只覆盖已加载范围。
                        // 轨道顶端一枚超小点，肉眼几乎不占地方但一眼能看出是降级态。
                        drawCircle(
                            color = scheme.error.copy(alpha = 0.8f),
                            radius = degradedDotPx,
                            center = Offset(centerX, trackTopPx),
                        )
                    }
                }
                if (contentPx > 0f || !degraded) {
                    // 块高：比例先过像素闸（96px 上限 / 6px 下限，≥13 个刻度退回纯比例）。
                    val blockHeight = windowHeightPx(
                        ratio = window.heightRatio,
                        railPx = trackHeight,
                        maxPx = blockMaxPx,
                        minPx = windowMinPx,
                    ).coerceAtMost(trackHeight)
                    // 块顶再夹一次：到底时不许把块画到轨道外面（与 web 的 `windowBoxPx` 同口径）。
                    val blockTop = (trackTopPx + window.topRatio * trackHeight)
                        .coerceIn(trackTopPx, trackTopPx + (trackHeight - blockHeight).coerceAtLeast(0f))
                    drawRoundRect(
                        color = if (active) {
                            scheme.primary.copy(alpha = 0.85f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                        topLeft = Offset(left, blockTop),
                        size = Size(railPx, blockHeight),
                        cornerRadius = radius,
                    )
                }
            }
        }
        // 预览只做提示：拖动到哪个刻度就给那条刻度的正文首行（两类刻度都参与）。
        val hoveredPreview = if (active) fingerHint else null
        if (hoveredPreview != null && trackHeightPx > 0f) {
            val previewHeightPx = with(density) { 30.dp.toPx() }
            val y = padPx + hoveredPreview.ratio * trackHeightPx
            val offsetY = (y - previewHeightPx / 2f)
                .coerceIn(0f, (boxHeightPx - previewHeightPx).coerceAtLeast(0f))
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = (SCROLL_BAR_TOUCH_WIDTH_DP + 6f).dp)
                    .offset { IntOffset(0, offsetY.roundToInt()) },
            ) {
                Surface(shape = RoundedCornerShape(8.dp), color = scheme.surfaceVariant) {
                    Text(
                        hoveredPreview.text,
                        fontSize = 12.sp,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = SCROLL_BAR_PREVIEW_MAX_WIDTH_DP.dp)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}
