package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r11 F1 + hub-rewind-tree-r1：长按「编辑并发送」的决策（同会话换叶 / 只能提示 / 生成中禁用）
 * 与命令构造 —— 纯函数，不碰网络与 UI；另加 ViewModel 源码锚点钉住回调不走 fork。
 */
class EditResendPlanTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun vmSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()

    private fun fnBody(vm: String, name: String): String {
        val start = vm.indexOf("fun $name(")
        require(start >= 0) { "找不到 fun $name(" }
        val end = vm.indexOf("\n    fun ", start + 1).let { if (it < 0) vm.length else it }
        return vm.substring(start, end)
    }

    @Test
    fun `user 且带 entryId 走同会话回滚`() {
        val plan = editResendPlan("user", "e-1", streaming = false, rewound = false)
        assertEquals(EditResendMode.REWIND, plan.mode)
        assertTrue(plan.needRewind)
        assertNull(plan.hint)
    }

    @Test
    fun `已经回滚过就不再回滚（直接发送）`() {
        val plan = editResendPlan("user", "e-1", streaming = false, rewound = true)
        assertEquals(EditResendMode.REWIND, plan.mode)
        assertFalse(plan.needRewind)
    }

    @Test
    fun `老会话没有 entryId 只能给提示`() {
        val plan = editResendPlan("user", null, streaming = false, rewound = false)
        assertEquals(EditResendMode.NOT_SUPPORTED, plan.mode)
        assertEquals(EDIT_RESEND_NO_ENTRY_HINT, plan.hint)
        assertTrue(plan.hint!!.contains("老会话没有 entryId"))
    }

    @Test
    fun `空串 entryId 按没有处理`() {
        assertEquals(EditResendMode.NOT_SUPPORTED, editResendPlan("user", "  ", streaming = false, rewound = false).mode)
    }

    @Test
    fun `assistant 消息不能原地编辑`() {
        val plan = editResendPlan("assistant", "e-2", streaming = false, rewound = false)
        assertEquals(EditResendMode.NOT_SUPPORTED, plan.mode)
        assertEquals(EDIT_RESEND_NO_ENTRY_HINT, plan.hint)
    }

    @Test
    fun `流式中带 entryId 走 abort 后继续（D1，不再死拒）`() {
        val plan = editResendPlan("user", "e-1", streaming = true, rewound = false)
        assertEquals(EditResendMode.REWIND, plan.mode)
        assertTrue(plan.needRewind)
        assertTrue("D1：流式中应标 abortFirst（先 abort 等 settled 再 /tree）", plan.abortFirst)
        assertNull(plan.hint)
        // 已经回滚过（needRewind=false）就不再 abort 重来
        assertFalse(editResendPlan("user", "e-1", streaming = true, rewound = true).abortFirst)
    }

    @Test
    fun `attachRewind 时流式中不前置 abort（正控+阴控）`() {
        val attach = editResendPlan("user", "e-1", streaming = true, rewound = false, attachRewind = true)
        assertEquals(EditResendMode.REWIND, attach.mode)
        assertTrue(attach.needRewind)
        assertFalse("attachRewind 可用时客户端不先 abort（owner handler 负责 abort+waitIdle）", attach.abortFirst)
        assertNull(attach.hint)
        // 阴控：默认/显式 false 仍 abortFirst=true（旧服务端/非 attach 行为不变）
        assertTrue(editResendPlan("user", "e-1", streaming = true, rewound = false).abortFirst)
        assertTrue(editResendPlan("user", "e-1", streaming = true, rewound = false, attachRewind = false).abortFirst)
        // attachRewind 不放宽不可编辑/已回滚判据
        assertEquals(EditResendMode.NOT_SUPPORTED, editResendPlan("assistant", "e-2", streaming = true, rewound = false, attachRewind = true).mode)
        assertFalse(editResendPlan("user", "e-1", streaming = true, rewound = true, attachRewind = true).abortFirst)
    }

    @Test
    fun `流式中无 entryId 仍归不可编辑（先判锚点，不假入口）`() {
        val plan = editResendPlan("user", null, streaming = true, rewound = false)
        assertEquals(EditResendMode.NOT_SUPPORTED, plan.mode)
        assertFalse(plan.abortFirst)
        assertEquals(EDIT_RESEND_NO_ENTRY_HINT, plan.hint)
    }

    @Test
    fun `非流式且已带 entryId 无需 abort 也不刷新即可开始编辑`() {
        val plan = editResendPlan("user", "e-1", streaming = false, rewound = false)
        assertEquals(EditResendMode.REWIND, plan.mode)
        assertFalse(plan.abortFirst)
    }

    @Test
    fun `编辑并发送的命令是 builtin tree 带 entryId`() {
        assertEquals("/tree e-1", editRewindCommand("e-1"))
        assertEquals("/tree e-2", editRewindCommand("  e-2  "))
    }

    @Test
    fun `源码锚点：editAndResend 调 command tree 而非 fork，且不切会话`() {
        val body = fnBody(vmSource(), "editAndResend")
        assertTrue(body.contains("runNativeCommand(id, editRewindCommand(targetEntryId))"))
        assertFalse(body.contains(".fork("))
        assertFalse(body.contains("openSession("))
        assertTrue(body.contains("historyPage(id, limit = 0)"))
        assertTrue(body.contains("applyHistory("))
        assertTrue(body.contains("send(typed)"))
        assertTrue(body.contains("setDraft(draftKeyBefore, typed)"))
        assertTrue(body.contains("vm.editSendFailed"))
        assertTrue(ZH_CN.getValue("vm.editSendFailed").contains("编辑发送失败："))
        assertTrue(ZH_CN.getValue("vm.editSendFailed").contains("文本已放回输入框"))
    }

    @Test
    fun `源码锚点：显式分叉仍走 fork（forkFromMessage 与 forkSession 不变）`() {
        val vm = vmSource()
        val fromMessage = fnBody(vm, "forkFromMessage")
        assertTrue(fromMessage.contains("ensureApi().fork(id, forkEntryId, forkUserIndex"))
        val clone = fnBody(vm, "forkSession")
        assertTrue(clone.contains("ensureApi().fork(id, null, null, clone = true)"))
    }
}
