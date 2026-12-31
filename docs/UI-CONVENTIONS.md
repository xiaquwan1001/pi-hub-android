# UI 口径（占位符 / 空态 / 示例路径 / 文案）

> 当前薄壳界面与文案由 Web 提供。以下为原生消费者的历史设计说明，不是薄壳 UI 验收项。
> 验证模块仅保留非 UI 文案与键表。公共键由服务端的 `check-i18n-common.mjs` 和 `check-i18n.mjs --shared` 核对，模块内由 `StringsTest` 覆盖。

## 1. 占位符（placeholder）

- 统一组件：`PiPlaceholder(text, fontSize = PH_FONT_SIZE)`。
  颜色固定为 `LocalPiColors.current.secondary.copy(alpha = PH_ALPHA)`，`PH_ALPHA = 0.6f`。
- 统一字号常量 `PH_FONT_SIZE = 14.sp`。允许按场量覆盖字号（主输入框 overlay 16sp、配对码 15sp、
  会话搜索 13sp），**颜色必须仍来自 `PH_ALPHA`**。
- 文案唯一出处：占位符走 `UiCopy`，其余用户可见文案走 `Strings` 键表（`StringsZhCn.kt` / `StringsEn.kt` 同键同句）。
  `placeholder = { ... }` 里只许 `PiPlaceholder(UiCopy.xxx)` 或 `PiPlaceholder(req.placeholder ?: UiCopy.xxx)`，
  禁止字面量 `placeholder = { Text("…") }`（`UiCopy` 的六个文案占位符已是 `Strings.t(...)` 别名）。
- 禁止任何 `copy(alpha = 0.6f)` / `copy(alpha = 0.7f)` 字面量（占位符与卡片底色都算）：
  占位符用 `PH_ALPHA`，surface 淡色叠层用 `SURFACE_TINT_ALPHA = 0.6f`
  （该常量合并了原来 StatusLine 的 0.7f 与工作区高亮行的 0.6f，两个值现在同源）。
- 主输入框（`BasicTextField` + 手搓 overlay）不是例外：overlay 也调 `PiPlaceholder`，
  判空用 `value.isBlank()` 与发送条件同口径。

## 2. 空态提交（按钮可点 = 内容非空）

- 规则：**`trim()` 非空才可提交**，即 `enabled = x.trim().isNotBlank()` / `... isNotEmpty()`。
  纯空格永远提交不出去（发送、扩展 input/editor 的「确定」、新建工作区「添加」、手输 cwd「切换」）。
- 手输 cwd 额外要求 `trim().startsWith("/")`（绝对路径校验）；提交值先 `trim()`。
- 唯一例外：设备配对码用 `code.length == 6`（数字专用，输入侧已 `filter { isDigit }.take(6)`）。
- 判断「有没有内容」用 `isBlank()`，不要用 `isEmpty()`（否则只有空格时占位符消失但按钮禁用）。

## 3. 扩展对话框（select / confirm / input / editor）

- 初值优先级：服务端 `req.prefill`（可为空串）→ 空。
- 占位符优先级：服务端 `req.placeholder` → 默认文案（`UiCopy.uiInput` / `UiCopy.uiEditor`）。
  `editor` 与 `input` 规则相同，禁止按 method 硬编码占位符。
- `select` 选项只来自服务端 `req.options`；按钮语义固定为 取消/确定 与 拒绝/允许。

## 4. 示例路径

- 统一示例路径：`/home/me/project`（`UiCopy.cwd`，即 `EXAMPLE_PATH`），与网页端 `pi-hub-web/index.html` 一致。
- 设置页「默认工作目录」、手输 cwd、新建工作区三处占位符都用这一个值；新建工作区输入框**默认留空**
  （示例只出现在占位符里，避免一打开就能提交一个不存在的目录）。
- 禁止开发者个人路径（`/home/xuqianhui`）或 `/path/to/your/project` 这类第二套示例。

## 5. 文案风格

- 邀请输入的提示语以「…」结尾：`搜索会话…`、`输入…`、`给 Pi 发送消息…`、`输入文本…`。
- 名词性示例值 / 字段型占位符不加「…」：`/home/me/project`、`6 位配对码`、`http://127.0.0.1:6768`。
- 按钮、状态、标题不加「…」；中文标点用全角（`（）`、`：`、`·`）。

## 6. 长内容弹层（标题固定 / 正文可滚 / 按钮区固定）

标题与操作按钮保持可见，正文按可用高度滚动，不截断。薄壳使用网页的弹层样式。
