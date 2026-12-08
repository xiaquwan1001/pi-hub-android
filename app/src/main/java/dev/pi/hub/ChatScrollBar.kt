package dev.pi.hub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 会话右侧进度条（chat-scroll-r1 S1–S4）。口径见 `.pi/plans/chat-scroll-r1/PLAN.md` §1：
 *
 * - 列表是 reverseLayout（第 0 项 = 最底部），所以「内容里的位置」一律从**底部**量；
 * - 一段 = 一轮，段首 = `DisplayItem.Single` 且 `role == "user"` 的条目；
 * - 点/拖只吸附到**段首**（用户要的是「定位到每段发言的开头」，不是任意像素比例）；
 * - 常驻 3dp、按住 6dp；只有 18dp 竖条内起手才接管手势，正文不被挤占。
 *
 * 几何/映射全部是纯函数（单测 `ChatScrollBarTest`），Compose 层只负责订阅布局与画图。
 */

/** 手势命中区宽度：只有这条竖条内起手才被进度条接管，其它区域照常滚动列表。 */
internal const val SCROLL_BAR_TOUCH_WIDTH_DP = 18f

/** 常态轨道宽（用户要求「细」）。 */
internal const val SCROLL_BAR_RAIL_IDLE_DP = 3f

/** 按下/拖动中的轨道宽（比常态粗一点点）。 */
internal const val SCROLL_BAR_RAIL_ACTIVE_DP = 6f

/** 轨道上下留白（dp），避免顶到屏幕边缘。 */
internal const val SCROLL_BAR_VERTICAL_PADDING_DP = 8f

/** 段首刻度线高度（dp）；按下才画，平时不留噪点。 */
internal const val SCROLL_BAR_TICK_HEIGHT_DP = 2f

/** 拖动预览气泡最大宽度（dp）。 */
internal const val SCROLL_BAR_PREVIEW_MAX_WIDTH_DP = 180f

/** 预览文案最多字符数（超出加省略号）。 */
internal const val SCROLL_BAR_PREVIEW_MAX_CHARS = 40

/** 还没测得高度的条目用的估值（px）。 */
internal const val SCROLL_BAR_ESTIMATED_ROW_PX = 200f

/** 可见窗口块的最小/最大高度比例（块不短于 6dp 视觉，最长不超过半屏）。 */
internal const val SCROLL_BAR_WINDOW_MIN_RATIO = 0.06f
internal const val SCROLL_BAR_WINDOW_MAX_RATIO = 0.55f

/** 抬手后轨道保持粗的时长（ms）。 */
internal const val SCROLL_BAR_ACTIVE_HOLD_MS = 300L

