package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ui-r17 T4：排队中消息的展示纯函数（面板列表 / 徽标 / 空态 / 本地撤回）。
 *
 * 服务端单项操作（clear → 改一项 → 重投）由 `pi-hub/test/queue-ops.mjs` 钉住；
 * 这里只管客户端「怎么把两条队列摊成面板」以及按钮可用态。
 */
class QueueOpsTest {

    @Test
    fun `插队在前排队在后，下标按各自队列计`() {
        val items = queuedMessages(listOf("A", "B"), listOf("C"))
        assertEquals(
            listOf(
                QueuedMessage(QUEUE_KIND_STEERING, 0, "A"),
                QueuedMessage(QUEUE_KIND_STEERING, 1, "B"),
                QueuedMessage(QUEUE_KIND_FOLLOW_UP, 0, "C"),
            ),
            items,
        )
        // 撤回/编辑要带**该队列内**的下标（服务端按 kind+index 定位），不能是合并后的序号
        assertEquals(listOf("steering:0", "steering:1", "followUp:0"), items.map { it.key })
    }

    @Test
    fun `空队列摊平为空列表且动作不可用`() {
        assertTrue(queuedMessages(emptyList(), emptyList()).isEmpty())
        assertFalse(queueActionsEnabled(0))
        assertTrue(queueActionsEnabled(1))
        assertNull("0 条不该占输入栏位置", queueBadgeText(0))
    }

    @Test
    fun `面板标题与徽标带计数`() {
        assertEquals("队列", queuePanelLabel(0))
        assertEquals("队列 2", queuePanelLabel(2))
        assertEquals("队列 1", queueBadgeText(1))
    }

    @Test
    fun `空态文案`() {
        assertEquals("排队中无消息", queueEmptyHint())
    }

    @Test
    fun `底部弹出面板标题走 i18n（0 条与有排队同一标题）`() {
        // 正控：queue.sheetTitle 在 zh-CN/en 两表有值，标题函数跟着 locale 走。
        assertEquals("排队中消息", ZH_CN.getValue("queue.sheetTitle"))
        assertEquals("Queued messages", EN.getValue("queue.sheetTitle"))
        assertEquals("0 条也显示面板标题（空列表由 queueEmptyHint 说明）", "排队中消息", queueSheetTitle(0))
        assertEquals("排队 2 条标题仍是「排队中消息」", "排队中消息", queueSheetTitle(2))
        assertEquals("en 标题", "Queued messages", Strings.tAt(LOCALE_MODE_EN, "queue.sheetTitle"))
        // 阴性控制：标题不得退化成空态文案；负数是坏入参必须被拒（不静默吞掉）。
        assertNotEquals("标题不能是空态文案", queueEmptyHint(), queueSheetTitle(1))
        assertThrows(IllegalArgumentException::class.java) { queueSheetTitle(-1) }
    }

    @Test
    fun `本地撤回不越界且不动原表`() {
        val before = listOf("A", "B", "C")
        assertEquals(listOf("A", "C"), queueWithout(before, 1))
        assertEquals(before, queueWithout(before, 9))
        assertEquals(before, queueWithout(before, -1))
        assertEquals("原表不变（服务端返回前只是即时反馈）", listOf("A", "B", "C"), before)
    }

    @Test
    fun `尾注剥离：只剥尾部连续的附件行并还原路径`() {
        val stripped = stripQueuedAttachments("看这个\n\n[附件] /tmp/a.pdf\n[附件] /tmp/b.png")
        assertEquals("看这个", stripped.text)
        assertEquals(listOf("/tmp/a.pdf", "/tmp/b.png"), stripped.paths)
    }

    @Test
    fun `只剥尾部：正文中间的附件同样文案不动`() {
        val stripped = stripQueuedAttachments("看 [附件] /tmp/a\n中间\n[附件] /tmp/x")
        assertEquals("看 [附件] /tmp/a\n中间", stripped.text)
        assertEquals(listOf("/tmp/x"), stripped.paths)
        assertEquals("没有尾注", stripQueuedAttachments("没有尾注").text)
    }

    @Test
    fun `队列展示文本隐藏附件尾注（列表不再画机器文案）`() {
        assertEquals("看这个", queueDisplayText("看这个\n\n[附件] /tmp/a.pdf"))
        assertEquals("纯正文", queueDisplayText("纯正文"))
    }

    @Test
    fun `dequeuePlan：steering 在前 followUp 在后、空行分隔、排在当前草稿之前`() {
        val plan = dequeuePlan(
            steering = listOf("A\n\n[附件] /p/a"),
            followUp = listOf("B"),
            currentText = "草稿",
        )
        assertEquals(2, plan.count)
        assertEquals("A\n\nB\n\n草稿", plan.text)
        assertEquals(listOf("A", "B"), plan.rows.map { it.text })
    }

