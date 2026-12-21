package dev.pi.hub

/**
 * 代码块复制（dual-client-align-r2 B-30 / R2-33；U6=A：android 补复制键，web 现有能力不得删）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `CodeBlockCopyTest`；渲染层（Markdown.kt 的复制键）
 * 只调用 [codeBlockCopy]，不自己拼围栏/语言标签；与网页 `pi-hub-web/markdown.js#codeBlockCopy` 同值
 * （跨端夹具 `code-block-copy-*`）。
 */

/** 复制成功提示时长（1.5s；与 web `message-bind.js` 的「已复制」1.5s 同值）。 */
internal const val CODE_COPY_HINT_MS = 1500L

/**
 * 代码块要写进剪贴板的内容：**只给代码原文** —— 不含 `lang` 语言标签、不包围栏（```）、不拼行号。
 * [lang] 只为契约形状（跨端夹具 `{lang, code}`）与未来提示文案保留，不参与内容拼接。
 */
internal fun codeBlockCopy(lang: String = "", code: String = ""): String = code
