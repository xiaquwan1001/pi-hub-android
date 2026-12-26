package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-27 / B-28（U13=A / U4=A）：消息长按菜单项表 + 用户气泡折叠判据。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/message-menu.json`
 * （`message-menu-assistant` / `-user` / `-order` / `-share-flag`）与 `pending/user-bubble.json`
 * （`user-bubble-collapsed-true` / `-multiselect-disabled`）；
 * 坏样本：`pending/bad-samples.json#bad-message-menu-missing-rewind`、`#bad-user-bubble-collapsed-in-multiselect`。
 */
class MessageMenuTest {

    @Test
    fun `message-menu-assistant：助手消息给 copy、speak、rewind、fork（可 fork）`() {
        assertEquals(
            listOf("copy", "speak", "rewind", "fork"),
            messageMenuActions(role = "assistant", hasText = true, hasUsage = false, canFork = true, canShare = false),
        )
    }

    @Test
    fun `message-menu-user：用户消息给 copy、rewind、editAndSend（无 speak）`() {
        assertEquals(
            listOf("copy", "rewind", "editAndSend"),
            messageMenuActions(
                role = "user",
                hasText = true,
                hasUsage = false,
                canFork = false,
                canShare = false,
                canEditResend = true,
                canSelectTurn = false,
            ),
        )
    }

    @Test
    fun `message-menu-order：全能力时项序固定为 copy speak rewind fork usage share selectTurn`() {
        assertEquals(
            listOf("copy", "speak", "rewind", "fork", "usage", "share", "selectTurn"),
            messageMenuActions(
                role = "assistant",
                hasText = true,
                hasUsage = true,
                canFork = true,
                canShare = true,
                canEditResend = false,
                canSelectTurn = true,
            ),
        )
    }

    @Test
    fun `message-menu-share-flag：canShare 单独决定 share 项`() {
        assertEquals(
            listOf("copy", "speak", "rewind", "share"),
            messageMenuActions(role = "assistant", hasText = true, canShare = true),
        )
        assertFalse("canShare=false 不得给 share", "share" in messageMenuActions("assistant", hasText = true))
    }

    @Test
    fun `坏样本 bad-message-menu-missing-rewind：缺 rewind（U13 回滚项）必须红`() {
        val assistant = messageMenuActions("assistant", hasText = true, canFork = true)
        assertTrue("assistant 必须有 rewind", "rewind" in assistant)
        assertTrue("user 必须有 rewind", "rewind" in messageMenuActions("user", hasText = true, canEditResend = true))
        assertFalse(assistant == listOf("copy", "speak", "fork"))
    }

    @Test
    fun `坏样本：无正文不给 copy 与 speak（也不给 editAndSend）`() {
        val empty = messageMenuActions("assistant", hasText = false, canFork = true)
        assertEquals(listOf("rewind", "fork"), empty)
        assertFalse("editAndSend 仅 user 且 canEditResend", "editAndSend" in messageMenuActions("assistant", hasText = true, canEditResend = true))
    }

    /* ---------- user-todo-20261220-r2 N5（X50）：用户长按菜单 copy + 原地编辑 ---------- */

    @Test
    fun `N5 user 菜单有文本必有 copy 且 rewind 与 editAndSend 同义并存`() {
        val ids = messageMenuActions(
            role = "user",
            hasText = true,
            hasUsage = false,
            canFork = false,
            canShare = false,
            canEditResend = true,
            canSelectTurn = false,
        )
        assertTrue("user 有文本必须有 copy", "copy" in ids)
        assertTrue("user 的 rewind（回滚编辑）必须保留", "rewind" in ids)
        assertTrue("user 的 editAndSend（编辑并发送）必须保留", "editAndSend" in ids)
        assertTrue("user 菜单不得给 speak", "speak" !in ids)
    }

    @Test
    fun `N5 阴控 无文本 user 菜单不出 copy 且缺 entryId 不出 editAndSend`() {
        val noText = messageMenuActions(role = "user", hasText = false, canEditResend = true)
        assertFalse("无文本不得出 copy", "copy" in noText)
        assertTrue("无文本仍可 rewind（长按菜单项表口径）", "rewind" in noText)
        val noEntry = messageMenuActions(role = "user", hasText = true, canEditResend = false)
        assertFalse("缺 entryId 不得出 editAndSend", "editAndSend" in noEntry)
        assertTrue("有文本必有 copy", "copy" in noEntry)
    }

    /* ---------- B-28 用户气泡折叠 ---------- */

    @Test
    fun `user-bubble-collapsed-true：长文本且非多选态折叠该 key`() {
        assertTrue(userBubbleCollapsed(key = "u1", collapsed = setOf("u1"), multiselect = false, longText = true))
    }

    @Test
    fun `user-bubble-collapsed-multiselect-disabled：多选态一律不折叠`() {
        assertFalse(userBubbleCollapsed(key = "u1", collapsed = setOf("u1"), multiselect = true, longText = true))
    }

    @Test
    fun `坏样本 bad-user-bubble-collapsed-in-multiselect：多选态仍折叠必须红`() {
        assertFalse(userBubbleCollapsed("u1", setOf("u1"), multiselect = true, longText = true))
    }

    @Test
    fun `坏样本：短文本不折叠、未在折叠表里的 key 不折叠`() {
        assertFalse(userBubbleCollapsed("u1", setOf("u1"), multiselect = false, longText = false))
        assertFalse(userBubbleCollapsed("u2", setOf("u1"), multiselect = false, longText = true))
        assertFalse(userBubbleCollapsed("", setOf("u1"), multiselect = false, longText = true))
    }
}
