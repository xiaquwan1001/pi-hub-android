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
 * 会话右侧进度条（chat-scroll-r1 S1–S4，chat-scroll-r2 去吸附）。口径见
 * `.pi/plans/chat-scroll-r2/PLAN.md` §1：
 *
 * - 列表是 reverseLayout（第 0 项 = 最底部），所以「内容里的位置」一律从**底部**量；
 * - 一段 = 一轮，一轮出**两个**刻度（r4 lane T，口径见 `.pi/plans/r4-web-update/PLAN.md` §6.1）：
 *   `USER` = 该轮 user 消息上边缘，`AI` = 该轮最后一条**定稿且有正文**的回答上边缘；
 * - 点/拖是**线性映射**：手指位移按轨道比例映射到内容位移（`dragScrollOffset`），不吸附段首；
 *   刻度只作标记与预览文案提示，不参与落点；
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

/** 抬手后轨道保持粗的时长（ms）。 */
internal const val SCROLL_BAR_ACTIVE_HOLD_MS = 300L

/** 刻度种类：`USER` = 用户发言（该轮轮首），`AI` = 该轮正式回答（轮内最后一条定稿有正文的 assistant）。 */
internal enum class TickKind { USER, AI }

/** 一个刻度：`index` 是**逆序列表下标**（升序 = 从新到旧，与 `reversed` 同序）。 */
internal data class TickMark(
    val index: Int,
    val kind: TickKind,
    /** 拖动预览：该条正文首行（≤40 字；无正文用「（附件）」）。 */
    val preview: String,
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
 * `items` 是**逆序**列表（第 0 项 = 最底部/最新），所以「轮内最后一条」= 该轮区间里**下标最小**的
 * assistant（先扫到的那个）。返回按 index 升序（= 从新到旧）。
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
    if (line.isEmpty()) return "（附件）"
    return if (line.length > SCROLL_BAR_PREVIEW_MAX_CHARS) line.take(SCROLL_BAR_PREVIEW_MAX_CHARS) + "…" else line
}

/**
 * 手指 y（轨道内坐标）→ 内容里距底部的目标位置（chat-scroll-r2 §1.1 的**线性**映射）：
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

/** 段首刻度在轨道上的 y 比例（0 = 顶）：段首在该项**上边缘**。 */
internal fun tickRatio(segment: ScrollSegment, contentPx: Float): Float =
    if (contentPx <= 0f) 0f else (1f - segment.startPxFromBottom / contentPx).coerceIn(0f, 1f)

/**
 * 会话右侧进度条叠层（S1–S4，R2 去吸附）。放在列表的 `Box` 里，`Alignment.CenterEnd` + 18dp 宽：
 * 视觉轨道细（3dp），按下变粗（6dp），拖动时左侧浮出「离手指最近的那个刻度」预览；
 * 刻度分两种（r4 lane T）：user 轮首 = 亮色长刻度，ai 回答 = 暗色短刻度；
 * 落点=手指位置的**线性映射**（无吸附、无动画），刻度只作标记/预览提示。
 */
@Composable
internal fun ChatScrollBar(
    listState: LazyListState,
    items: List<DisplayItem>,
    modifier: Modifier = Modifier,
    /** 手势/线性拖拽进行中（MessageList 据此暂停阅读锚点 Restore，不把程序滚动又拽回去）。 */
    activeState: MutableState<Boolean>? = null,
    /**
     * 展开补偿进行中（mobile-r15 #1）：这一段的可见高度/窗口是跳变的中间帧，不进高度表
     * （否则进度条会把中间值当成真高度，段位与窗口块跟着偏）。补偿结束那一帧再落账。
     */
    expandingState: State<Boolean>? = null,
    /** 本次落点在逆序列表里的下标（0 = 贴底）：>0 表示用户已离开底部（调用方据此关跟随闩锁）。 */
    onSeek: (Int) -> Unit = {},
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
    val onSeekRef by rememberUpdatedState(onSeek)
    // 手指当前指向的「距底部内容位置」：拖动预览只拿它找最近的轮首文案，不影响落点。
    var fingerOffsetFromBottom by remember { mutableStateOf<Float?>(null) }
    var releaseJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val railWidthDp by animateFloatAsState(
        targetValue = if (active) SCROLL_BAR_RAIL_ACTIVE_DP else SCROLL_BAR_RAIL_IDLE_DP,
        animationSpec = tween(220),
        label = "chatScrollBarRailWidth",
    )

    /** 轨道内 y（含 8dp 上留白）→ 距底部的目标内容位置（线性映射，与段首无关）。 */
    fun offsetAt(y: Float): Float {
        val current = frameRef
        val trackHeight = trackHeightRef
        if (trackHeight <= 0f) return 0f
        return dragScrollOffset(
            current.layout,
            (y - padPx).coerceIn(0f, trackHeight),
            trackHeight,
            current.viewportPx,
        )
    }

    /**
     * 把「距底部的目标位置」滚到位（PLAN R2 §1.1）：在高度表里找到包含 [targetFromBottom] 的条目，
     * `scrollToItem(index, offset)` 落到「该条目已有 offset px 滚出视口下沿」的位置——
     * 即 `offsetFromBottom == target`。高度表与窗口块/刻度同源，所以落点与手指位置在同一坐标系里
     * 线性对应；无动画、无吸附、不看段首。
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
    val seekRequests = remember { Channel<Float>(Channel.CONFLATED) }
    LaunchedEffect(listState) {
        for (target in seekRequests) {
            runCatching { seekToOffsetFromBottom(target) }
        }
    }

    Box(
        modifier = modifier.onSizeChanged { boxHeightPx = it.height.toFloat() },
    ) {
        val railPx = with(density) { railWidthDp.dp.toPx() }
        val tickHeightPx = with(density) { SCROLL_BAR_TICK_HEIGHT_DP.dp.toPx() }
        val aiTickWidthPx = with(density) { SCROLL_BAR_AI_TICK_WIDTH_DP.dp.toPx() }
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
                            setActive(true)
                            var offset = offsetAt(down.position.y)
                            fingerOffsetFromBottom = offset
                            // 按下/拖动都走同一条线性映射（单击 = 一次按下）：手势块是 RestrictedSuspend
                            // scope，滚动交给上面的 CONFLATED 通道串行消费。
                            seekRequests.trySend(offset)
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
                                    offset = offsetAt(change.position.y)
                                    fingerOffsetFromBottom = offset
                                    seekRequests.trySend(offset)
                                    change.consume()
                                }
                            }
                            // 抬手后轨道保持粗 300ms 再回落（PLAN §1.3）。
                            releaseJob = scope.launch {
                                delay(SCROLL_BAR_ACTIVE_HOLD_MS)
                                setActive(false)
                                fingerOffsetFromBottom = null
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
                    // 刻度：按下/拖动中才显示，两种一眼可分（PLAN §6.1）——
                    // user = 轨道宽 + 2dp 的亮色（primary），ai = 4dp 的暗色半透明（onSurfaceVariant 55%）。
                    val userTickWidth = railPx + 2.dp.toPx()
                    segments.forEach { segment ->
                        val y = trackTopPx + tickRatio(segment, contentPx) * trackHeight
                        val (width, color) = when (segment.kind) {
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
        // 预览只做提示：取「离手指最近的那个刻度」的正文首行（两类刻度都参与），落点仍是上面的线性映射。
        val hovered = if (active) {
            fingerOffsetFromBottom?.let { offset ->
                segments.firstOrNull { it.index == nearestSegmentIndex(segments, offset) }
            }
        } else null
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