/** 一个段首：`index` 是**逆序列表下标**（升序 = 从新到旧，与 `reversed` 同序）。 */
internal data class ScrollSegment(
    val index: Int,
    /** 段首项（轮首 user 消息）**上边缘**距内容底部的 px = `Σ_{j<=index} h_j`。 */
    val startPxFromBottom: Float,
    /** 拖动预览：该轮 user 消息正文首行（≤40 字；无正文用「（附件）」）。 */
    val preview: String,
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
 * 每项高度：已测得的直接抄 `heights`（key -> px），未测得的用**已测得项的中位数**估；
 * 一个都没测得（首帧）用 [SCROLL_BAR_ESTIMATED_ROW_PX]。
 */
internal fun estimatedRowHeights(items: List<DisplayItem>, heights: Map<Long, Float>): List<Float> {
    val measured = items.mapNotNull { heights[it.key] }.sorted()
    val fallback = if (measured.isEmpty()) SCROLL_BAR_ESTIMATED_ROW_PX else measured[measured.size / 2]
    return items.map { heights[it.key] ?: fallback }
}

/**
 * 内容布局：累计高度给出每个段首距底部的像素位置（PLAN §1.2）。
 * 空内容 ⇒ `contentPx = 0`、无段首（进度条不画窗口块）。
 */
internal fun layoutScrollSegments(items: List<DisplayItem>, heights: Map<Long, Float>): ScrollLayout {
    val rows = estimatedRowHeights(items, heights)
    var contentPx = 0f
    rows.forEach { contentPx += it }
    if (contentPx <= 0f) return ScrollLayout(emptyList(), rows, 0f)
    val starts = segmentStarts(items)
    val segments = ArrayList<ScrollSegment>(starts.size)
    var sum = 0f
    var next = 0
    rows.forEachIndexed { index, height ->
        sum += height
        if (next < starts.size && starts[next] == index) {
            segments += ScrollSegment(index, sum, previewOf(items[index]))
            next++
        }
    }
    return ScrollLayout(segments, rows, contentPx)
}

/**
 * 拖动预览文案：取该段 user 消息正文的**首个非空行**，超过 [SCROLL_BAR_PREVIEW_MAX_CHARS] 截断加省略号；
 * 只有附件（正文为空）给「（附件）」。非段首条目返回空串。
 */
internal fun previewOf(item: DisplayItem): String {
    val msg = (item as? DisplayItem.Single)?.msg ?: return ""
    val line = msg.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    if (line.isEmpty()) return "（附件）"
    return if (line.length > SCROLL_BAR_PREVIEW_MAX_CHARS) line.take(SCROLL_BAR_PREVIEW_MAX_CHARS) + "…" else line
}

/** 手指 y 换算成「内容里距底部的目标位置」（PLAN §1.2 的映射）。 */
internal fun targetFromBottomPx(
    fingerY: Float,
    railHeightPx: Float,
    contentPx: Float,
    viewportPx: Float,
): Float {
    if (railHeightPx <= 0f || contentPx <= 0f) return 0f
    val p = (fingerY / railHeightPx).coerceIn(0f, 1f)
    return (1f - p) * contentPx - viewportPx
}

/** 离目标位置最近的段首在逆序列表里的下标；没有段首返回 -1。 */
internal fun nearestSegmentIndex(segments: List<ScrollSegment>, targetFromBottomPx: Float): Int =
    segments.minByOrNull { abs(it.startPxFromBottom - targetFromBottomPx) }?.index ?: -1

/** 手指 y（轨道内坐标）→ 吸附到哪一段（-1 = 无段首）。 */
internal fun segmentIndexForFinger(
    layout: ScrollLayout,
    fingerY: Float,
    railHeightPx: Float,
    viewportPx: Float,
): Int = nearestSegmentIndex(
    layout.segments,
    targetFromBottomPx(fingerY, railHeightPx, layout.contentPx, viewportPx),
)

/**
 * 可见窗口块：`offsetFromBottomPx = Σ_{j<first} h_j + firstVisibleItemScrollOffset`，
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

/**
 * 吸附补偿距离（纯函数）：`scrollToItem(i)` 把目标顶到视口下沿，要让它上边缘贴视口上沿
 * 还需要滚动 `h_i - V`（h_i = 目标高、V = 视口高）。短消息为负（往新的方向回退）、超长消息为正。
 * 符号如何落到 `scrollBy` 由 `seekToSegment` 的 1px 探针实测（reverseLayout 下与直觉相反）。
 */
internal fun seekDeltaPx(itemSizePx: Float, viewportPx: Float): Float = itemSizePx - viewportPx

/** 段首刻度在轨道上的 y 比例（0 = 顶）：段首在该项**上边缘**。 */
internal fun tickRatio(segment: ScrollSegment, contentPx: Float): Float =
    if (contentPx <= 0f) 0f else (1f - segment.startPxFromBottom / contentPx).coerceIn(0f, 1f)

/**
 * 会话右侧进度条叠层（S1–S4）。放在列表的 `Box` 里，`Alignment.CenterEnd` + 18dp 宽：
 * 视觉轨道细（3dp），按下变粗（6dp），拖动时左侧浮出目标段预览；松手/单击都吸附到最近段首。
 */
@Composable
internal fun ChatScrollBar(
    listState: LazyListState,
    items: List<DisplayItem>,
    modifier: Modifier = Modifier,
    /** 手势/吸附进行中（MessageList 据此暂停阅读锚点 Restore，不把程序滚动又拽回去）。 */
    activeState: MutableState<Boolean>? = null,
    /** 本次吸附到的段首下标（0 = 最新）：>0 时调用方应关掉自动跟随闩锁。 */
    onSeek: (Int) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val padPx = with(density) { SCROLL_BAR_VERTICAL_PADDING_DP.dp.toPx() }
    // 已测得的高度按 key 记住：滑出屏幕的条目仍然有真值，未测得的用中位数估（PLAN §1.2）。
    val heights = remember(items) { mutableStateMapOf<Long, Float>() }
    LaunchedEffect(listState, items) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                (info.key as? Long)?.let { key -> key to info.size.toFloat() }
            }
        }.collect { measured -> measured.forEach { (key, px) -> heights[key] = px } }
    }
    // 只在「高度表 / 可见窗口」变化时重算，不每帧重排（PLAN §4）。
    val frame by remember(listState, items) {
        derivedStateOf {
            val info = listState.layoutInfo
            val viewportPx = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
            val layout = layoutScrollSegments(items, heights)
            ScrollBarFrame(
                layout = layout,
                viewportPx = viewportPx,
                window = visibleWindow(
                    layout,
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    viewportPx,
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
    LaunchedEffect(active) { activeState?.value = active }
    var hoveredIndex by remember { mutableStateOf(-1) }
    var releaseJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val railWidthDp by animateFloatAsState(
        targetValue = if (active) SCROLL_BAR_RAIL_ACTIVE_DP else SCROLL_BAR_RAIL_IDLE_DP,
        animationSpec = tween(220),
        label = "chatScrollBarRailWidth",
    )

    /** 轨道内 y（含 8dp 上留白）→ 目标段首下标（-1 = 内容为空）。 */
    fun segmentAt(y: Float): Int {
        val current = frameRef
        val trackHeight = trackHeightRef
        if (trackHeight <= 0f || current.layout.contentPx <= 0f) return -1
        return segmentIndexForFinger(
            current.layout,
            (y - padPx).coerceIn(0f, trackHeight),
            trackHeight,
            current.viewportPx,
        )
    }

    /**
     * 吸附到某段：让段首（该轮 user 消息）的**上边缘贴视口上沿**（PLAN S2 的验收口径）。
     *
     * reverseLayout 下 `scrollToItem(i)` 会把目标顶到视口**下沿**，还差一段距离 `d = h_i - V`
     * （h_i = 目标高度、V = 视口高度；高消息 d>0、短消息 d<0，同一公式）。
     * 距离用「滚动位置 U 的增量」表达，方向先用 1px 探针实测（`scrollBy` 的正负在 reverseLayout
     * 下与直觉相反，且各 Compose 版本可能不同）——不猜符号，也不依赖 item.offset 的口径。
     */
    suspend fun seekToSegment(index: Int) {
        if (index <= 0) {
            runCatching { listState.scrollToItem(0) }
            onSeek(0)
            return
        }
        onSeek(index)
        runCatching { listState.scrollToItem(index) }
        withFrameNanos { }
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
        val d = seekDeltaPx(item.size.toFloat(), viewport)
        if (abs(d) < 2f) return

        // U 的单调近似（比 item.offset 的符号口径可靠）：index 变大或同 index 偏移变大 = 往旧的方向。
        fun scrolledTowardOlder(before: Pair<Int, Int>): Boolean {
            val after = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            return after.first > before.first || (after.first == before.first && after.second > before.second)
        }
        val u0 = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        runCatching { listState.scrollBy(1f) }
        withFrameNanos { }
        var positiveGoesOlder = scrolledTowardOlder(u0)
        if (listState.firstVisibleItemIndex == u0.first && listState.firstVisibleItemScrollOffset == u0.second) {
            // +1 被钳位（已在边界）：反向探一次
            runCatching { listState.scrollBy(-1f) }
            withFrameNanos { }
            positiveGoesOlder = !scrolledTowardOlder(u0)
            runCatching { listState.scrollBy(1f) }
        } else {
            runCatching { listState.scrollBy(-1f) }
        }
        withFrameNanos { }
        // 要让 U 增加 d（往旧的方向为正）：正向探针成立就 +d，否则 -d。
        runCatching { listState.scrollBy(if (positiveGoesOlder) d else -d) }
        withFrameNanos { }

        // 闭环修正（最多 3 次）：上面的 d 只吃「scrollToItem 后立即测到的 item.size」，
        // 高度表/间距的估计误差会把段首落在视口上方或下方一点。这里按**屏幕实测**残余量再滚，
        // 与初值无关地收敛到「目标上边缘贴视口上沿」（真机 S2 的验收口径）。
        repeat(3) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
            val top = (info.viewportEndOffset - item.offset - item.size).toFloat()
            val residual = top - info.viewportStartOffset
            if (abs(residual) <= 8f) return
            runCatching { listState.scrollBy(if (positiveGoesOlder) residual else -residual) }
            withFrameNanos { }
        }
    }

    Box(
        modifier = modifier.onSizeChanged { boxHeightPx = it.height.toFloat() },
    ) {
        val railPx = with(density) { railWidthDp.dp.toPx() }
        val tickHeightPx = with(density) { SCROLL_BAR_TICK_HEIGHT_DP.dp.toPx() }
        val windowMinPx = with(density) { 6.dp.toPx() }
        val trackTopPx = padPx
        val visible = frame
        val window = visible.window
        val contentPx = visible.layout.contentPx
        val segments = visible.layout.segments
        // 手势与轨道只占右缘 18dp；预览气泡放到它**左边**（满宽可用）。
        // 旧写法把预览放在 18dp 容器里 + padding(end=18dp) ⇒ 可用宽度 0，真机 S3 实测不可见。
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(SCROLL_BAR_TOUCH_WIDTH_DP.dp)
                .clearAndSetSemantics { contentDescription = "会话进度条" },
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { trackHeightPx = (it.height - 2 * padPx).coerceAtLeast(0f) }
                    .pointerInput(listState) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            releaseJob?.cancel()
                            active = true
                            var target = segmentAt(down.position.y)
                            if (target >= 0) {
                                hoveredIndex = target
                                // 手势块是 RestrictedSuspend scope：滚动交给外部的 composition scope。
                                val snapTo = target
                                scope.launch { runCatching { seekToSegment(snapTo) } }
                            }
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
                                    target = segmentAt(change.position.y)
                                    if (target >= 0 && target != hoveredIndex) {
                                        hoveredIndex = target
                                        val snapTo = target
                                        scope.launch { runCatching { seekToSegment(snapTo) } }
                                    }
                                    change.consume()
                                }
                            }
                            // 抬手后轨道保持粗 300ms 再回落（PLAN §1.3）。
                            releaseJob = scope.launch {
                                delay(SCROLL_BAR_ACTIVE_HOLD_MS)
                                active = false
                                hoveredIndex = -1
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
                if (active && contentPx > 0f) {
                    // 段首刻度：按下才显示（宽度 = 轨道宽 + 2dp）。
                    val tickWidth = railPx + 2.dp.toPx()
                    segments.forEach { segment ->
                        val y = trackTopPx + tickRatio(segment, contentPx) * trackHeight
                        drawRoundRect(
                            color = scheme.onSurfaceVariant.copy(alpha = 0.45f),
                            topLeft = Offset(centerX - tickWidth / 2f, y - tickHeightPx / 2f),
                            size = Size(tickWidth, tickHeightPx),
                            cornerRadius = CornerRadius(tickHeightPx / 2f),
                        )
                    }
                }
                if (contentPx > 0f) {
                    val blockTop = trackTopPx + window.topRatio * trackHeight
                    val blockHeight = (window.heightRatio * trackHeight)
                        .coerceIn(windowMinPx, trackHeight)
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
        val hovered = segments.firstOrNull { it.index == hoveredIndex }
        if (active && hovered != null && contentPx > 0f && trackHeightPx > 0f) {
            val previewHeightPx = with(density) { 30.dp.toPx() }
            val y = padPx + tickRatio(hovered, contentPx) * trackHeightPx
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
                        hovered.preview,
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