    @Test
    fun `dequeuePlan：当前草稿空白不产生尾随空行，0 条时原样返回草稿`() {
        val plan = dequeuePlan(listOf("A"), listOf("B"), "   ")
        assertEquals("A\n\nB", plan.text)
        val empty = dequeuePlan(emptyList(), emptyList(), "保留")
        assertEquals(0, empty.count)
        assertEquals("保留", empty.text)
        assertTrue(empty.rows.isEmpty())
    }

    @Test
    fun `dequeuePlan：每条先剥掉附件尾注（附件项正文为空也不抛）`() {
        val plan = dequeuePlan(emptyList(), listOf("[附件] /tmp/only.png"), "草稿")
        assertEquals(1, plan.count)
        assertEquals("草稿", plan.text)
        assertEquals(listOf(""), plan.rows.map { it.text })
    }

    // ---------- queue-reorder-r1 Stage 3：与 web model-queue.js 同口径 ----------

    private fun item(
        id: String?,
        kind: String,
        index: Int,
        text: String,
        source: String = QUEUE_SOURCE_USER,
        tag: QueueSourceTag? = null,
        locked: Boolean = false,
    ): QueueItem = QueueItem(id = id, kind = kind, index = index, text = text, source = source, sourceTag = tag, locked = locked)

    private fun rowsOf(steering: List<Pair<String, String>>, followUp: List<Pair<String, String>>): List<QueueItem> =
        steering.mapIndexed { i, (id, text) -> item(id, QUEUE_KIND_STEERING, i, text) } +
            followUp.mapIndexed { i, (id, text) -> item(id, QUEUE_KIND_FOLLOW_UP, i, text) }

    @Test
    fun `queueItemsOf：新帧按 items 归一 kind 内下标并重排 steering 在前`() {
        val items = listOf(
            item("q3", QUEUE_KIND_FOLLOW_UP, 9, "C", source = QUEUE_SOURCE_UNKNOWN, locked = false),
            item("q1", QUEUE_KIND_STEERING, 7, "A", source = QUEUE_SOURCE_SYSTEM, tag = QueueSourceTag("auto", "timer")),
            item("q2", QUEUE_KIND_STEERING, 8, "B"),
        )
        val rows = queueItemsOf(listOf("A", "B"), listOf("C"), items)
        assertEquals(listOf("q1", "q2", "q3"), rows.map { it.id })
        assertEquals(listOf(QUEUE_KIND_STEERING, QUEUE_KIND_STEERING, QUEUE_KIND_FOLLOW_UP), rows.map { it.kind })
        assertEquals(listOf(0, 1, 0), rows.map { it.index })
        assertTrue(rows.none { it.legacy })
        assertEquals(QUEUE_SOURCE_SYSTEM, rows[0].source)
        assertEquals(QueueSourceTag("auto", "timer"), rows[0].sourceTag)
        assertEquals("非法 source（如 plugin）收口为 unknown", QUEUE_SOURCE_UNKNOWN, rows[2].source)
        assertTrue(queueSupportsReorder(rows))
        val noId = queueItemsOf(emptyList(), emptyList(), listOf(QueueItem(kind = QUEUE_KIND_STEERING, index = 0, text = "A")))
        assertTrue("缺 id 的行不支持新控件", noId.all { it.id == null })
        assertFalse(queueSupportsReorder(emptyList()))
    }

    @Test
    fun `旧帧兼容：无 items 时合成为 legacy 行且不支持新控件`() {
        val rows = queueItemsOf(listOf("A", "B"), listOf("C"), null)
        assertEquals(listOf("A", "B", "C"), rows.map { it.text })
        assertEquals(listOf(0, 1, 0), rows.map { it.index })
        assertTrue(rows.all { it.legacy && it.id == null && it.source == QUEUE_SOURCE_UNKNOWN && !it.locked })
        assertFalse("旧服务端帧不支持改序/切 kind 控件", queueSupportsReorder(null))
        assertFalse("空 items 也算旧帧/无控件", queueSupportsReorder(emptyList()))
        val emptyItems = queueItemsOf(emptyList(), emptyList(), emptyList())
        assertTrue(emptyItems.isEmpty())
    }

