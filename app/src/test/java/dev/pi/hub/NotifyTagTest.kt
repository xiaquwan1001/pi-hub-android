package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `【pi:<source>[:<kind>]】` 标签解析（语法由 pi-plugins 冻结，PLAN r6-compat §6 第 5 条）。
 * 合法 / 无标签 / 非法 / 前后空格四类都在这里钉住：放宽成正则匹配任意 `【】` 会让普通用户
 * 复制粘贴的文本被当成系统提示。
 */
class NotifyTagTest {

    /** 1. 合法的 `source`（无 kind）：拆出投递方 + 正文。 */
    @Test
    fun plainSource() {
        val tag = notifyTagOf("【pi:notify】构建完成了")
        assertNotNull(tag)
        assertEquals("notify", tag!!.source)
        assertNull(tag.kind)
        assertEquals("pi:notify", tag.label)
        assertEquals("构建完成了", tag.body)
    }

    /** 2. 合法的 `source:kind`（TUI 交接 kickoff 的实际形状）。 */
    @Test
    fun sourceAndKind() {
        val tag = notifyTagOf("【pi:handoff:kickoff】 # 把 r6 兼容性收尾")
        assertEquals("handoff", tag!!.source)
        assertEquals("kickoff", tag.kind)
        assertEquals("pi:handoff:kickoff", tag.label)
        assertEquals("# 把 r6 兼容性收尾", tag.body)
    }

    /** 3. 没有标签的用户发言：null（反假绿：正则放宽成任意 `【】` 这条会红）。 */
    @Test
    fun noTag() {
        assertNull(notifyTagOf("帮我看下这个报错"))
        assertNull(notifyTagOf("【笔记】今天的待办"))
        assertNull(notifyTagOf("【pi】缺冒号和名字"))
    }

    /** 4. 非法标签：大小写、缺前缀、缺右括号、空 source、出现在正文中间都不认。 */
    @Test
    fun illegalTags() {
        assertNull(notifyTagOf("【pi:】空 source"))
        assertNull(notifyTagOf("【pi:Handoff:kickoff】大写"))
        assertNull(notifyTagOf("【handoff:kickoff】缺 pi 前缀"))
        assertNull(notifyTagOf("【pi:handoff:kickoff 缺右括号"))
        assertNull(notifyTagOf("前缀【pi:handoff:kickoff】不在行首"))
        assertNull(notifyTagOf(""))
    }

    /** 5. 前后空格：标签前允许空白、标签后允许空白，都照样认。 */
    @Test
    fun surroundingWhitespace() {
        val tag = notifyTagOf("  \n【pi:handoff:kickoff】   正文在这里\n")
        assertEquals("handoff", tag!!.source)
        assertEquals("kickoff", tag.kind)
        assertEquals("正文在这里", tag.body)
    }

    /** 6. 只有标签没有正文：body 是空串（UI 不画展开键）。 */
    @Test
    fun tagWithoutBody() {
        val tag = notifyTagOf("【pi:handoff:kickoff】")
        assertEquals("", tag!!.body)
        assertEquals("pi:handoff:kickoff", tag.label)
    }

    /** 7. 多段 tags 只认最外层第一个，剩下的原样留在正文里（不递归剥）。 */
    @Test
    fun onlyFirstTagIsStripped() {
        val tag = notifyTagOf("【pi:notify】【pi:handoff:kickoff】第二段")
        assertEquals("notify", tag!!.source)
        assertEquals("【pi:handoff:kickoff】第二段", tag.body)
    }
}