    @Test
    fun `同 kind 改序：上移下移 splice 语义、其余项相对顺序不变`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B", "c" to "C"), listOf("x" to "X"))
        val up = movePlan(rows, "b", QUEUE_KIND_STEERING, 0)!!
        assertEquals(listOf("B", "A", "C", "X"), up.next.map { it.text })
        assertEquals(listOf("b", "a", "c", "x"), up.next.map { it.id })
        assertEquals(listOf(0, 1, 2), up.next.filter { it.kind == QUEUE_KIND_STEERING }.map { it.index })
        assertFalse(up.omitIndex)
        assertFalse(up.noop)
        val down = movePlan(rows, "b", QUEUE_KIND_STEERING, 2)!!
        assertEquals(listOf("A", "C", "B", "X"), down.next.map { it.text })
        assertTrue("重复上移到原位不改顺序", movePlan(rows, "a", QUEUE_KIND_STEERING, 0)!!.noop)
    }

    @Test
    fun `切 kind 保持原相对位置：A 从插队 0 切排队落到 followUp 0（不沉底）`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B", "c" to "C"), listOf("x" to "X"))
        val plan = toggleKindPlan(rows, "a")!!
        assertEquals(QUEUE_KIND_FOLLOW_UP, plan.toKind)
        assertEquals(0, plan.toIndex)
        assertEquals(listOf("B", "C", "A", "X"), plan.next.map { it.text })
        assertEquals(listOf("b", "c", "a", "x"), plan.next.map { it.id })
        assertTrue("切 kind 请求省略 to.index", plan.omitIndex)
        assertEquals(QueueKindTarget(QUEUE_KIND_FOLLOW_UP, 0), toggleKindTarget(rows[0], rows))
    }

    @Test
    fun `切 kind 保持原相对位置：X 从排队 0 切插队置顶 steering 0`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B", "c" to "C"), listOf("x" to "X"))
        val plan = toggleKindPlan(rows, "x")!!
        assertEquals(QUEUE_KIND_STEERING, plan.toKind)
        assertEquals(0, plan.toIndex)
        assertEquals(listOf("X", "A", "B", "C"), plan.next.map { it.text })
        assertTrue(plan.omitIndex)
        assertEquals(QueueKindTarget(QUEUE_KIND_STEERING, 0), toggleKindTarget(rows.last(), rows))
    }

    @Test
    fun `切 kind 钳制：目标组够长停同槽位，不够长落目标组末尾`() {
        val rows = rowsOf(
            listOf("a" to "A", "b" to "B", "c" to "C"),
            listOf("x" to "X", "y" to "Y", "z" to "Z", "w" to "W", "q" to "Q", "r" to "R"),
        )
        val z = toggleKindPlan(rows, "z")!!
        assertEquals(2, z.toIndex)
        assertEquals(listOf("A", "B", "Z", "C"), z.next.filter { it.kind == QUEUE_KIND_STEERING }.map { it.text })
        val r = toggleKindPlan(rows, "r")!!
        assertEquals("fromIndex 5 钳制到目标组长 3", 3, r.toIndex)
        assertEquals(listOf("A", "B", "C", "R"), r.next.filter { it.kind == QUEUE_KIND_STEERING }.map { it.text })
        // 显式跨 kind 下标（拖动落点）给显式值；省略由服务端/本地同一钳制公式
        val explicit = movePlan(rows, "z", QUEUE_KIND_STEERING, 1)!!
        assertEquals(listOf("A", "Z", "B", "C"), explicit.next.filter { it.kind == QUEUE_KIND_STEERING }.map { it.text })
        assertEquals(1, explicit.toIndex)
    }

    @Test
    fun `同 kind 等价目标与越界：to=index=len 规范化为末尾并判 noop，坏下标返回 null`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), emptyList())
        assertTrue("to.index == 删除前长度 ⇒ 等价末尾（noop）", movePlan(rows, "b", QUEUE_KIND_STEERING, 2)!!.noop)
        assertEquals(1, movePlan(rows, "b", QUEUE_KIND_STEERING, 2)!!.toIndex)
        assertNull("同 kind 必须给下标", movePlan(rows, "a", QUEUE_KIND_STEERING, null))
        assertNull("越界", movePlan(rows, "a", QUEUE_KIND_STEERING, 5))
        assertNull("负数", movePlan(rows, "a", QUEUE_KIND_STEERING, -1))
        assertNull("未知 kind", movePlan(rows, "a", "other", 0))
        assertNull("未知 id", movePlan(rows, "nope", QUEUE_KIND_STEERING, 0))
    }

    @Test
    fun `请求体：同 kind 带 to index，切 kind 省略 to index，expectedVersion 与 opId 可选`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), listOf("x" to "X"))
        val moveBody = queueMoveRequestBody(movePlan(rows, "b", QUEUE_KIND_STEERING, 0)!!, 7, "op-1")
        assertEquals("b", moveBody.itemId)
        assertEquals("steering", moveBody.fromKind)
        assertEquals(1, moveBody.fromIndex)
        assertEquals(0, moveBody.toIndex)
        assertFalse(moveBody.omitIndex)
        assertEquals(7, moveBody.expectedVersion)
        assertEquals("op-1", moveBody.opId)

        val toggleBody = queueMoveRequestBody(toggleKindPlan(rows, "a")!!, 7, "op-2")
        assertEquals("followUp", toggleBody.toKind)
        assertEquals("切 kind 省略 to.index（请求体不带该键）", null, toggleBody.toIndex)
        assertTrue(toggleBody.omitIndex)
        assertEquals(7, toggleBody.expectedVersion)
        assertEquals("op-2", toggleBody.opId)

        val noVersion = queueMoveRequestBody(toggleKindPlan(rows, "a")!!, null, "")
        assertNull(noVersion.expectedVersion)
        assertNull(noVersion.opId)
    }

    @Test
    fun `来源徽标：system 带 tag、unknown 外部、user 无徽标、legacy 不显示，不产 plugin`() {
        val sys = item("q1", QUEUE_KIND_STEERING, 0, "T", source = QUEUE_SOURCE_SYSTEM, tag = QueueSourceTag("auto", "timer"))
        assertEquals("系统通知：auto:timer", sourceBadgeOf(sys))
        val plain = item("q2", QUEUE_KIND_STEERING, 1, "T", source = QUEUE_SOURCE_SYSTEM, tag = null)
        assertEquals("系统通知", sourceBadgeOf(plain))
        val ext = item("q3", QUEUE_KIND_STEERING, 2, "T", source = QUEUE_SOURCE_UNKNOWN)
        assertEquals("外部", sourceBadgeOf(ext))
        val user = item("q4", QUEUE_KIND_STEERING, 3, "T", source = QUEUE_SOURCE_USER)
        assertNull(sourceBadgeOf(user))
        val legacy = item(null, QUEUE_KIND_STEERING, 0, "T", source = QUEUE_SOURCE_SYSTEM, tag = QueueSourceTag("x", null)).copy(legacy = true)
        assertNull("旧帧不显示来源徽标", sourceBadgeOf(legacy))
        val plugin = queueItemsOf(emptyList(), emptyList(), listOf(item("q5", QUEUE_KIND_STEERING, 0, "T", source = "plugin")))
        assertEquals("不产出 plugin：收口成 unknown", QUEUE_SOURCE_UNKNOWN, plugin[0].source)
        assertEquals("外部", sourceBadgeOf(plugin[0]))
    }

    @Test
    fun `首尾与锁定禁用：首项不可上移、末项不可下移、locked 扩展位恒禁用、单飞禁用`() {
        val a = item("a", QUEUE_KIND_STEERING, 0, "A")
        val b = item("b", QUEUE_KIND_STEERING, 1, "B")
        assertFalse(queueMoveEnabled(a, -1, 2, false))
        assertTrue(queueMoveEnabled(a, 1, 2, false))
        assertTrue(queueMoveEnabled(b, -1, 2, false))
        assertFalse(queueMoveEnabled(b, 1, 2, false))
        assertFalse("单飞在途禁用", queueMoveEnabled(a, 1, 2, true))
        val locked = a.copy(locked = true)
        assertFalse("locked 扩展位禁用上移", queueMoveEnabled(locked, 1, 2, false))
        assertFalse("locked 扩展位禁用切 kind", queueKindToggleEnabled(locked, false))
        assertTrue(queueKindToggleEnabled(a, false))
        assertFalse(queueKindToggleEnabled(a, true))
        // 系统项默认不锁（locked 恒 false）：仍可改序/切 kind
        val system = item("s", QUEUE_KIND_STEERING, 0, "【pi:auto】T", source = QUEUE_SOURCE_SYSTEM, locked = false)
        assertTrue(queueKindToggleEnabled(system, false))
        val rows = listOf(system, b.copy(index = 1))
        assertEquals(2, toggleKindPlan(rows, "s")!!.next.size)
    }

    @Test
    fun `跨组拖动第一阶段 stub：dragPlan 跨组返回 null 不产生 move 请求，同组走 movePlan`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), listOf("x" to "X"))
        assertNull("跨组拖动不接线（Stage 4 放开）", dragPlan(rows, "a", QUEUE_KIND_FOLLOW_UP, 0))
        assertNull("跨组拖动（另一方向）同样不接线", dragPlan(rows, "x", QUEUE_KIND_STEERING, 0))
        val same = dragPlan(rows, "b", QUEUE_KIND_STEERING, 0)!!
        assertEquals(listOf("B", "A", "X"), same.next.map { it.text })
    }

    @Test
    fun `附件按 id 对账：切 kind 改序后附件跟着项走，文本守卫防 id 复用串台`() {
        val attA = listOf(QueuedAttachmentEntry(name = "a.png", isImage = true))
        val attB = listOf(QueuedAttachmentEntry(name = "b.png", isImage = true))
        val records = listOf(
            QueuedAttachmentRecord("A", attA, id = "q1"),
            QueuedAttachmentRecord("B", attB, id = "q2"),
        )
        // 改序后 q2 在前：附件跟着 id 走
        val movedRows = listOf(
            item("q2", QUEUE_KIND_STEERING, 0, "B"),
            item("q1", QUEUE_KIND_FOLLOW_UP, 0, "A"),
        )
        val reordered = reconcileQueuedAttachments(records, movedRows)
        assertEquals(listOf("q2", "q1"), reordered.map { it.id })
        assertEquals("B", reordered[0].text)
        assertEquals(attB, reordered[0].attachments)

        // id 复用但文本不符 ⇒ 不认领（落回文本 FIFO 绑到真正同文本的新 id）
        val reused = listOf(item("q1", QUEUE_KIND_STEERING, 0, "B"), item("q2", QUEUE_KIND_STEERING, 1, "A"))
        val rebound = reconcileQueuedAttachments(listOf(QueuedAttachmentRecord("A", attA, id = "q1")), reused)
        assertEquals(listOf("q2"), rebound.map { it.id })
        assertEquals(attA, rebound[0].attachments)

        // id 复用且无同文本行 ⇒ 丢弃登记（不绑到别项）
        val gone = reconcileQueuedAttachments(
            listOf(QueuedAttachmentRecord("A", attA, id = "q1")),
            listOf(item("q1", QUEUE_KIND_STEERING, 0, "B")),
        )
        assertTrue(gone.isEmpty())
    }

    @Test
    fun `附件对账：无 id 记录按文本 FIFO 认领并回写 id，重复文本按 FIFO`() {
        val attA = listOf(QueuedAttachmentEntry(name = "a.png", isImage = true))
        val attB = listOf(QueuedAttachmentEntry(name = "b.png", isImage = true))
        val rows = listOf(item("q1", QUEUE_KIND_STEERING, 0, "同文"), item("q2", QUEUE_KIND_STEERING, 1, "同文"))
        val bound = reconcileQueuedAttachments(
            listOf(QueuedAttachmentRecord("同文", attA), QueuedAttachmentRecord("同文", attB)),
            rows,
        )
        assertEquals(listOf("q1", "q2"), bound.map { it.id })
        assertEquals(attA, bound[0].attachments)
        assertEquals(attB, bound[1].attachments)
        // 同文本时按 id 优先，不被文本 FIFO 抢位
        val idFirst = reconcileQueuedAttachments(
            listOf(QueuedAttachmentRecord("同文", attB, id = "q2"), QueuedAttachmentRecord("同文", attA, id = "q1")),
            rows,
        )
        assertEquals(listOf("q1", "q2"), idFirst.map { it.id })
        assertEquals(attA, idFirst[0].attachments)
        assertEquals(attB, idFirst[1].attachments)
    }

    @Test
    fun `快照合并：更旧 version 丢弃、in-flight 同 version 丢弃、旧帧保留 items null`() {
        val base = QueueSnapshot(
            steering = listOf("A"), followUp = listOf("X"),
            items = listOf(item("q1", QUEUE_KIND_STEERING, 0, "A"), item("q2", QUEUE_KIND_FOLLOW_UP, 0, "X")),
            version = 7, versionKnown = true,
        )
        val older = base.copy(version = 6, steering = listOf("B"))
        assertTrue(applyQueueSnapshot(base, older).stale)
        assertEquals(base, applyQueueSnapshot(base, older).snapshot)
        val sameInFlight = base.copy(steering = emptyList(), followUp = emptyList(), items = emptyList())
        assertTrue(applyQueueSnapshot(base, sameInFlight, inFlight = true).stale)
        assertFalse(applyQueueSnapshot(base, sameInFlight, inFlight = false).stale)
        val newer = base.copy(steering = listOf("B"), version = 8)
        val merged = applyQueueSnapshot(base, newer)
        assertFalse(merged.stale)
        assertEquals(8, merged.snapshot.version)
        assertEquals(listOf("B"), merged.snapshot.steering)
        val legacy = applyQueueSnapshot(base, QueueSnapshot(steering = listOf("L"), followUp = emptyList()))
        assertFalse(legacy.stale)
        assertNull(legacy.snapshot.items)
        assertEquals(listOf("L"), legacy.snapshot.steering)
        assertEquals("旧帧缺 version 时保留当前 version", 7, legacy.snapshot.version)
    }

    @Test
    fun `快照合并：resetVersion 在 epoch 重置时接受更低 version 的帧（默认仍按 stale 丢弃）`() {
        val prev = QueueSnapshot(
            steering = listOf("旧"), followUp = emptyList(),
            items = listOf(item("q1", QUEUE_KIND_STEERING, 0, "旧")),
            version = 9, versionKnown = true,
        )
        val restarted = prev.copy(
            steering = listOf("新"), followUp = emptyList(),
            items = listOf(item("q1", QUEUE_KIND_STEERING, 0, "新")),
            version = 1, versionKnown = true,
        )
        // 阴控：不传 resetVersion 时，低 version 仍按 stale 丢弃（旧行为不弱化）
        val stale = applyQueueSnapshot(prev, restarted)
        assertTrue(stale.stale)
        assertEquals(prev, stale.snapshot)
        // 正控：resetVersion=true 忽略 prev version，接受新 epoch 帧
        val merged = applyQueueSnapshot(prev, restarted, resetVersion = true)
        assertFalse(merged.stale)
        assertEquals(1, merged.snapshot.version)
        assertTrue(merged.snapshot.versionKnown)
        assertEquals(listOf("新"), merged.snapshot.steering)
        assertEquals(listOf("新"), merged.snapshot.items!!.map { it.text })
        // in-flight 时 resetVersion 同样接受新 epoch 帧
        val inFlight = applyQueueSnapshot(prev, restarted, inFlight = true, resetVersion = true)
        assertFalse(inFlight.stale)
        assertEquals(1, inFlight.snapshot.version)
        // 新 epoch 之后恢复常规单调：更低 version 仍 stale
        assertTrue(applyQueueSnapshot(merged.snapshot, restarted.copy(version = 0)).stale)
    }

    @Test
    fun `乐观快照 queueWithRows 保留 version 且归一 index`() {
        val prev = QueueSnapshot(
            steering = listOf("A", "B"), followUp = listOf("X"),
            items = listOf(item("a", QUEUE_KIND_STEERING, 0, "A"), item("b", QUEUE_KIND_STEERING, 1, "B"), item("x", QUEUE_KIND_FOLLOW_UP, 0, "X")),
            version = 4, versionKnown = true,
        )
        val plan = toggleKindPlan(queueItemsOf(prev.steering, prev.followUp, prev.items), "a")!!
        val optimistic = queueWithRows(prev, plan.next)
        assertEquals(listOf("B"), optimistic.steering)
        assertEquals(listOf("A", "X"), optimistic.followUp)
        assertEquals(listOf(0, 1), optimistic.items!!.filter { it.kind == QUEUE_KIND_FOLLOW_UP }.map { it.index })
        assertEquals(4, optimistic.version)
        assertTrue(optimistic.versionKnown)
    }

    // ---------- 阴性控制（坏实现必被上述判据抓红） ----------

    @Test
    fun `阴性控制_切kind回退追加末尾必红`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B", "c" to "C"), listOf("x" to "X"))
        val good = toggleKindPlan(rows, "a")!!
        val badAppend = rowsOf(listOf("b" to "B", "c" to "C"), listOf("x" to "X", "a" to "A"))
        assertEquals("正确实现保持原相对位置 A 在 X 前", listOf("A", "X"), good.next.filter { it.kind == QUEUE_KIND_FOLLOW_UP }.map { it.text })
        assertFalse("回退成追加末尾的坏结果必须与判据不等", good.next.map { it.id } == badAppend.map { it.id })
        assertEquals("判据值本身抓坏实现", 0, good.toIndex)
        assertFalse("坏实现 toIndex 落在末尾 1", good.toIndex == 1)
    }

    @Test
    fun `阴性控制_id命中不校验文本必红`() {
        val att = listOf(QueuedAttachmentEntry(name = "a.png", isImage = true))
        val records = listOf(QueuedAttachmentRecord("A", att, id = "q1"))
        val rows = listOf(item("q1", QUEUE_KIND_STEERING, 0, "B"), item("q2", QUEUE_KIND_STEERING, 1, "A"))
        val bound = reconcileQueuedAttachments(records, rows)
        assertEquals("id 命中但文本不符不认领，落回文本 FIFO 绑 q2", listOf("q2"), bound.map { it.id })
        assertFalse("忽略文本守卫会把附件串到 q1", bound.map { it.id } == listOf("q1"))
    }

    @Test
    fun `阴性控制_旧帧不降级必红`() {
        val legacyRows = queueItemsOf(listOf("A"), emptyList(), null)
        assertTrue(legacyRows.all { it.legacy })
        assertFalse("旧帧必须降级为不支持新控件", queueSupportsReorder(null))
        // 若把旧帧当支持（坏实现）：把 legacy 清成 false 且补 id 就会放行 ⇒ 判据依赖 legacy/id 标记
        assertFalse("无 items 的帧不得产出可改序控件", queueSupportsReorder(null))
        assertTrue("坏实现（把旧帧标成非 legacy 且有 id）会放行 ⇒ 本判据可抓", queueSupportsReorder(legacyRows.map { it.copy(legacy = false, id = "fake") }))
        assertFalse(queueSupportsReorder(legacyRows))
    }

    @Test
    fun `阴性控制_跨组拖动放开必红`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), listOf("x" to "X"))
        assertNull("跨组拖动 stub 必须返回 null", dragPlan(rows, "a", QUEUE_KIND_FOLLOW_UP, 1))
        val wouldBe = movePlan(rows, "a", QUEUE_KIND_FOLLOW_UP, 1)
        assertTrue("若放开 stub 会产出 move 请求（非 null）⇒ 本断言抓红", wouldBe != null)
    }

    @Test
    fun `阴性控制_同kind等价目标误判非noop必红`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), emptyList())
        val plan = movePlan(rows, "b", QUEUE_KIND_STEERING, 2)!!
        assertTrue("to.index=删除前长度 规范化为末尾后等价当前（noop）", plan.noop)
        assertEquals("规范化为 len-1", 1, plan.toIndex)
    }

    /* ---------- dual-client-align-r2 B-35（R2-28，修 X8 假绿）：abortPlan（夹具 abort-plan-*） ---------- */

    @Test
    fun `abort-plan-with-queue：顺序恒为 clear→dequeue→abort，文本与 B-4 同口径`() {
        val plan = abortPlan(steering = listOf("S1"), followUp = listOf("F1"), currentText = "草稿", clearOk = true)
        assertEquals(listOf("clear", "dequeue", "abort"), plan.order)
        assertFalse(plan.degraded)
        assertEquals(2, plan.count)
        assertEquals("S1\n\nF1\n\n草稿", plan.text)
    }

    @Test
    fun `abort-plan-no-queue：无队列时草稿原样返回`() {
        val plan = abortPlan(steering = emptyList(), followUp = emptyList(), currentText = "草稿", clearOk = true)
        assertEquals(0, plan.count)
        assertEquals("草稿", plan.text)
        assertFalse(plan.degraded)
    }

    @Test
    fun `abort-plan-clear-fails：clear 失败降级但仍取回并继续 abort`() {
        val plan = abortPlan(steering = listOf("S1"), followUp = emptyList(), currentText = "草稿", clearOk = false)
        assertTrue("clear 失败必须标 degraded", plan.degraded)
        assertEquals(listOf("clear", "dequeue", "abort"), plan.order)
        assertEquals(1, plan.count)
        assertEquals("S1\n\n草稿", plan.text)
    }

    @Test
    fun `abort-plan-empty-draft：空草稿不添尾换行`() {
        val plan = abortPlan(steering = listOf("S1"), followUp = emptyList(), currentText = "", clearOk = true)
        assertEquals(1, plan.count)
        assertEquals("S1", plan.text)
        assertFalse(plan.text.endsWith("\n"))
    }

    @Test
    fun `坏样本 bad-abort-plan-skips-dequeue：不复用 dequeuePlan 或顺序错必红`() {
        // 阴控：文本/条数必须等于 B-4 dequeuePlan 的结果（另写一份拼接必然跑偏）
        val cases = listOf(
            Triple(listOf("S1"), listOf("F1"), "草稿"),
            Triple(emptyList<String>(), emptyList(), "草稿"),
            Triple(listOf("S1"), emptyList(), ""),
        )
        cases.forEach { (steering, followUp, draft) ->
            val base = dequeuePlan(steering, followUp, draft)
            val plan = abortPlan(steering, followUp, draft, clearOk = true)
            assertEquals(base.text, plan.text)
            assertEquals(base.count, plan.count)
            assertEquals(listOf(ABORT_STEP_CLEAR, ABORT_STEP_DEQUEUE, ABORT_STEP_ABORT), plan.order)
        }
    }

    /* ---------- R5：user_message 到达即清本地排队状态 ---------- */

    @Test
    fun `R5 removeDeliveredQueuedText：精确匹配 steering 优先、重复文本 FIFO 只删一条`() {
        val hitSteering = removeDeliveredQueuedText(listOf("A", "B", "A"), listOf("A", "C"), null, " A ")
        assertEquals("steering 优先且只删第一条", listOf("B", "A"), hitSteering.steering)
        assertEquals("followUp 不被同一次回显连带删掉", listOf("A", "C"), hitSteering.followUp)
        assertEquals("removedTexts 回原文供附件登记消费", listOf("A"), hitSteering.removedTexts)
        assertNull("旧服务端 items=null 必须原样保持 null", hitSteering.items)

        val hitFollowUp = removeDeliveredQueuedText(emptyList(), listOf("X", "X", "Y"), null, "X")
        assertTrue(hitFollowUp.steering.isEmpty())
        assertEquals("followUp FIFO 只删第一条", listOf("X", "Y"), hitFollowUp.followUp)
        assertEquals(listOf("X"), hitFollowUp.removedTexts)
    }

    @Test
    fun `R5 removeDeliveredQueuedText：items 移除对应 kind 第一行并重排 index（steering 在前）`() {
        val rows = rowsOf(listOf("a" to "A", "b" to "B"), listOf("x" to "X", "y" to "Y"))
        val out = removeDeliveredQueuedText(listOf("A", "B"), listOf("X", "Y"), rows, "B")
        assertEquals(listOf("A"), out.steering)
        assertEquals(listOf("X", "Y"), out.followUp)
        val items = out.items!!
        assertEquals(listOf("a", "x", "y"), items.map { it.id })
        assertEquals(listOf(QUEUE_KIND_STEERING, QUEUE_KIND_FOLLOW_UP, QUEUE_KIND_FOLLOW_UP), items.map { it.kind })
        assertEquals(listOf(0, 0, 1), items.map { it.index })

        val outX = removeDeliveredQueuedText(listOf("A", "B"), listOf("X", "Y"), rows, "X")
        assertEquals(listOf("A", "B"), outX.steering)
        assertEquals(listOf("Y"), outX.followUp)
        assertEquals(listOf("a", "b", "y"), outX.items!!.map { it.id })
        assertEquals(listOf(0, 1, 0), outX.items!!.map { it.index })
    }

    @Test
    fun `R5 removeDeliveredQueuedText：附件尾注剥除后的正文键相等也匹配`() {
        val queuedWithTail = "看这个\n\n$QUEUE_ATTACH_PREFIX /tmp/a.pdf"
        // 队列项带尾注、user_message 回显纯正文 ⇒ 命中，removedTexts 仍是队列项原文（供附件登记消费）
        val byBody = removeDeliveredQueuedText(
            listOf(queuedWithTail), listOf(), null, "看这个",
        )
        assertEquals(emptyList<String>(), byBody.steering)
        assertEquals(listOf(queuedWithTail), byBody.removedTexts)
        // 反向：回显带尾注、队列项是纯正文 ⇒ 也命中
        val byEchoTail = removeDeliveredQueuedText(
            listOf("hello"), emptyList(), null, "hello\n\n$QUEUE_ATTACH_PREFIX /tmp/b.pdf",
        )
        assertEquals(emptyList<String>(), byEchoTail.steering)
        assertEquals(listOf("hello"), byEchoTail.removedTexts)
    }

    @Test
    fun `R5 removeDeliveredQueuedText：removedTexts 可直接消费附件登记`() {
        val queued = "看这个\n\n$QUEUE_ATTACH_PREFIX /tmp/a.pdf"
        val map = recordQueuedAttachments(
            emptyMap(), "s1", queued,
            listOf(QueuedAttachmentEntry(name = "a.pdf", hubPath = "/tmp/a.pdf")),
        )
        val cleanup = removeDeliveredQueuedText(listOf(queued), emptyList(), null, "看这个")
        val after = dropQueuedAttachments(map, "s1", cleanup.removedTexts)
        assertTrue("命中后附件登记应被消费（空表删键）", after["s1"].orEmpty().isEmpty())
    }

    @Test
    fun `R5 removeDeliveredQueuedText：空文本与未命中一律原样返回`() {
        val rows = rowsOf(listOf("a" to "A"), listOf("x" to "Y"))
        val empty = removeDeliveredQueuedText(listOf("A"), listOf("Y"), rows, "   ")
        assertEquals(listOf("A"), empty.steering)
        assertEquals(listOf("Y"), empty.followUp)
        assertEquals(rows, empty.items)
        assertTrue("空文本不匹配", empty.removedTexts.isEmpty())

        val miss = removeDeliveredQueuedText(listOf("A"), listOf("Y"), rows, "Z")
        assertEquals(listOf("A"), miss.steering)
        assertEquals(listOf("Y"), miss.followUp)
        assertEquals(rows, miss.items)
        assertTrue("未命中不制造改动", miss.removedTexts.isEmpty())

        // 纯附件尾注（正文键为空）不匹配别的附件项（空正文不参与匹配）
        val onlyTail = removeDeliveredQueuedText(
            listOf("$QUEUE_ATTACH_PREFIX /tmp/a.pdf"), emptyList(), null, "$QUEUE_ATTACH_PREFIX /tmp/b.pdf",
        )
        assertTrue("空正文键不得互相匹配", onlyTail.removedTexts.isEmpty())
        assertEquals(1, onlyTail.steering.size)
    }

    @Test
    fun `阴性控制_R5已发出文本仍留在队列必红`() {
        // 恒不改的坏实现会让 removedTexts 为空且原队列项仍在 ⇒ 本断言直接抓红。
        val out = removeDeliveredQueuedText(listOf("A"), listOf("B"), null, "A")
        assertTrue("已投递文本必须产生 removedTexts", out.removedTexts.isNotEmpty())
        assertFalse("已投递文本不得仍留在 steering", "A" in out.steering)
        assertEquals("只删命中的那条，别的排队项不动", listOf("B"), out.followUp)
    }

    @Test
    fun `R5 removeDeliveredQueuedText：pi 带图 hints 前缀也匹配`() {
        val delivered = "排队原句\n\n[Image resized to 1024x768 (0.4 MB)]"
        val out = removeDeliveredQueuedText(emptyList(), listOf("排队原句"), null, delivered)
        assertEquals(emptyList<String>(), out.followUp)
        assertEquals(listOf("排队原句"), out.removedTexts)
        // items 路径同样匹配
        val rows = rowsOf(emptyList(), listOf("x" to "排队原句"))
        val viaItems = removeDeliveredQueuedText(emptyList(), listOf("排队原句"), rows, delivered)
        assertTrue("items 也必须清掉已投递项", viaItems.items!!.isEmpty())
        assertEquals(listOf("排队原句"), viaItems.removedTexts)
        // 阴控：不是 "\n\n" 分隔的同前缀文本不得误匹配
        val miss = removeDeliveredQueuedText(emptyList(), listOf("排队原句"), null, "排队原句扩展")
        assertEquals(listOf("排队原句"), miss.followUp)
        assertTrue("未命中不得产生 removedTexts", miss.removedTexts.isEmpty())
    }

    @Test
    fun `R5 removeDeliveredQueuedText：hints 命中仍保持 steering 优先且只删一条`() {
        val delivered = "同文\n\n[Image resized]"
        val hit = removeDeliveredQueuedText(listOf("同文"), listOf("同文"), null, delivered)
        assertTrue(hit.steering.isEmpty())
        assertEquals("followUp 同文本项不被连带删掉", listOf("同文"), hit.followUp)
        assertEquals(listOf("同文"), hit.removedTexts)
    }
}
