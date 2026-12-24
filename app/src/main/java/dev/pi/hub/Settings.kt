package dev.pi.hub

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设置（PLAN update-settings-r1 §2.7 P0-1；host-settings-r1 改成**首页四类 + 三层**）。
 *
 * 为什么要拆：以前设置页是一条 430 行 `ConnectScreen` 的无限长滚动，连接/配对/显示/数据/入口
 * 五类混排，找「字号」要滑过整张地址表；而首连页（1 个地址输入）和设置页（地址表/测速/推荐）
 * 是两种完全不同的信息密度。现在 `ConnectScreen` 只管首连，本文件管设置。
 *
 * host-settings-r1 的三层（用户口径 2026-12-12「以主机为单位做二级菜单设置」）：
 *   第一层 设置首页（[SETTINGS_CATEGORIES] 四类）
 *   第二层「连接与配对」= 主机列表（`ConnectionSettingsPage` / `HostsSection`）
 *   第三层 主机详情（`HostSettingsPage`）：名称 / 地址表 / 证书指纹 / 配对 / 令牌 / 默认工作目录 / 服务器运维 / 删除。
 * 服务器运维不再是独立二级页 —— 重启、更新、恢复开关都作用在**这一台**主机上。
 * 默认工作目录**只属于主机**（decouple-r3 G9 / ui-r16 R3）：第二层「添加主机」只收地址与名称，
 * 目录只在第三层的「默认工作目录」里填 —— 用户已定过「移到每台主机内部」，别在第一层回归。
 *
 * FLAG_SECURE 只留在**第三层主机详情**（访问令牌 / 设备 id+name / 6 位码；与独立
 * `AboutScreen`/`TutorialScreen` 同口径：**只有真的含凭据的页面才设**）：
 * 第二层主机列表（选主机）与设置首页 / 显示 / 数据与缓存 / 关于都不设，可以真机截图报障
 * （ui-r16 R3 用户原话：只需要主机详情/配对页是隐私页，选主机页与设置首页放开）。
 *
 * 设置首页底部只显示项目仓库地址（[PI_HUB_REPO_URL]，可用系统浏览器打开）；版本号只在「关于」里。
 * 主机切换提到首页分类行之间（[SettingsHostSwitcher]）；插件管理并入主机详情的服务端运维段；
 * 全局插件页已删，模型网关配置单独成「模型网关」分类（[ModelGatewaySettingsPage]）。
 *
 * 布局契约（crossalign-r1 A1，审计 `SETTINGS-AUDIT.md` 的 5 个 P0 / 9 个 P1）：
 *  1. 页边距唯一 [SettingsDimens.PageMargin]（20dp）；滚动容器内只有骨架这一层水平 padding。
 *  2. 文字左边缘只有三条：内容线 20dp、卡内内容线 34dp（20+14）、地址行文本线 44dp（20+16+8）。
 *     第 4 条是页标题（48dp 返回槽位之后，与 `AboutScreen`/`TutorialScreen` 同一骨架口径）。
 *  3. 表单行 / 主按钮 / 次按钮 / 文本次按钮 / 危险按钮 / 说明文字 / 可点行 / 卡片 / chip 行 / 开关行
 *     各只有**一套**实现（见下面 §构件），页面里不再各写 height/padding/圆角/字号。
 *  4. 可点行一律 `heightIn(min = 48dp)`；行内 IconButton 一律 48dp 点按区（禁止 30dp）。
 *  5. 说明文字永远在控件下方整行（不与控件同行）；动态标题 `maxLines = 1` + 省略号。
 */

/** 五类的路由 id（放 `UiState.settingsSection`，null = 设置首页）。 */
internal const val SETTINGS_SECTION_CONNECTION = "connection"
internal const val SETTINGS_SECTION_DISPLAY = "display"
internal const val SETTINGS_SECTION_DATA = "data"
internal const val SETTINGS_SECTION_GATEWAY = "gateway"
internal const val SETTINGS_SECTION_ABOUT = "about"

/** 设置首页底部的 GitHub 仓库地址（可点击打开；版本号只在「关于」里展示）。 */
internal const val PI_HUB_REPO_URL = "https://github.com/xiaquwan1001/pi-hub"

/**
 * 设置页唯一的尺寸刻度（crossalign-r1 A1 §1.4）。
 *
 * 间距只允许 4/8/16/24/32（段内 4–8、段间 16、页间 24、页尾 32）；圆角只有 12/14；
 * 页边距 20 与卡内 14 是仅有的两档水平内缩 —— 页面里不许再出现 2/4/10dp 的补偿缩进。
 */
internal object SettingsDimens {
    /** 页面唯一水平页边距（骨架给，页面内容不再自加）。 */
    val PageMargin = 20.dp

    /** 卡内 / 可点面块的内缩（= 20 + 14 得到第二条内容线 34dp）。 */
    val CardPadding = 14.dp

    /** 所有可点行与按钮的最小高（A1 硬指标 48dp）。 */
    val RowMinHeight = 48.dp

    /** 图标槽：16dp 图标 + 8dp 间隔；卡内非标题行用等宽 spacer 保证同一条文本线。 */
    val IconSlot = 24.dp

    /** 展开列表条目的悬挂缩进。 */
    val ListIndent = 12.dp

    val GapInner = 4.dp
    val GapRow = 8.dp
    val GapSection = 16.dp
    val GapPage = 24.dp
    val GapBottom = 32.dp

    val RadiusRow = 12.dp
    val RadiusControl = 14.dp
}

/**
 * 设置首页的一行：路由 id + 标题键 + 「这里面有什么」键（i18n-r1：文案在 [Strings] 表，
 * 首页组合期 `t(key)` 取值，随 locale 切换；键而不是字面量 ⇒ 英文界面下也能按 key 查表）。
 */
internal data class SettingsCategory(val id: String, val titleKey: String, val subtitleKey: String)

/**
 * 五类分组（顺序 = 用户从「要连上」到「看更新」的路径）。
 *
 * 「连接与配对」的副标题别写成「… / 服务器运维」：gate B1 用这个子串判「独立运维分类还在不在」
 * （PLAN §4；运维已并入主机详情，见 [HostSettingsPage]）。
 */
internal val SETTINGS_CATEGORIES: List<SettingsCategory> = listOf(
    SettingsCategory(SETTINGS_SECTION_CONNECTION, "settings.category.connection", "settings.category.connection.subtitle"),
    SettingsCategory(SETTINGS_SECTION_DISPLAY, "settings.category.display", "settings.category.display.subtitle"),
    SettingsCategory(SETTINGS_SECTION_DATA, "settings.category.data", "settings.category.data.subtitle"),
    // 模型网关从主机详情独立成设置分类（只配置当前激活主机的模型与网关）。
    SettingsCategory(SETTINGS_SECTION_GATEWAY, "settings.category.gateway", "settings.category.gateway.subtitle"),
    SettingsCategory(SETTINGS_SECTION_ABOUT, "settings.category.about", "settings.category.about.subtitle"),
)

/** 主题三档的展示顺序（值与 `Prefs.themeMode` 一一对应；右侧是 [Strings] 键）。 */
private val THEME_OPTIONS = listOf(
    THEME_MODE_SYSTEM to "settings.theme.system",
    THEME_MODE_LIGHT to "settings.theme.light",
    THEME_MODE_DARK to "settings.theme.dark",
)

/** 语言三档的展示顺序（值与 `Prefs.localeMode` 一一对应；右侧是 [Strings] 键）。 */
private val LOCALE_OPTIONS = listOf(
    LOCALE_MODE_FOLLOW to "settings.locale.follow",
    LOCALE_MODE_ZH_CN to "settings.locale.zhCn",
    LOCALE_MODE_EN to "settings.locale.en",
)

/** 与 `Ui.kt` 的 `PH_ALPHA` 同值（那边是 private，不能引用）；只给 [PiTextField] 的占位符用。 */
private const val PLACEHOLDER_ALPHA = 0.6f

/**
 * [addressPrefill] = 「智能推荐连接地址」的默认项（`UiState.addressPrefill`，由 AppRoot 显式传入）：
 * 只写进「添加地址」输入框的初始文本，用户可改；**不落盘、不切换生效地址**。
 * host-settings-r1 后「添加地址」在主机详情页（第三层）里，所以只在那一层读它。
 */
@Composable
fun SettingsScreen(vm: AppViewModel, st: UiState, addressPrefill: String = st.addressPrefill) {
    val section = st.settingsSection
    // 第三层：连接与配对分支里 settingsHostId 非空 = 正在看某台主机的详情。
    val inHostDetail = section == SETTINGS_SECTION_CONNECTION && st.settingsHostId != null
    // 只有含凭据的主机详情（第三层）进安全窗口；离开时 clearFlags（DisposableEffect 的 key 变化即 remove）。
    // 选主机列表层只展示名称/地址/是否在用，不含凭据 ⇒ 放开，可真机截屏。
    SecureWindow(enabled = inHostDetail)
    // 返回键三个作用域（同一时刻只有一个 enabled，不双消费）：
    // 主机详情 → 主机列表；二级页 → 设置首页；设置首页 → 聊天页。
    BackHandler(enabled = section == null) { vm.closeSettings() }
    BackHandler(enabled = section != null && !inHostDetail) { vm.closeSettingsSection() }
    BackHandler(enabled = inHostDetail) { vm.closeHostSettings() }
    when (section) {
        SETTINGS_SECTION_CONNECTION -> ConnectionSettingsPage(vm, st, addressPrefill)
        SETTINGS_SECTION_DISPLAY -> DisplaySettingsPage(vm, st)
        SETTINGS_SECTION_DATA -> DataSettingsPage(vm, st)
        SETTINGS_SECTION_GATEWAY -> ModelGatewaySettingsPage(vm, st)
        SETTINGS_SECTION_ABOUT -> AboutSettingsPage(vm, st)
        else -> SettingsHomePage(vm, st)
    }
}

/**
 * 安全窗口开关（见文件头口径）：[enabled] 的页面不进截图、不进最近任务缩略图。
 * key 里带 [enabled]，所以「安全页 → 非安全页」会先 dispose（clearFlags）再加/不加，
 * 不会把 secure flag 残留到聊天页或后面的设置页。
 */
@Composable
private fun SecureWindow(enabled: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        if (enabled && window != null) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/* ============================ 构件（每族只有一套） ============================ */

/** 说明文字的强调档位：字号唯一 12sp，层级靠颜色而不是字号（审计 P1-9）。 */
internal enum class HintTone { Secondary, Body, Primary, Success, Warn, Danger }

/** 说明文字的唯一实现：12sp / 17sp 行高 / 无额外缩进；强调请传 [tone]。 */
@Composable
internal fun HintText(
    text: String,
    modifier: Modifier = Modifier,
    tone: HintTone = HintTone.Secondary,
    mono: Boolean = false,
) {
    val c = LocalPiColors.current
    Text(
        text,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontFamily = if (mono) FontFamily.Monospace else null,
        color = when (tone) {
            HintTone.Secondary -> c.secondary
            HintTone.Body -> c.onBackground
            HintTone.Primary -> c.primary
            HintTone.Success -> c.success
            HintTone.Warn -> c.warn
            HintTone.Danger -> c.danger
        },
        modifier = modifier,
    )
}

/** 分组标签（唯一实现）：与内容同一条 20dp 内容线，下面留 8dp。 */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = LocalPiColors.current.secondary,
        modifier = Modifier.padding(bottom = SettingsDimens.GapRow),
    )
}

/** 主按钮（唯一实现）：48dp 最小高 + 14dp 圆角 + 16sp；页底全宽，行内用 weight 分配。 */
@Composable
internal fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val c = LocalPiColors.current
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.fillMaxWidth().heightIn(min = SettingsDimens.RowMinHeight),
        shape = RoundedCornerShape(SettingsDimens.RadiusControl),
        colors = ButtonDefaults.buttonColors(containerColor = c.primary),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(text, fontSize = 16.sp)
        }
    }
}

/** 次按钮（唯一实现）：与主按钮同高同圆角，容器色 `surfaceVariant`、字号 14sp。 */
@Composable
private fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = LocalPiColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = SettingsDimens.RowMinHeight),
        shape = RoundedCornerShape(SettingsDimens.RadiusControl),
        colors = ButtonDefaults.buttonColors(containerColor = c.surfaceVariant, contentColor = c.onBackground),
    ) { Text(text, fontSize = 14.sp) }
}

/** 文本次按钮（唯一实现）：13sp + 48dp 点按区；[secondary] = 次级色（取消 / 收起这类）。 */
@Composable
internal fun PiTextButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    secondary: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val c = LocalPiColors.current
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = SettingsDimens.RowMinHeight),
    ) { Text(text, fontSize = 13.sp, color = if (secondary) c.secondary else c.primary) }
}

/**
 * 危险文本按钮（唯一实现）：只封装「TextButton + 红字」。
 * 审计 §4.1-2：本 App 的危险操作一律红字不红底，别改成填充色，也别给普通次按钮套 danger。
 */
@Composable
private fun DangerTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPiColors.current
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = SettingsDimens.RowMinHeight)) {
        Text(text, fontSize = 13.sp, color = c.danger)
    }
}

/**
 * 文本输入框的唯一实现（表单行、端口、配对码、地址编辑都走它）。
 *
 * `placeholder` 显式 `maxLines = 1` + 省略号：`singleLine = true` 只管 value，不管 placeholder，
 * 特大字号下占位符会换行把输入框从 56dp 撑到 105dp（审计 P0-5）。
 */
@Composable
private fun PiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    mono: Boolean = false,
    fontSize: TextUnit = 14.sp,
    keyboardType: KeyboardType = KeyboardType.Text,
    letterSpacing: TextUnit = 0.sp,
    centered: Boolean = false,
    secret: Boolean = false,
    /** >1 时允许折行（地址这种长 URL 不该靠横向滚动看尾巴，见 [AddressEditRow]）。 */
    maxLines: Int = 1,
) {
    val c = LocalPiColors.current
    val keyboard = LocalSoftwareKeyboardController.current
    // secret 字段默认密文显示，点眼睛临时看到明文（A2-P0-4：截图/肩萨带不走 token）
    var reveal by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = maxLines == 1,
        maxLines = maxLines,
        shape = RoundedCornerShape(SettingsDimens.RadiusControl),
        // A12/IME：单行输入默认给「完成」动作（收键盘）；多行输入（如地址 maxLines=3）保持换行。
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (maxLines == 1) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
        visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        placeholder = placeholder?.let { text ->
            {
                Text(
                    text,
                    fontSize = fontSize,
                    color = c.secondary.copy(alpha = PLACEHOLDER_ALPHA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingIcon = if (secret) {
            {
                IconButton(onClick = { reveal = !reveal }, modifier = Modifier.size(SettingsDimens.RowMinHeight)) {
                    Icon(
                        if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (reveal) t("ui.hide") else t("ui.show"),
                        tint = c.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else null,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = c.onBackground,
            fontSize = fontSize,
            fontFamily = if (mono) FontFamily.Monospace else null,
            letterSpacing = letterSpacing,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        ),
    )
}

/**
 * 表单行（唯一实现）：label 独占一行（13sp）+ 控件占整行宽。
 *
 * label 不再带 `start = 2.dp` 补偿 —— 左边缘就是骨架给的 20dp 内容线。
 * 值字段**不与「保存/添加」按钮同行**（真机反馈）：以前按钮占掉右侧 ~120dp，
 * 剩下的单行输入框装不下 `https://xuqianhui.tail7a2807.ts.net` 这种地址，尾部永远在框外，
 * 而单行 TextField 只能靠光标移动横向滚动（手指横拖是选区）——用户体感就是「滚不动」。
 * 现在输入框独占整行 + [maxLines] 允许折行，按钮另起一行由调用方渲染。
 */
@Composable
internal fun PiFieldRow(
    label: String?,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String? = null,
    secret: Boolean = false,
    mono: Boolean = false,
    maxLines: Int = 1,
) {
    val c = LocalPiColors.current
    Column(Modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                label,
                fontSize = 13.sp,
                color = c.secondary,
                modifier = Modifier.padding(bottom = SettingsDimens.GapInner),
            )
        }
        PiTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = placeholder,
            secret = secret,
            mono = mono,
            maxLines = maxLines,
        )
    }
}

/** 可点整行（唯一实现，也是全文件唯一 `clickable` 的手写处）：最小高 48dp + 12dp 圆角。 */
@Composable
internal fun PiClickableRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SettingsDimens.RadiusRow))
            .background(background)
            .clickable(onClick = onClick)
            .heightIn(min = SettingsDimens.RowMinHeight)
            .padding(vertical = SettingsDimens.GapRow),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 导航行（唯一实现）：分类行 / 本版更新内容 / 关于 / 使用教程共用一份。
 * [expanded] 为 null 时右侧是 `›`（导航），非 null 时是展开/收起图标（原地折叠）。
 */
@Composable
private fun NavRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingColor: Color? = null,
    expanded: Boolean? = null,
) {
    val c = LocalPiColors.current
    PiClickableRow(onClick = onClick) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.sp,
                color = c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = c.secondary, lineHeight = 17.sp)
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(SettingsDimens.GapRow))
            Text(trailingText, fontSize = 12.sp, color = trailingColor ?: c.secondary, maxLines = 1)
        }
        Spacer(Modifier.width(SettingsDimens.GapInner))
        Icon(
            when (expanded) {
                null -> Icons.Outlined.ChevronRight
                true -> Icons.Outlined.ExpandLess
                false -> Icons.Outlined.ExpandMore
            },
            contentDescription = if (expanded == null) null else if (expanded) t("subagent.collapse") else t("subagent.expand"),
            tint = c.secondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 分组卡（唯一实现）：1dp 描边 + 14dp 圆角 + 卡内 14dp、行距 8dp。 */
@Composable
internal fun PiCard(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalPiColors.current
    Surface(
        color = c.surface,
        shape = RoundedCornerShape(SettingsDimens.RadiusControl),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, c.outline, RoundedCornerShape(SettingsDimens.RadiusControl)),
    ) {
        Column(
            Modifier.padding(SettingsDimens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SettingsDimens.GapRow),
            content = content,
        )
    }
}

/** 开关行（唯一实现）：标题 + 可选说明吃剩余宽度，开关右止于内容线。 */
@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    caption: String? = null,
    enabled: Boolean = true,
) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = SettingsDimens.RowMinHeight), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = c.onBackground)
            if (caption != null) HintText(caption)
        }
        Spacer(Modifier.width(SettingsDimens.GapRow))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
        )
    }
}

/**
 * 横滑 chip 行（唯一实现）：8dp 间距 + 右端预留一个页边距。
 * 三处 chip 行都不换行（窄屏必须横滑，见审计 §4.1-7）；右端 spacer 让末 chip 在特大字号下
 * 不会压到屏幕物理边（审计 P1-2）。
 */
@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SettingsDimens.GapRow),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            content()
            Spacer(Modifier.width(SettingsDimens.PageMargin))
        },
    )
}

/* ----------------------------- 首页 ----------------------------- */

@Composable
private fun SettingsHomePage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    val updateHint = updateHomeHint(st.appInfo.result, st.appInfo.versionName, st.appInfo.error, st.appInfo.checking)
    val hintColor = if (updateHint?.startsWith(t("update.newVersionPrefix")) == true) c.primary else c.secondary
    // B-15（U9 逐项）：分类顺序与标题的唯一真源 = SettingsRegistry.kt#settingsSections(locale)；
    // SETTINGS_CATEGORIES 只补每类副标题键（与注册表同 id/同 titleKey，逐项注册表由 settingsItemRegistry 对账）。
    val sections = settingsSections(LocalStrings.current)
    val uriHandler = LocalUriHandler.current
    SettingsPage(title = t("settings.title"), onBack = { vm.closeSettings() }) {
        sections.forEach { section ->
            val cat = SETTINGS_CATEGORIES.firstOrNull { it.id == section.id }
            NavRow(
                title = section.title,
                subtitle = if (cat != null) t(cat.subtitleKey) else section.title,
                trailingText = if (section.id == SETTINGS_SECTION_ABOUT) updateHint else null,
                trailingColor = hintColor,
                onClick = { vm.openSettingsSection(section.id) },
            )
            HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
            // 主机切换上提一级：紧跟在「连接与配对」分类行之后（显示、数据、网关、关于之前）。
            if (section.id == SETTINGS_SECTION_CONNECTION) {
                Spacer(Modifier.height(SettingsDimens.GapSection))
                SettingsHostSwitcher(vm, st)
                Spacer(Modifier.height(SettingsDimens.GapSection))
            }
        }
        Spacer(Modifier.height(SettingsDimens.GapSection))
        // 版本号只在「关于」里展示；设置首页底部只留可点的 GitHub 仓库地址。
        PiTextButton(
            text = PI_HUB_REPO_URL,
            onClick = { runCatching { uriHandler.openUri(PI_HUB_REPO_URL) } },
            secondary = true,
        )
    }
}

/**
 * 设置首页的主机切换区（「连接与配对」分类行之后、显示分类行之前）：
 * 只列已保存主机（[UiState.hosts]），卡片样式/状态与 [HostsSection] 一致：
 * 整卡进主机详情（[AppViewModel.openHostSettings]），非当前主机带「使用」（[AppViewModel.selectHost]），
 * 当前主机带徽标；空列表给提示。
 */
@Composable
private fun SettingsHostSwitcher(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    SectionLabel(t("settings.hosts.title"))
    if (st.hosts.isEmpty()) {
        HintText(t("settings.hosts.empty"), tone = HintTone.Warn)
        return
    }
    st.hosts.forEach { host ->
        val active = host.id == st.activeHostId
        val pairedAt = st.hostPairedAt[host.id] ?: 0L
        PiCard {
            PiClickableRow(onClick = { vm.openHostSettings(host.id) }) {
                Icon(
                    if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (active) t("settings.hosts.currentHost") else t("settings.hosts.notInUse"),
                    tint = if (active) c.success else c.secondary,
                    modifier = Modifier.size(SettingsDimens.IconSlot),
                )
                Spacer(Modifier.width(SettingsDimens.GapRow))
                Column(Modifier.weight(1f)) {
                    Text(host.label, fontSize = 14.sp, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        host.baseUrl,
                        fontSize = 12.sp,
                        color = c.secondary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active) Badge(t("settings.hosts.currentTag"), c.success)
                        if (pairedAt > 0) Badge(t("settings.hosts.pairedTag"), c.primary) else Badge(t("settings.hosts.unpairedTag"), c.secondary)
                    }
                }
                if (!active) PiTextButton(text = t("settings.hosts.use"), onClick = { vm.selectHost(host.id) })
            }
        }
        Spacer(Modifier.height(SettingsDimens.GapInner))
    }
}

/* -------------------------- 二级页骨架 -------------------------- */

/**
 * 二级页统一骨架：返回键 + 标题 + **一个**滚动容器。
 *
 * 水平 padding 只在这里出现一次（[SettingsDimens.PageMargin]）；页面内容不再自加水平缩进。
 * 返回键保持 48dp 点按区（A1 硬指标），标题跟在槽位之后 —— 与 `Ui.kt` 的 `AboutScreen`、
 * `Tutorial.kt` 同一骨架口径（审计 §4.1-4：不引入 material3 TopAppBar 的 elevation/滚动行为）。
 */
@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalPiColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .systemBarInsets()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SettingsDimens.PageMargin),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = SettingsDimens.GapRow),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(SettingsDimens.RowMinHeight)) {
                Icon(
                    Icons.Outlined.ArrowBack,
                    contentDescription = t("common.back"),
                    tint = c.onBackground,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
        }
        Spacer(Modifier.height(SettingsDimens.GapRow))
        content()
        Spacer(Modifier.height(SettingsDimens.GapBottom))
    }
}

/* ------------------ 1 连接与配对（第二层 = 主机列表） ------------------ */

/**
 * 「连接与配对」= **主机列表**（第二层）。
 *
 * host-settings-r1 之前这一页把主机列表、**激活主机**的地址表、配对、令牌、默认目录混排：
 * 想看第二台主机的配置得先把它切成激活主机（等于改配置前先动连接）。
 * 现在这一层只留「换主机」与「添加主机」，其余跟着主机落到第三层 [HostSettingsPage]。
 */
@Composable
private fun ConnectionSettingsPage(vm: AppViewModel, st: UiState, addressPrefill: String) {
    // 第三层：已经在看某台主机 ⇒ 直接渲染那一台的详情（地址/配对/令牌/目录/运维/删除都在那一页）。
    val hostId = st.settingsHostId
    if (hostId != null) {
        HostSettingsPage(vm, st, hostId, addressPrefill)
        return
    }
    SettingsPage(title = t("settings.category.connection"), onBack = { vm.closeSettingsSection() }) {
        HostsSection(vm, st)
        Spacer(Modifier.height(SettingsDimens.GapSection))
        HintText(t("settings.conn.subtitle"))
    }
}

/**
 * 主机列表（r13 C4；host-settings-r1 改成**整卡可点进详情**）：
 * 行内只留「使用」与「当前 / 配对」徽标；改名与删除都搬进详情页（同一动作只留一处）。
 * 「添加」只入列表，点那一行的「使用」才切连接 —— 绝不在用户没点的时候换掉正在用的主机。
 */
@Composable
private fun HostsSection(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    var newHostUrl by rememberSaveable { mutableStateOf("") }
    var newHostLabel by rememberSaveable { mutableStateOf("") }

    SectionLabel(t("settings.hosts.title"))
    st.hosts.forEach { host ->
        val active = host.id == st.activeHostId
        // 配对徽标的数据源 = refreshHostsMeta 读到的 `pairedAt.<id>`（缺 / 0 = 未配对）。
        val pairedAt = st.hostPairedAt[host.id] ?: 0L
        PiCard {
            // 整卡可点 = 进这台主机的详情（第三层）；右侧「使用」有自己的点按区，不与整卡抢。
            PiClickableRow(onClick = { vm.openHostSettings(host.id) }) {
                Icon(
                    if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (active) t("settings.hosts.currentHost") else t("settings.hosts.notInUse"),
                    tint = if (active) c.success else c.secondary,
                    modifier = Modifier.size(SettingsDimens.IconSlot),
                )
                Spacer(Modifier.width(SettingsDimens.GapRow))
                Column(Modifier.weight(1f)) {
                    Text(host.label, fontSize = 14.sp, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        host.baseUrl,
                        fontSize = 12.sp,
                        color = c.secondary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active) Badge(t("settings.hosts.currentTag"), c.success)
                        if (pairedAt > 0) Badge(t("settings.hosts.pairedTag"), c.primary) else Badge(t("settings.hosts.unpairedTag"), c.secondary)
                    }
                }
                if (!active) PiTextButton(text = t("settings.hosts.use"), onClick = { vm.selectHost(host.id) })
            }
        }
        Spacer(Modifier.height(SettingsDimens.GapInner))
    }
    // 空列表提示放在循环之后：列表为空时它仍紧贴「主机」标签，非空时又不占位置。
    if (st.hosts.isEmpty()) {
        HintText(t("settings.hosts.empty"), tone = HintTone.Warn)
    }

    Spacer(Modifier.height(SettingsDimens.GapRow))
    PiFieldRow(
        label = null,
        value = newHostUrl,
        onChange = { newHostUrl = it },
        placeholder = t("settings.hosts.addressPlaceholder"),
        maxLines = 3,
    )
    PiFieldRow(
        label = null,
        value = newHostLabel,
        onChange = { newHostLabel = it },
        placeholder = t("settings.hosts.labelPlaceholder"),
        maxLines = 1,
    )
    // 默认工作目录不在这里收：添加完进主机详情（第三层）填，只有那一层认路径。
    HintText(t("settings.hosts.addHint"))
    PiTextButton(
        text = t("settings.hosts.add"),
        onClick = {
            vm.addHost(newHostUrl, newHostLabel)
            newHostUrl = ""
            newHostLabel = ""
        },
        enabled = newHostUrl.trim().isNotBlank(),
    )
}

/* ------------------------ 2 主机详情（第三层） ------------------------ */

/**
 * 主机详情（host-settings-r1）：设置拆到**每一台主机**自己的第三层。
 *
 * 段顺序（PLAN host-settings-r1 §2.3 + tls-pinning-r1 §2）：① 头部（名称 / 生效地址 / 使用或当前）② 地址表（添加 / 编辑 / 删除 /
 * 测速 / 最快地址 / 推荐）②b 证书指纹（自签 HTTPS 手填入口，先有指纹才能连）③ 配对（6 位码 / 已配对时间 / 设备名 /
 * 解除）④ 访问令牌（高级 / 回退）+ 默认工作目录 ⑤ 服务器运维（状态卡 / 恢复开关 / 重启 / 更新 / 进度）
 * ⑥「删除主机」的二次确认。
 *
 * 两条硬约束：
 *  1. **令牌不进 [UiState]**：初值只在这里用 `vm.hostTokenOf(hostId)` 读一次进本地 state，保存时才回写
 *     `setHostTokenFor`；状态快照 / 日志里拿不到明文。
 *  2. 所有动作都带 hostId：地址表写 `addresses.<hostId>`、配对写 `deviceToken.<hostId>`、运维走
 *     `loadAdminStatusFor / restartHubFor / updateHubFor`。只有 [HostDetailState.isActive] 才动连接/SSE，
 *     非当前主机的改动只写它自己的档案。
 *
 * 删除入口是头部卡里的危险按钮（危险动作只留一处按钮），二次确认对话框在页尾。
 *
 * @param addressPrefill 「智能推荐连接地址」的默认项（`UiState.addressPrefill`）：只填「添加地址」输入框，
 *   不落盘、不切换生效地址。
 */
@Composable
private fun HostSettingsPage(
    vm: AppViewModel,
    st: UiState,
    hostId: String,
    addressPrefill: String = "",
) {
    val c = LocalPiColors.current
    val detail = st.hostDetail?.takeIf { it.hostId == hostId }
    // 令牌初值：这台主机自己的明文只读这一次（不进 UiState）。读走 VM 的唯一 Prefs 实例，
    // 不再新建第二个 —— 令牌的写入路径仍然只有 setHostTokenFor。
    val initialToken = remember(hostId) { vm.hostTokenOf(hostId) }
    // 明文令牌不进 rememberSaveable（Bundle 可能被系统写盘）：旋转屏丢未保存输入可接受，
    // 初值总能从 SecretStore 经 hostTokenOf 重读（取舍见 host-settings-r1/LANE-E.md）。
    var token by remember(hostId) { mutableStateOf(initialToken) }
    var savedToken by remember(hostId) { mutableStateOf(initialToken) }
    var nameText by rememberSaveable(hostId, detail?.label) { mutableStateOf(detail?.label ?: "") }
    var cwdText by rememberSaveable(hostId, detail?.cwd) { mutableStateOf(detail?.cwd ?: "") }
    var newAddress by rememberSaveable { mutableStateOf("") }
    var editingAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var editingAddressText by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    // 指纹不是秘密（公开值），与其它详情输入一样按 hostId 存；存盘后 detail 变了会重新取到原值。
    var fingerprintText by rememberSaveable(hostId, detail?.tlsFingerprint) {
        mutableStateOf(detail?.tlsFingerprint ?: "")
    }
    var repair by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // 重启控制台：null = 关；“restart” / “update” = 当前打开的模式（弹层可勾选重建哪些会话）。
    var consoleMode by rememberSaveable { mutableStateOf<String?>(null) }
    val home = st.home
    // 状态卡只显示属于这台主机的那份（adminForHost 拦串台：A 的状态不能盖到 B）。
    val status = st.adminStatus.takeIf { st.adminForHost == hostId }
    val adminError = st.adminError.takeIf { st.adminForHost == hostId }
    val progress = st.adminProgress.takeIf { st.adminForHost == hostId }
    val notice = st.adminNotice.takeIf { st.adminForHost == hostId }
    val noticeIsError = st.adminNoticeError

    SettingsPage(title = t("settings.hostDetail.title"), onBack = { vm.closeHostSettings() }) {
        if (detail == null) {
            HintText(t("settings.hostDetail.loading"))
        } else {
            // ---------- ① 头部：名称 / 生效地址 / 使用或当前 ----------
            SectionLabel(t("settings.hostDetail.host"))
            PiCard {
                PiFieldRow(
                    label = t("settings.hostDetail.name"),
                    value = nameText,
                    onChange = { nameText = it },
                    placeholder = t("settings.hostDetail.namePlaceholder"),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PiTextButton(
                        text = t("settings.hostDetail.saveName"),
                        onClick = { vm.renameHost(hostId, nameText) },
                        enabled = nameText.trim().isNotBlank() && nameText.trim() != detail.label,
                    )
                    Spacer(Modifier.weight(1f))
                    if (detail.isActive) Badge(t("settings.hostDetail.currentHost"), c.success)
                }
                HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            detail.baseUrl,
                            fontSize = 13.sp,
                            color = c.onBackground,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        HintText(
                            if (detail.isActive) t("settings.hostDetail.isCurrent")
                            else t("settings.hostDetail.notCurrent"),
                        )
                    }
                    if (!detail.isActive) {
                        Spacer(Modifier.width(SettingsDimens.GapRow))
                        PiTextButton(text = t("settings.hostDetail.use"), onClick = { vm.selectHost(hostId) })
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DangerTextButton(text = t("settings.hostDetail.deleteHost"), onClick = { confirmDelete = true })
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ② 地址表：添加 / 编辑 / 删除 / 测速 / 最快地址 / 推荐 ----------
            SectionLabel(t("settings.hostDetail.serverAddress"))
            LaunchedEffect(addressPrefill) {
                if (addressPrefill.isNotBlank() && newAddress.isBlank()) newAddress = addressPrefill
            }
            detail.addresses.forEach { addr ->
                if (editingAddress != null && normalizeBaseUrl(editingAddress!!) == normalizeBaseUrl(addr)) {
                    AddressEditRow(
                        value = editingAddressText,
                        onChange = { editingAddressText = it },
                        canSave = editingAddressText.trim().isNotBlank(),
                        onSave = {
                            vm.editDetailAddress(addr, editingAddressText)
                            editingAddress = null
                        },
                        onCancel = { editingAddress = null },
                    )
                } else {
                    HostAddressRow(
                        address = addr,
                        active = normalizeBaseUrl(addr) == normalizeBaseUrl(detail.baseUrl),
                        // 测速进行中就把「测速中」落到每一行（与合并前同一口径）。
                        latency = when {
                            detail.probing -> t("settings.hostDetail.probing")
                            else -> detail.probes
                                .firstOrNull { normalizeBaseUrl(it.url) == normalizeBaseUrl(addr) }
                                ?.let { formatLatency(it) }
                        },
                        canDelete = detail.addresses.size > 1,
                        onSelect = { vm.selectDetailAddress(addr) },
                        onEdit = {
                            editingAddress = addr
                            editingAddressText = addr
                        },
                        onDelete = { vm.removeDetailAddress(addr) },
                    )
                }
                Spacer(Modifier.height(SettingsDimens.GapInner))
            }
            PiFieldRow(
                label = null,
                value = newAddress,
                onChange = { newAddress = it },
                // 占位文案只写「干什么」（300dp 宽下长占位会直接被省略号吃掉）；默认端口由下面那行 HintText 说。
                placeholder = t("settings.hostDetail.addAddress"),
                maxLines = 3,
            )
            HintText(t("settings.hostDetail.portHint", "port" to st.defaultPort))
            PiTextButton(
                text = t("settings.hostDetail.add"),
                onClick = {
                    vm.addDetailAddress(newAddress)
                    newAddress = ""
                },
                enabled = newAddress.trim().isNotBlank(),
            )
            // 前缀 / 去重提示：预览要跟真落盘的值一致（没写端口的 http 地址会被套上默认端口）。
            val addPreview = withDefaultPort(newAddress, st.defaultPort)
            when {
                newAddress.isBlank() -> Unit
                detail.addresses.any { normalizeBaseUrl(it) == normalizeBaseUrl(addPreview) } ->
                    HintText(t("settings.hostDetail.duplicate"))
                addPreview != newAddress.trim() -> HintText(t("settings.hostDetail.willUse", "address" to addPreview), mono = true)
            }
            Spacer(Modifier.height(SettingsDimens.GapRow))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PiTextButton(
                    text = if (detail.probing) t("settings.hostDetail.probing") else t("settings.hostDetail.probeAll"),
                    onClick = { vm.probeDetailAddresses() },
                    enabled = !detail.probing,
                )
                Spacer(Modifier.weight(1f))
                // 「使用最快地址」只在当前主机出现：它换的是**生效地址**，非当前主机没有生效地址可换。
                if (detail.isActive) {
                    val fastestUrl = detail.probes
                        .filter { it.reachable }
                        .minByOrNull { it.latencyMs ?: Long.MAX_VALUE }
                        ?.url
                    PiTextButton(
                        text = t("settings.hostDetail.useFastest"),
                        onClick = { if (fastestUrl != null) vm.selectDetailAddress(fastestUrl) },
                        enabled = fastestUrl != null && !detail.probing,
                    )
                }
            }
            if (!detail.probing && detail.probes.isNotEmpty()) {
                val total = detail.probes.size
                val reachable = detail.probes.filter { it.reachable }
                val fastest = reachable.mapNotNull { it.latencyMs }.minOrNull()
                HintText(
                    buildString {
                        append(t("settings.hostDetail.probeSummary", "total" to total, "reachable" to reachable.size))
                        if (fastest != null) append(t("settings.hostDetail.probeFastest", "ms" to fastest))
                        if (reachable.size < total) append(t("settings.hostDetail.probeUnreachable", "n" to (total - reachable.size)))
                    },
                    tone = if (reachable.isEmpty()) HintTone.Danger else HintTone.Secondary,
                )
            }
            if (detail.isActive) {
                ToggleRow(
                    title = t("settings.hostDetail.autoFailover"),
                    checked = st.autoAddress,
                    onCheckedChange = { vm.setAutoAddress(it) },
                    caption = if (st.autoAddress) null else t("settings.hostDetail.autoFailoverOff"),
                )
                // 「智能推荐」要真打请求（服务端 /v1/reach + 手机侧实测）：只有当前主机跑得动。
                ReachSuggestionSection(
                    suggestions = st.reachSuggestions,
                    loading = st.reachLoading,
                    error = st.reachError,
                    nextStep = st.reachNextStep,
                    listen = st.reachListen,
                    prefilled = newAddress,
                    onLoadReach = { vm.loadReachSuggestions() },
                    onAdoptReach = { vm.adoptReachSuggestion(it) },
                    onAdoptAndSwitch = { vm.addAndSwitchAddress(it) },
                    onPrefill = { newAddress = it },
                    onDismiss = { vm.dismissReachSuggestions() },
                )
            } else {
                HintText(t("settings.hostDetail.recommendHint"))
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ②b TLS 证书指纹（自签 HTTPS：先有指纹才能连上） ----------
            // 自签证书的主机在存指纹之前，连 claim 都握手不过（系统信任链必然拒），所以必须有手填入口。
            SectionLabel(t("settings.hostDetail.fingerprint"))
            PiCard {
                PiFieldRow(
                    label = t("settings.hostDetail.fingerprintLabel"),
                    value = fingerprintText,
                    onChange = { fingerprintText = it },
                    placeholder = t("settings.hostDetail.fingerprintPlaceholder"),
                    mono = true,
                    maxLines = 3,
                )
                val fingerprint = fingerprintText.trim()
                // 格式在本地先判一次（同一判据 `TlsPin.toPin` 也守 ViewModel 的写盘口）：不合法的值
                // 存进去就是「下次连接必失败还看不出为什么」。空串是合法输入 = 清除指纹。
                val fingerprintOk = fingerprint.isEmpty() || TlsPin.toPin(fingerprint) != null
                HintText(
                    tlsFingerprintLabel(detail.tlsFingerprint),
                    tone = if (detail.tlsFingerprint.isBlank()) HintTone.Warn else HintTone.Success,
                )
                if (!fingerprintOk) {
                    HintText(t("settings.hostDetail.fingerprintBad"), tone = HintTone.Danger)
                }
                PiTextButton(
                    text = t("settings.hostDetail.saveFingerprint"),
                    onClick = { vm.setHostTlsFingerprint(hostId, fingerprintText) },
                    enabled = fingerprintOk && fingerprint != detail.tlsFingerprint.trim(),
                )
                HintText(t("settings.hostDetail.fingerprintHint"))
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ③ 配对：6 位码 / 配对时刻 / 设备名 / 解除 ----------
            SectionLabel(t("settings.hostDetail.pairing"))
            PiCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(SettingsDimens.GapRow))
                    Text(
                        if (detail.pairedAt > 0) t("settings.hostDetail.pairedAt", "at" to pairedAtLabel(detail.pairedAt)) else t("settings.hostDetail.unpaired"),
                        fontSize = 14.sp,
                        color = if (detail.pairedAt > 0) c.success else c.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HintText(
                    t("settings.hostDetail.deviceNameLabel") + detail.deviceName.ifBlank { t("settings.hostDetail.thisDevice") } +
                        if (detail.deviceId.isBlank()) "" else t("settings.hostDetail.deviceIdSuffix", "id" to detail.deviceId.take(8)),
                )
                if (detail.pairedAt > 0) {
                    HintText(t("settings.hostDetail.pairedBearerHint"))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PiTextButton(text = if (repair) t("settings.hostDetail.cancelRepair") else t("settings.hostDetail.repair"), onClick = { repair = !repair })
                        Spacer(Modifier.weight(1f))
                        DangerTextButton(text = t("settings.hostDetail.unpair"), onClick = { confirmUnpair = true })
                    }
                    if (repair) {
                        PairCodeForm(
                            state = st.pairingState.takeIf { st.pairingForHost == hostId } ?: PairingState.Idle,
                            code = code,
                            onCode = { code = it },
                            onClaim = { input ->
                                repair = false
                                vm.claimPairingFor(hostId, input)
                            },
                        )
                    }
                } else {
                    PairCodeForm(
                        state = st.pairingState.takeIf { st.pairingForHost == hostId } ?: PairingState.Idle,
                        code = code,
                        onCode = { code = it },
                        onClaim = { input -> vm.claimPairingFor(hostId, input) },
                    )
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ④ 凭据：主令牌（高级 / 回退）+ 默认目录 ----------
            SectionLabel(t("settings.hostDetail.credentials"))
            PiCard {
                PiFieldRow(
                    label = t("settings.hostDetail.accessToken"),
                    value = token,
                    onChange = { token = it },
                    placeholder = UiCopy.token,
                    secret = true,
                )
                HintText(t("settings.hostDetail.tokenHint"))
                PiTextButton(
                    text = t("settings.hostDetail.saveToken"),
                    onClick = {
                        vm.setHostTokenFor(hostId, token)
                        savedToken = token
                    },
                    enabled = token != savedToken,
                )
                HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
                PiFieldRow(
                    label = t("settings.hostDetail.defaultCwd"),
                    value = cwdText,
                    onChange = { cwdText = it },
                    placeholder = UiCopy.cwd,
                )
                HintText(t("settings.hostDetail.cwdHint"))
                val cwdOk = cwdText.isBlank() || resolveHomePath(cwdText, home).trim().startsWith("/")
                PiTextButton(
                    text = t("settings.hostDetail.saveCwd"),
                    onClick = { vm.setHostCwdFor(hostId, cwdText) },
                    enabled = cwdOk && cwdText.trim() != detail.cwd.trim(),
                )
                if (!cwdOk) HintText(t("settings.hostDetail.cwdMustBeAbsolute"), tone = HintTone.Warn)
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ⑤ 服务器运维（并入主机）：状态 / 恢复开关 / 重启 / 更新 / 进度 ----------
            SectionLabel(t("settings.hostDetail.admin"))
            HintText(t("settings.hostDetail.adminHint"))
            if (status == null) {
                if (st.adminLoading && st.adminForHost == hostId) {
                    HintText(t("settings.hostDetail.adminLoading"))
                } else {
                    HintText(
                        adminError ?: t("settings.hostDetail.adminNotLoaded"),
                        tone = if (adminError != null) HintTone.Danger else HintTone.Secondary,
                    )
                    PiTextButton(text = t("settings.hostDetail.retry"), onClick = { vm.loadAdminStatusFor(hostId) })
                }
            } else {
                // 监听态是激活主机单例（loadReachListen 只对 isActive 拉）：别把别人的监听串过来
                AdminStatusCard(status, listen = if (detail.isActive) st.reachListen else null)
            }
            if (adminError != null && status != null) {
                HintText(adminError, tone = HintTone.Danger)
            }
            if (notice != null) {
                Spacer(Modifier.height(SettingsDimens.GapRow))
                HintText(
                    notice,
                    tone = if (noticeIsError) HintTone.Danger else HintTone.Body,
                )
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))
            // 恢复开关默认开（dispatch-r17 用户口径：重启/更新主动发一句「继续」，子代理随重启中断需重派）。
            ToggleRow(
                title = t("settings.hostDetail.resumeAfterRestart"),
                checked = status?.resumeAfterRestart ?: true,
                onCheckedChange = { vm.setResumeAfterRestartFor(hostId, it) },
                caption = t("settings.resumeAfterRestart.caption"),
                enabled = status != null,
            )
            Spacer(Modifier.height(SettingsDimens.GapSection))
            // 主/次按钮同族同高（审计 P0-4）：并排各占一半，间距 8dp。
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SettingsDimens.GapRow)) {
                PrimaryButton(
                    text = t("settings.hostDetail.restartServer"),
                    onClick = { consoleMode = "restart" },
                    enabled = status != null && progress == null,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = t("settings.hostDetail.updateServer"),
                    onClick = { consoleMode = "update" },
                    enabled = status?.canUpdate == true && progress == null,
                    modifier = Modifier.weight(1f),
                )
            }
            if (status != null) {
                Spacer(Modifier.height(SettingsDimens.GapRow))
                PiTextButton(
                    text = t("settings.admin.refreshStatus"),
                    onClick = { vm.loadAdminStatusFor(hostId) },
                    enabled = progress == null && !(st.adminLoading && st.adminForHost == hostId),
                )
            }
            if (status != null && !status.canUpdate) {
                Spacer(Modifier.height(SettingsDimens.GapRow))
                // 原因 + 主机上真该执行的命令都由服务端给（git 检出部署不是 npm i -g），这里只展示。
                HintText(t("settings.hostDetail.selfUpdateOff") + (status.updateDisabledReason ?: t("settings.hostDetail.selfUpdateSwitchOff")))
                status.updateHint?.takeIf { it.isNotBlank() }?.let { HintText(it, tone = HintTone.Body) }
            }
            if (progress != null) {
                Spacer(Modifier.height(SettingsDimens.GapRow))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = c.primary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(SettingsDimens.GapRow))
                    HintText(progress, modifier = Modifier.weight(1f), tone = HintTone.Body)
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ⑤a 插件管理（主机内服务端运维）：查看已安装 + 搜索/安装/删除都作用在这台主机 ----------
            HostPluginsSection(vm, st, hostId)
            Spacer(Modifier.height(SettingsDimens.GapSection))

            // ---------- ⑤b 活跃会话（dispatch-r12 U1/U2）：活跃 N/M + maxLive 上限 + 回收槽位 ----------
            // 不新增设置首页分类（五分类冻结），作为本主机详情的既有机能段；旧服务端 404 只降级隐藏不崩。
            SectionLabel(t("settings.hostDetail.liveSessions"))
            ActiveSessionsSection(
                vm = vm,
                hostId = hostId,
                st = st.activeSettings.takeIf { it.hostId == hostId } ?: ActiveSettingsState(hostId = hostId),
            )
            Spacer(Modifier.height(SettingsDimens.GapSection))
        }
    }
    // 进页拉一次**这台**主机的运维状态（旧服务端 404 → 状态卡提示升级 hub）。
    LaunchedEffect(hostId) { vm.loadAdminStatusFor(hostId) }
    // 进页拉一次活跃设置（settingsGet + live=1）；旧服务端 404 / 401 ⇒ 段内降级提示。
    LaunchedEffect(hostId) { vm.loadActiveSettingsFor(hostId) }
    // /v1/reach.listen 是当前实例的监听态：只有当前主机才拉，别把别人的监听态串过来。
    LaunchedEffect(hostId, detail?.isActive) {
        if (detail?.isActive == true) vm.loadReachListen()
    }
    // ---------- ⑥ 危险区（二次确认）：入口是头部卡里的危险按钮，语义沿用 r13 C4 主机列表那份 ----------
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("settings.hostDetail.deleteHostTitle")) },
            text = {
                Text(
                    if (st.hosts.size <= 1) {
                        t("settings.hostDetail.deleteLastHostNote")
                    } else {
                        t("settings.hostDetail.deleteHostNote", "label" to (detail?.label ?: hostId))
                    },
                )
            },
            confirmButton = {
                DangerTextButton(t("settings.hostDetail.delete"), onClick = {
                    confirmDelete = false
                    vm.deleteHost(hostId)
                    vm.closeHostSettings()
                })
            },
            dismissButton = { PiTextButton(t("settings.hostDetail.cancel"), onClick = { confirmDelete = false }, secondary = true) },
        )
    }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(t("settings.hostDetail.unpairTitle"), fontSize = 16.sp) },
            text = {
                Text(
                    t("settings.hostDetail.unpairNote"),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                DangerTextButton(t("settings.hostDetail.unpair"), onClick = {
                    confirmUnpair = false
                    repair = false
                    vm.unpairFor(hostId)
                })
            },
            dismissButton = { PiTextButton(t("settings.hostDetail.cancelButton"), onClick = { confirmUnpair = false }) },
        )
    }
    val consoleTarget = st.adminStatus?.takeIf { st.adminForHost == hostId }
    val mode = consoleMode
    if (mode != null && consoleTarget != null) {
        RestartConsoleDialog(
            status = consoleTarget,
            mode = mode,
            onDismiss = { consoleMode = null },
            onConfirm = { selected, prompts ->
                consoleMode = null
                if (mode == "update") vm.updateHubFor(hostId, selected, prompts)
                else vm.restartHubFor(hostId, selected, prompts)
            },
        )
    }
}

/** 配对时刻的展示文案（`已配对 2026-12-12 10:04` 的后半截）：按本机时区格式化，不猜服务端时区。 */
internal fun pairedAtLabel(ms: Long): String =
    java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

/**
 * 主机详情「证书指纹」那一行的只读文案（PLAN tls-pinning-r1 §2）：空 = 自签主机还没填（必填），
 * 非空 = 原值 + 已生效（指纹已进 `HubConfig`，下一次请求就带 pin）。
 */
internal fun tlsFingerprintLabel(saved: String): String {
    val text = saved.trim()
    return if (text.isEmpty()) Strings.t("settings.hostDetail.fingerprintNotSet") else Strings.t("settings.hostDetail.fingerprintSaved", "text" to text)
}

/**
 * 「端口」不再是一个独立输入框（用户反馈 2026-12-11：设置页与首连页都有一栏端口，大半是空的）：
 * 端口就是地址的一部分（`192.168.1.5:6768`）—— 地址里不写时才回落到 `prefs.defaultPort`（缺省 6768），
 * 两页都只用一句 [HintText] 把这个默认端口说清。`AppViewModel.setDefaultPort()` 保留（旧配置迁移/外部入口），
 * 但 UI 已不再调用它：改端口 = 在地址里写 `:端口`。
 */

/**
 * 「智能推荐连接地址」（§2.7）：服务端监听状态 + 每条候选的延迟/不可用原因/修复命令 + 两个显式动作。
 *
 * 排序在 [recommendAddresses]（纯函数，有单测）；这里只负责展示与「填入 / 加入并切换」。
 * 硬约束：**从不静默切换** —— 填入只改输入框，「加入并切换」才改生效地址。
 */
@Composable
private fun ReachSuggestionSection(
    suggestions: List<AddressSuggestion>?,
    loading: Boolean,
    error: String?,
    nextStep: String?,
    listen: ListenState?,
    prefilled: String,
    onLoadReach: () -> Unit,
    onAdoptReach: (String) -> Unit,
    onAdoptAndSwitch: (String) -> Unit,
    onPrefill: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    // 「推荐是怎么算出来的」：ⓘ 点开一段说明（用户要求：别只给结论，要能解释原理）。
    var showWhy by rememberSaveable { mutableStateOf(false) }
    if (showWhy) {
        AlertDialog(
            onDismissRequest = { showWhy = false },
            title = { Text(t("settings.recommend.howTitle"), fontSize = 16.sp) },
            text = {
                ScrollableDialogBody(spacing = 0.dp) {
                    Text(
                        buildString {
                            appendLine(t("settings.recommend.how1"))
                            appendLine(t("settings.recommend.how2"))
                            appendLine(t("settings.recommend.how3"))
                            appendLine(t("settings.recommend.how4"))
                            append(t("settings.recommend.how5"))
                        },
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            },
            confirmButton = { PiTextButton(t("settings.recommend.gotIt"), onClick = { showWhy = false }) },
        )
    }
    Spacer(Modifier.height(SettingsDimens.GapSection))
    Row(verticalAlignment = Alignment.CenterVertically) {
        PiTextButton(
            text = if (loading) t("settings.recommend.fetching") else t("settings.recommend.title"),
            onClick = onLoadReach,
            enabled = !loading,
        )
        IconButton(onClick = { showWhy = true }, modifier = Modifier.size(SettingsDimens.RowMinHeight)) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = t("settings.recommend.howToggle"),
                tint = c.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (suggestions != null || error != null) {
            PiTextButton(text = t("settings.recommend.collapse"), onClick = onDismiss, secondary = true)
        }
    }
    if (listen != null) {
        HintText(
            t("settings.recommend.listenPrefix") + listenLabel(listen),
            tone = if (listen.loopbackOnly) HintTone.Warn else HintTone.Secondary,
        )
    }
    if (error != null) {
        HintText(error, tone = HintTone.Danger)
    }
    if (suggestions != null) {
        if (suggestions.isEmpty()) {
            // 服务端说「只监听回环」时，把它的建议（USB / Tailscale）抬到前面：用户要的是「那我该怎么办」。
            HintText(
                nextStep?.takeIf { it.isNotBlank() } ?: t("settings.recommend.none"),
                tone = HintTone.Body,
            )
            Spacer(Modifier.height(SettingsDimens.GapRow))
        }
        suggestions.forEach { s ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SettingsDimens.GapInner)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        reachModeLabel(s.candidate.mode) + " · " + s.url,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (s.current) Badge(t("settings.recommend.current"), c.primary)
                    else if (s.known) Badge(t("settings.recommend.inList"), c.secondary)
                    if (s.recommended) Badge(t("settings.recommend.recommended"), c.success)
                }
                HintText(
                    suggestionStatusText(s),
                    tone = when {
                        s.phoneReachable == true -> HintTone.Success
                        s.phoneReachable == false || !s.serverUsable -> HintTone.Warn
                        else -> HintTone.Secondary
                    },
                )
                if (!s.action.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            s.action,
                            fontSize = 12.sp,
                            color = c.secondary,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        PiTextButton(
                            text = t("settings.recommend.copy"),
                            onClick = { copyToClipboard(context, s.action) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PiTextButton(
                        text = t("settings.recommend.fill"),
                        onClick = { onPrefill(s.url) },
                        enabled = !s.current && prefilled != s.url,
                    )
                    PiTextButton(
                        text = t("settings.recommend.add"),
                        onClick = { onAdoptReach(s.url) },
                        enabled = !s.known,
                    )
                    PiTextButton(
                        text = t("settings.recommend.addAndSwitch"),
                        onClick = { onAdoptAndSwitch(s.url) },
                        enabled = !s.current,
                    )
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapRow))
            HorizontalDivider(color = c.outline.copy(alpha = 0.5f))
        }
    }
}

@Composable
internal fun Badge(text: String, color: Color) {
    Text(
        text,
        fontSize = 12.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(SettingsDimens.GapInner))
            .background(color.copy(alpha = 0.12f))
            .padding(SettingsDimens.GapInner),
    )
    Spacer(Modifier.width(SettingsDimens.GapInner))
}

/** 服务端监听态 → 一行中文（`127.0.0.1:6768（仅本机回环）`）。 */
internal fun listenLabel(listen: ListenState): String {
    val host = listen.host?.ifBlank { null } ?: "?"
    val port = listen.port?.toString() ?: "?"
    val where = when {
        listen.wildcard -> Strings.t("settings.recommend.allInterfaces")
        listen.loopbackOnly -> Strings.t("settings.recommend.loopbackOnly")
        else -> ""
    }
    return "$host:$port$where"
}

/** 一条候选的状态文案：手机实测延迟优先，其次服务端 usable/原因（旧服务端没有 reason 时也不空白）。 */
internal fun suggestionStatusText(s: AddressSuggestion): String = when {
    s.phoneReachable == true -> Strings.t("settings.recommend.tierPhoneReachable") + (s.latencyMs?.let { " · $it ms" } ?: "")
    s.phoneReachable == false -> Strings.t("settings.recommend.tierPhoneUnreachable") + reasonSuffix(s.reason)
    s.serverUsable -> Strings.t("settings.recommend.tierServerAvailable")
    else -> Strings.t("settings.recommend.tierUnavailable") + reasonSuffix(s.reason)
}

private fun reasonSuffix(reason: String?): String = when (reason) {
    null, "" -> ""
    "loopback_only" -> Strings.t("settings.recommend.whyLoopback")
    "no_tailscale" -> Strings.t("settings.recommend.whyNoTailscale")
    "no_public_entry" -> Strings.t("settings.recommend.whyNoPublic")
    "usb_adb_required" -> Strings.t("settings.recommend.whyUsb")
    else -> Strings.t("settings.recommend.whyOther", "reason" to reason)
}

/* ---------------------------- 3 显示 ---------------------------- */

@Composable
private fun DisplaySettingsPage(vm: AppViewModel, st: UiState) {
    SettingsPage(title = t("settings.category.display"), onBack = { vm.closeSettingsSection() }) {
        SectionLabel(t("settings.theme"))
        ChipRow {
            THEME_OPTIONS.forEach { (mode, labelKey) ->
                FilterChip(
                    selected = st.themeMode == mode,
                    onClick = { vm.setThemeMode(mode) },
                    label = { Text(t(labelKey), fontSize = 13.sp) },
                )
            }
        }
        HintText(
            when (st.themeMode) {
                THEME_MODE_SYSTEM -> t("settings.theme.hintSystem")
                THEME_MODE_DARK -> t("settings.theme.hintFixedDark")
                else -> t("settings.theme.hintFixedLight")
            },
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        // 语言（i18n-r1 §4.4）：三档与 `Prefs.localeMode` 一一对应；点一下即改（vm.setLocaleMode）。
        SectionLabel(t("settings.language"))
        ChipRow {
            LOCALE_OPTIONS.forEach { (mode, labelKey) ->
                FilterChip(
                    selected = st.localeMode == mode,
                    onClick = { vm.setLocaleMode(mode) },
                    label = { Text(t(labelKey), fontSize = 13.sp) },
                )
            }
        }
        HintText(t("settings.locale.hint"))
        Spacer(Modifier.height(SettingsDimens.GapSection))
        SectionLabel(t("settings.font"))
        FontScaleSection(
            fontScale = st.fontScale,
            onSetFontScale = { vm.setFontScale(it) },
            onSetFontScaleFollow = { vm.setFontScaleFollow(it) },
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        SectionLabel(t("settings.streamingSend"))
        ChipRow {
            listOf(
                STREAMING_SEND_STEER to "settings.streamingSend.steer",
                STREAMING_SEND_FOLLOW_UP to "settings.streamingSend.followUp",
            ).forEach { (mode, labelKey) ->
                FilterChip(
                    selected = st.streamingSendMode == mode,
                    onClick = { vm.setStreamingSendMode(mode) },
                    label = { Text(t(labelKey), fontSize = 13.sp) },
                )
            }
        }
        HintText(t("settings.streamingSend.hint"))
    }
}

/**
 * 字号：一排横滑档位 chips 常驻 + 「跟随系统」开关（只缩放 sp，dp 布局不变）。
 *
 * 以前 chips 只在关掉「跟随系统」时才显示，而默认就是跟随 —— 用户打开「显示」只看得到
 * 一个 switch（真机反馈「字号调节无法使用」）。现在档位始终可见：点任一档位就落到手动档，
 * 同时把「跟随系统」关掉；开关打开时下面的提示说明当前是谁在管字号。
 */
@Composable
internal fun FontScaleSection(
    fontScale: String,
    onSetFontScale: (String) -> Unit,
    onSetFontScaleFollow: (Boolean) -> Unit,
) {
    val following = fontScale == "follow"
    ChipRow {
        listOf(
            "small" to "settings.font.small",
            "normal" to "settings.font.normal",
            "large" to "settings.font.large",
            "xlarge" to "settings.font.xlarge",
            "xxlarge" to "settings.font.xxlarge",
        ).forEach { (mode, labelKey) ->
            FilterChip(
                selected = !following && fontScale == mode,
                // 选档位 = 切到手动档（setFontScale 本身会把 follow 关掉），不需要先关开关
                onClick = { onSetFontScale(mode) },
                label = { Text(t(labelKey), fontSize = 13.sp) },
            )
        }
    }
    ToggleRow(
        title = t("settings.font.follow"),
        checked = following,
        onCheckedChange = onSetFontScaleFollow,
    )
    HintText(
        if (following) t("settings.font.hintFollow") else t("settings.font.hintManual"),
    )
}

/* -------------------------- 4 数据与缓存 -------------------------- */

@Composable
private fun DataSettingsPage(vm: AppViewModel, st: UiState) {
    val onUnhideWorkspace: (String) -> Unit = remember(vm) { { path -> vm.unhideWorkspace(path) } }
    SettingsPage(title = t("settings.category.data"), onBack = { vm.closeSettingsSection() }) {
        SessionCacheSection(
            enabled = st.cacheEnabled,
            retentionDays = st.cacheRetentionDays,
            stats = st.cacheStats,
            onSetEnabled = { vm.setCacheEnabled(it) },
            onSetRetention = { vm.setCacheRetentionDays(it) },
            onClear = { vm.clearCacheNow() },
        )
        Spacer(Modifier.height(SettingsDimens.GapPage))
        UnreadCleanupSection(
            days = st.unreadClearDays,
            onSetDays = { vm.setUnreadClearDays(it) },
        )
        if (st.hiddenWorkspaces.isNotEmpty()) {
            Spacer(Modifier.height(SettingsDimens.GapPage))
            SectionLabel(t("settings.hidden.title"))
            HintText(t("settings.hidden.note"))
            Spacer(Modifier.height(SettingsDimens.GapRow))
            st.hiddenWorkspaces.forEach { path ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = SettingsDimens.RowMinHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        path,
                        fontSize = 12.sp,
                        color = LocalPiColors.current.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PiTextButton(text = t("settings.hidden.unhide"), onClick = { onUnhideWorkspace(path) })
                }
            }
        }
    }
}

/**
 * 定期清理会话未读（数据与缓存页）：档位 0/1/7/30 天，到达间隔自动把全部会话标为已读。
 * 只影响本机未读绿点（readAt），不动服务端会话内容。
 */
@Composable
private fun UnreadCleanupSection(
    days: Int,
    onSetDays: (Int) -> Unit,
) {
    SectionLabel(t("settings.unreadCleanup"))
    ChipRow {
        UNREAD_CLEAR_DAY_OPTIONS.forEach { option ->
            val label = when (option) {
                1 -> t("settings.unreadCleanup.day1")
                7 -> t("settings.unreadCleanup.days7")
                30 -> t("settings.unreadCleanup.days30")
                else -> t("settings.unreadCleanup.off")
            }
            FilterChip(
                selected = days == option,
                onClick = { onSetDays(option) },
                label = { Text(label, fontSize = 13.sp) },
            )
        }
    }
    HintText(t("settings.unreadCleanup.hint"))
}

/* ---------------------- 5 插件管理（主机内服务端运维） ---------------------- */

/**
 * 主机详情 → 插件管理（[HostSettingsPage] ⑤a）：三段只读（复用 [PluginsBody]）+ 搜索安装 + 可删来源删除。
 *
 * 数据源按主机隔离（[UiState.pluginsHostId] / `plugins` / `pluginsError` / `pluginsLoading`）；
 * 进页先 `refreshExtensions(hostId)`；搜索/安装/删除都带 hostId 走 [AppViewModel] 的 hostEpoch 校验，
 * 确认框在渲染层（安装/删除都先弹 AlertDialog，确认文案含 source）。
 */
@Composable
private fun HostPluginsSection(vm: AppViewModel, st: UiState, hostId: String) {
    val c = LocalPiColors.current
    val forHost = st.pluginsHostId == hostId
    val info = if (forHost) st.plugins else null
    val err = if (forHost) st.pluginsError else null
    var query by rememberSaveable(hostId) { mutableStateOf("") }
    var searched by rememberSaveable(hostId) { mutableStateOf(false) }
    var pendingInstallSource by rememberSaveable(hostId) { mutableStateOf<String?>(null) }
    var pendingRemoveSource by rememberSaveable(hostId) { mutableStateOf<String?>(null) }

    // 进这台主机的详情就拉它的 /v1/plugins（按 hostId，非激活主机不借激活主机 api）。
    LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }

    SectionLabel(t("settings.hostDetail.plugins"))
    HintText(t("settings.hostDetail.plugins.hint"))
    when {
        // 错误优先：拉取失败时绝不能接着显示上一次的旧列表（A4 P0-4）。
        err != null -> {
            Text(err, fontSize = 13.sp, color = c.danger)
            Spacer(Modifier.height(SettingsDimens.GapRow))
            HintText(t("settings.plugins.scopeHint"))
        }
        info != null -> PluginsBody(
            info = info,
            onRemove = { source -> pendingRemoveSource = source },
            actionBusy = st.pluginActionBusy,
        )
        else -> {
            Text(t("settings.plugins.loading"), fontSize = 13.sp, color = c.secondary)
            Spacer(Modifier.height(SettingsDimens.GapInner))
            Text(t("settings.plugins.stuckHint"), fontSize = 11.sp, color = c.secondary)
        }
    }
    Spacer(Modifier.height(SettingsDimens.GapSection))

    // ---------- 添加插件：搜索 + 结果 + 确认安装 ----------
    PluginSectionTitle(t("settings.plugins.addTitle"))
    PiFieldRow(
        label = null,
        value = query,
        onChange = {
            query = it
            if (it.isBlank()) {
                searched = false
                vm.pluginClearSearch(hostId)
            }
        },
        placeholder = t("settings.plugins.searchPlaceholder"),
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PiTextButton(
            text = if (st.pluginSearchLoading) t("settings.plugins.searching") else t("settings.plugins.search"),
            onClick = {
                searched = true
                vm.pluginSearch(hostId, query)
            },
            enabled = query.trim().isNotEmpty() && !st.pluginSearchLoading && !st.pluginActionBusy,
        )
    }
    HintText(t("settings.plugins.searchHint"))
    if (st.pluginSearchLoading) {
        HintText(t("settings.plugins.searching"))
    }
    st.pluginSearchError?.let { HintText(it, tone = HintTone.Danger) }
    if (searched && !st.pluginSearchLoading && st.pluginSearchError == null && st.pluginSearchResults.isEmpty()) {
        HintText(t("settings.plugins.searchEmpty"))
    }
    st.pluginSearchResults.forEach { result ->
        Spacer(Modifier.height(SettingsDimens.GapInner))
        PiCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            result.name,
                            fontSize = 13.sp,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val kindLabel = pluginKindLabelKey(result.kind)?.let { t(it) } ?: result.kind
                        if (kindLabel.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(kindLabel, fontSize = 10.sp, color = c.secondary)
                        }
                        result.version?.takeIf { it.isNotBlank() }?.let { version ->
                            Spacer(Modifier.width(6.dp))
                            Text(version, fontSize = 10.sp, color = c.secondary)
                        }
                    }
                    Text(
                        result.source,
                        fontSize = 10.sp,
                        color = c.secondary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    result.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(desc, fontSize = 11.sp, color = c.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(SettingsDimens.GapRow))
                PiTextButton(
                    text = t("settings.plugins.install"),
                    onClick = { pendingInstallSource = result.source },
                    enabled = !st.pluginActionBusy && !st.pluginSearchLoading,
                )
            }
        }
    }

    // ---------- 操作进行中 / 结果提示 ----------
    if (st.pluginActionBusy) {
        Spacer(Modifier.height(SettingsDimens.GapRow))
        HintText(t("settings.plugins.busy"), tone = HintTone.Body)
    }
    if (st.pluginActionNotice != null || st.pluginActionError != null) {
        Spacer(Modifier.height(SettingsDimens.GapRow))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                st.pluginActionNotice?.let { HintText(it, tone = HintTone.Success) }
                st.pluginActionError?.let { HintText(it, tone = HintTone.Danger) }
            }
            PiTextButton(
                text = t("common.close"),
                onClick = { vm.pluginClearActionNotice(hostId) },
                secondary = true,
            )
        }
    }

    // ---------- 二次确认对话框（安装 / 删除） ----------
    val installSource = pendingInstallSource
    if (installSource != null) {
        AlertDialog(
            onDismissRequest = { if (!st.pluginActionBusy) pendingInstallSource = null },
            title = { Text(t("settings.plugins.confirmInstallTitle")) },
            text = { Text(t("settings.plugins.confirmInstallText", "source" to installSource)) },
            confirmButton = {
                PiTextButton(
                    text = t("settings.plugins.install"),
                    onClick = {
                        pendingInstallSource = null
                        vm.pluginInstall(hostId, installSource)
                    },
                    enabled = !st.pluginActionBusy,
                )
            },
            dismissButton = {
                PiTextButton(
                    text = t("settings.hostDetail.cancel"),
                    onClick = { pendingInstallSource = null },
                    secondary = true,
                )
            },
        )
    }
    val removeSource = pendingRemoveSource
    if (removeSource != null) {
        AlertDialog(
            onDismissRequest = { if (!st.pluginActionBusy) pendingRemoveSource = null },
            title = { Text(t("settings.plugins.confirmRemoveTitle")) },
            text = { Text(t("settings.plugins.confirmRemoveText", "source" to removeSource)) },
            confirmButton = {
                PiTextButton(
                    text = t("settings.plugins.remove"),
                    onClick = {
                        pendingRemoveSource = null
                        vm.pluginRemove(hostId, removeSource)
                    },
                    enabled = !st.pluginActionBusy,
                )
            },
            dismissButton = {
                PiTextButton(
                    text = t("settings.hostDetail.cancel"),
                    onClick = { pendingRemoveSource = null },
                    secondary = true,
                )
            },
        )
    }
}

/**
 * 插件三段的正文（原 `Ui.kt#PluginsBody`，只换了宿主；旧服务端/空态降级分支保留）。
 * 主机已安装段按 web 口径分三组：pi install 插件（settingsPackages 可删来源带删除按钮 + localPackages 只读）、
 * 本地扩展（extensions 目录）、npm 直接装包（依赖/库，只读、不计入插件数、无删除按钮）。
 */
@Composable
private fun PluginsBody(
    info: PluginsInfo,
    onRemove: ((String) -> Unit)? = null,
    actionBusy: Boolean = false,
) {
    val c = LocalPiColors.current
    // B-16（U3=A）：legacy / 空段 / 旧服务端未知三个判据只认纯函数 pluginsView（渲染层不自己判，A14）。
    val view = pluginsView(info)
    // 旧服务端（无 /v1/plugins）必须显式标注，否则用户会误以为「主机上一个插件都没装」
    if (view.legacy) {
        Text(
            t(view.warningKey ?: "settings.plugins.oldServer"),
            fontSize = 11.sp,
            color = c.warn,
        )
        Spacer(Modifier.height(SettingsDimens.GapRow))
    }
    view.sections.forEachIndexed { index, section ->
        when (section.id) {
            "host" -> {
                /* ---- ① 主机已安装（只读） ---- */
                PluginSectionTitle(t("settings.plugins.hostInstalled"))
                val host = info.host
                when {
                    section.oldServerUnknown -> Text(t("settings.plugins.unknownOldServer"), fontSize = 12.sp, color = c.secondary)
                    section.empty -> Text(t("settings.plugins.hostEmpty"), fontSize = 12.sp, color = c.secondary)
                    else -> {
                        host.agentDir?.let {
                            Text(
                                t("settings.plugins.dirPrefix") + pathDisplayLabel(it, LocalPiHome.current),
                                fontSize = 10.sp,
                                color = c.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(SettingsDimens.GapInner))
                        }
                        // ① pi install 插件：settingsPackages 可删来源（npm:/git:/https://github.com）带「删除」按钮，
                        //    localPackages 只读；② 本地扩展（extensions 目录）；③ npm 直接装包独立只读分组（无删除按钮）。
                        val installed = host.settingsPackages + host.localPackages
                        if (installed.isNotEmpty()) {
                            PluginGroupTitle(t("settings.plugins.installedPlugins"), installed.size)
                            host.settingsPackages.forEach { e ->
                                val src = e.source
                                val removable = onRemove != null && pluginRemovableSource(src)
                                PluginRow(
                                    name = e.name,
                                    kind = e.kind,
                                    detail = e.detail,
                                    bad = !e.exists,
                                    action = if (removable) {
                                        {
                                            PiTextButton(
                                                text = t("settings.plugins.remove"),
                                                onClick = { onRemove?.invoke(src.orEmpty()) },
                                                enabled = !actionBusy,
                                                secondary = true,
                                            )
                                        }
                                    } else null,
                                )
                            }
                            host.localPackages.forEach { e ->
                                PluginRow(name = e.name, kind = e.kind, detail = e.detail, bad = !e.exists)
                            }
                        }
                        if (host.extensions.isNotEmpty()) {
                            PluginGroupTitle(t("settings.plugins.localExtensions"), host.extensions.size)
                            host.extensions.forEach { e ->
                                PluginRow(name = e.name, kind = e.kind, detail = e.detail, bad = !e.exists)
                            }
                        }
                        if (host.npmPackages.isNotEmpty()) {
                            PluginGroupTitle(t("settings.plugins.npmPackages"), host.npmPackages.size)
                            host.npmPackages.forEach { e ->
                                PluginRow(
                                    name = e.name,
                                    kind = e.kind,
                                    detail = npmPackageDetail(e.version ?: e.detail, e.hasPiManifest),
                                    bad = !e.exists,
                                )
                            }
                            Spacer(Modifier.height(SettingsDimens.GapInner))
                            Text(t("settings.plugins.npmNote"), fontSize = 10.sp, color = c.secondary)
                        }
                        if (host.truncated) {
                            Spacer(Modifier.height(SettingsDimens.GapInner))
                            Text(t("settings.plugins.tooLong"), fontSize = 11.sp, color = c.secondary)
                        }
                    }
                }
                if (host.errors.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(t("settings.plugins.errorsPrefix", "n" to host.errors.size), fontSize = 11.sp, color = c.danger)
                    host.errors.take(3).forEach {
                        Text(it, fontSize = 11.sp, color = c.danger, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            "hub" -> {
                /* ---- ② 本机 hub 已加载 ---- */
                PluginSectionTitle(t("settings.plugins.hubLoaded"))
                val hub = info.hub
                if (section.empty) {
                    Text(
                        t("settings.plugins.hubEmpty"),
                        fontSize = 12.sp,
                        color = c.secondary,
                    )
                } else {
                    hub.extensions.forEach { ext ->
                        PluginRow(name = ext.name, kind = if (ext.ok) t("settings.plugins.loaded") else t("settings.plugins.loadFailed"), detail = ext.path, bad = !ext.ok)
                        ext.error?.let {
                            Text("  $it", fontSize = 10.sp, color = c.danger, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (hub.extras.isNotEmpty()) {
                    Spacer(Modifier.height(SettingsDimens.GapInner))
                    Text(t("settings.plugins.launchArgs") + hub.extras.joinToString(", "), fontSize = 11.sp, color = c.secondary)
                }
                if (hub.source.isNotBlank()) {
                    Text(t("settings.plugins.source", "source" to hub.source), fontSize = 11.sp, color = c.secondary)
                }
            }
            else -> {
                /* ---- ③ 客户端接入点 ---- */
                PluginSectionTitle(t("settings.plugins.clientPoints"))
                when {
                    section.oldServerUnknown -> Text(t("settings.plugins.unknownOldServer"), fontSize = 12.sp, color = c.secondary)
                    section.empty -> Text(t("settings.plugins.notDeclared"), fontSize = 12.sp, color = c.secondary)
                    else -> {
                        info.clientIntegrationPoints.forEach { p ->
                            PluginRow(name = p.name, kind = t("settings.plugins.readOnly"), detail = p.source, bad = false)
                        }
                        Spacer(Modifier.height(SettingsDimens.GapInner))
                        Text(t("settings.plugins.clientPointsNote"), fontSize = 10.sp, color = c.secondary)
                    }
                }
            }
        }
        if (index != view.sections.lastIndex) Spacer(Modifier.height(SettingsDimens.GapSection))
    }
}

@Composable
private fun PluginSectionTitle(text: String) {
    val c = LocalPiColors.current
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = c.primary,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

/** 主机已安装段内的小分组标题（`<标题> · <条数>`）：比三段大标题轻一档，不抢「主机已安装」主标题。 */
@Composable
private fun PluginGroupTitle(text: String, count: Int) {
    val c = LocalPiColors.current
    Text(
        "$text · $count",
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = c.secondary,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
    )
}

@Composable
private fun PluginRow(
    name: String,
    kind: String,
    detail: String?,
    bad: Boolean,
    action: (@Composable () -> Unit)? = null,
) {
    val c = LocalPiColors.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (bad) c.danger else c.success))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    fontSize = 13.sp,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Text(kind, fontSize = 10.sp, color = c.secondary)
            }
            if (!detail.isNullOrBlank()) {
                Text(detail, fontSize = 10.sp, color = c.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (action != null) {
            Spacer(Modifier.width(SettingsDimens.GapRow))
            action()
        }
    }
}

/* ------------------- 5b 模型网关（设置分类：当前主机） ------------------- */

/**
 * 设置 → 模型网关（[SETTINGS_SECTION_GATEWAY]）：只配置当前激活主机的模型与网关。
 * 无激活主机时给提示；有则先显示主机名，再复用 [PiConfigSection]（按 hostId 独立拉自己的摘要）。
 */
@Composable
private fun ModelGatewaySettingsPage(vm: AppViewModel, st: UiState) {
    val hostId = st.activeHostId
    SettingsPage(title = t("settings.category.gateway"), onBack = { vm.closeSettingsSection() }) {
        if (hostId.isBlank()) {
            HintText(t("settings.gateway.noHost"), tone = HintTone.Warn)
        } else {
            val hostLabel = st.hosts.firstOrNull { it.id == hostId }?.label ?: hostId
            HintText(t("settings.gateway.currentHost", "host" to hostLabel), tone = HintTone.Body)
            Spacer(Modifier.height(SettingsDimens.GapSection))
            PiConfigSection(vm, st, hostId = st.activeHostId)
        }
    }
}

/* -------------------- 6 服务器运维（并入主机详情） -------------------- */

/**
 * 运维状态卡：版本 / 运行时长 / 监听 / 模式 / 能力 + live 会话 + 中断会话提示。
 * host-settings-r1 后只由 [HostSettingsPage] 的「服务器运维」段渲染（独立运维页已删），形状不动。
 */
@Composable
private fun AdminStatusCard(status: AdminStatus, listen: ListenState?) {
    val c = LocalPiColors.current
    PiCard {
        AdminRow(t("settings.about.version"), status.version?.let { "v$it" } ?: t("settings.about.unknown"))
        AdminRow(t("settings.about.uptime"), formatUptime(status.startedAt, System.currentTimeMillis()) ?: t("settings.about.unknown"))
        AdminRow(
            t("settings.about.listen"),
            listen?.let { listenLabel(it) }
                ?: t("settings.about.listenNotCurrent"),
        )
        AdminRow(
            t("settings.about.restartMethod"),
            if (status.mode == "systemd") "systemd（systemctl --user restart）" else t("settings.about.restartReexec"),
        )
        // 点「更新服务端」到底会跑什么：npm 全局装 / git 检出拉取（服务端 env 决定），
        // 手机端看得见才能判断这台机器上点下去有没有意义。
        status.updateMethod?.takeIf { it.isNotBlank() }?.let { AdminRow(t("settings.about.updateMethod"), it) }
        AdminRow(
            t("settings.about.liveSessions"),
            t("settings.about.liveCount", "n" to status.liveSessions.size) +
                " · " + t("settings.about.eligibleCount", "n" to status.liveSessions.count { it.resumeEligible }),
        )
        status.lastRestart?.let { last ->
            AdminRow(
                t("settings.about.lastRestart"),
                last.state + (last.startedAt?.let { " · $it" } ?: "") +
                    if (last.resume) t("settings.about.resumeSkip", "resumed" to last.resumed, "skipped" to last.skipped) else t("settings.about.noResume"),
            )
        }
        if (status.interrupted.isNotEmpty()) {
            HintText(
                t("settings.about.interruptedCount", "n" to status.interrupted.size) +
                    if (status.resumeAfterRestart) t("settings.resumeAfterRestart.restoredHint")
                    else t("settings.resumeAfterRestart.notRestoredHint"),
                tone = HintTone.Warn,
            )
            // 全量展示（不再 take(5) 截断）：每行带逐会话结果（已重建/未勾选/跳过原因）。
            status.interrupted.forEach { s ->
                val outcome = when {
                    !s.resumeSelected -> t("settings.about.rowDeselected")
                    s.resumed && s.continueNotified -> t("settings.about.rowResumedContinued")
                    s.resumed -> t("settings.about.rowResumed")
                    else -> t("settings.about.rowSkipped", "reason" to adminSkipReasonLabel(s.reason))
                }
                Text(
                    "· " + (s.title ?: s.sessionId.take(8)) +
                        (if (s.wasStreaming) t("settings.about.wasGenerating") else "") +
                        "　" + outcome,
                    fontSize = 12.sp,
                    color = c.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 卡内标签行：标签列是**最小** 72dp（不再是硬编码固定宽），值列吃满剩余宽度并允许换行。
 * 特大字号下 4 字标签撑开标签列也不会被截断，值列宽度保持与重排前一致（审计 P1-3）。
 */
@Composable
private fun AdminRow(label: String, value: String) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = c.secondary, modifier = Modifier.widthIn(min = 72.dp))
        Text(value, fontSize = 12.sp, color = c.onBackground, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

/**
 * 重启/更新控制台：全量列出会被打断的活跃会话（标题 + 内容摘要 + 工作区 + pid + 生成中），
 * 可逐会话勾选「重启后重建并投继续提示」，可填一条自定义继续提示；
 * 不可重建的行（缺会话文件/空会话/inactive）仍显示但复选框禁用并注明原因。
 *
 * 纯选择逻辑在 [adminResumeSelection] / [adminResumePrompts]（有单测）。
 */
@Composable
private fun RestartConsoleDialog(
    status: AdminStatus,
    mode: String,
    onDismiss: () -> Unit,
    onConfirm: (List<String>?, Map<String, String>?) -> Unit,
) {
    val c = LocalPiColors.current
    val isUpdate = mode == "update"
    val eligibleIds = remember(status.liveSessions) {
        status.liveSessions.filter { it.resumeEligible }.map { it.id }
    }
    var selected by remember(status.liveSessions, status.resumeAfterRestart) {
        mutableStateOf(eligibleIds.toSet())
    }
    var prompt by rememberSaveable { mutableStateOf("") }
    val picked = eligibleIds.filter { it in selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(if (isUpdate) "settings.restartConsole.titleUpdate" else "settings.restartConsole.title"), fontSize = 16.sp) },
        text = {
            ScrollableDialogBody(spacing = SettingsDimens.GapInner) {
                HintText(
                    t(if (isUpdate) "settings.restartConsole.noteUpdate" else "settings.restartConsole.note", "n" to status.liveSessions.size),
                    tone = HintTone.Body,
                )
                if (status.liveSessions.isEmpty()) {
                    HintText(t("settings.restart.noRunning"))
                } else if (!status.resumeAfterRestart) {
                    HintText(t("settings.resumeAfterRestart.dialogOff"), tone = HintTone.Warn)
                    HintText(t("settings.restartConsole.disabledResume"), tone = HintTone.Body)
                } else {
                    HintText(t("settings.resumeAfterRestart.dialogOn"), tone = HintTone.Body)
                    HintText(t("settings.restartConsole.pickHint", "eligible" to eligibleIds.size), tone = HintTone.Body)
                }
                if (status.liveSessions.isNotEmpty()) {
                    status.liveSessions.forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = s.id in selected,
                                onCheckedChange = { on ->
                                    selected = if (on) selected + s.id else selected - s.id
                                },
                                enabled = status.resumeAfterRestart && s.resumeEligible,
                            )
                            Column(Modifier.weight(1f)) {
                                val title = s.title?.takeIf { it.isNotBlank() } ?: t("settings.restartConsole.unnamed")
                                Text(
                                    title + if (s.streaming) t("settings.restart.generating") else "",
                                    fontSize = 13.sp,
                                    color = c.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val preview = s.preview?.takeIf { it.isNotBlank() && it != s.title }
                                if (preview != null) {
                                    Text(
                                        preview,
                                        fontSize = 11.sp,
                                        color = c.secondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val meta = buildList {
                                    s.cwd?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    s.pid?.let { add("pid $it") }
                                }.joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        meta,
                                        fontSize = 10.sp,
                                        color = c.secondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!s.resumeEligible) {
                                    Text(
                                        t("settings.restartConsole.notEligible", "reason" to adminSkipReasonLabel(s.resumeSkipReason)),
                                        fontSize = 10.sp,
                                        color = c.secondary,
                                    )
                                }
                            }
                        }
                    }
                    if (status.resumeAfterRestart && eligibleIds.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(SettingsDimens.GapRow)) {
                            PiTextButton(
                                text = t("settings.restartConsole.selectAll"),
                                onClick = { selected = eligibleIds.toSet() },
                                enabled = picked.size != eligibleIds.size,
                            )
                            PiTextButton(
                                text = t("settings.restartConsole.selectNone"),
                                onClick = { selected = emptySet() },
                                enabled = picked.isNotEmpty(),
                            )
                        }
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = { Text(t("settings.restartConsole.promptLabel"), fontSize = 12.sp) },
                            placeholder = { Text(t("settings.restartConsole.promptPlaceholder"), fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 1,
                            maxLines = 3,
                        )
                    }
                }
            }
        },
        confirmButton = {
            DangerTextButton(
                t(if (isUpdate) "settings.restartConsole.confirmUpdate" else "settings.restartConsole.confirmRestart"),
                onClick = {
                    val selection = adminResumeSelection(status.liveSessions, selected, status.resumeAfterRestart)
                    // 显式选择（非 null）时，才把自定义提示映射到选中会话；null = 全部可重建时也映射到全部可重建 id。
                    val targets = selection ?: eligibleIds
                    val prompts = if (status.resumeAfterRestart) adminResumePrompts(targets, prompt) else null
                    onConfirm(selection, prompts)
                },
            )
        },
        dismissButton = { PiTextButton(t("settings.restart.cancel"), onDismiss) },
    )
}

/**
 * 活跃数量控制通道（dispatch-r12 U1/U2）：
 * - 头行「活跃 N/M」来自 `GET /v1/settings`（`live.count` / `effective.value`），旧服务端 404 只显示降级提示；
 * - `maxLive` 上限：步进 + 直接输入 + 保存，本地先按 `limits.min/max` 校验，保存走 `POST /v1/settings`；
 *   401/400/404 文案由 `activeSettingsErrorText` 给出；
 * - 活跃会话清单来自 `GET /v1/sessions?live=1`，每行显示标题与 `生成中/运行中/待唤醒/不活跃`，
 *   点「回收槽位」= `POST /v1/sessions/:id/inactive {inactive:true}`，成功后刷新计数/清单。
 */
@Composable
private fun ActiveSessionsSection(vm: AppViewModel, hostId: String, st: ActiveSettingsState) {
    val settings = st.settings
    if (settings == null) {
        if (st.loading) {
            HintText(t("settings.active.loading"))
        } else {
            HintText(
                st.error ?: t("settings.active.notLoaded"),
                tone = if (st.error != null) HintTone.Danger else HintTone.Secondary,
            )
            PiTextButton(text = t("settings.active.retry"), onClick = { vm.loadActiveSettingsFor(hostId, force = true) })
        }
    } else {
        ActiveSessionsBody(vm, hostId, st, settings)
    }
}

/** [ActiveSessionsSection] 拿到 settings 之后的正文（拆出来避免 Composable 早退，保持单一渲染路径）。 */
@Composable
private fun ActiveSessionsBody(vm: AppViewModel, hostId: String, st: ActiveSettingsState, settings: HubSettings) {
    val c = LocalPiColors.current
    val min = settings.minMaxLive
    val max = settings.maxMaxLive
    val unlimitedLabel = t("settings.maxLiveUnlimited")
    val capText: (Int?) -> String = { v -> if ((v ?: 0) > 0) v.toString() else unlimitedLabel }
    val savedValue = settings.maxLive ?: settings.effectiveValue ?: min
    var editText by rememberSaveable(hostId, settings.maxLive, settings.effectiveValue) {
        mutableStateOf(savedValue.toString())
    }
    val parsed = editText.toIntOrNull()
    PiCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    t("settings.active.count", "live" to settings.liveCount, "cap" to capText(settings.effectiveValue ?: settings.liveCap)),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HintText(
                    t("settings.active.effective", "value" to (settings.effectiveValue ?: "?"), "unlimited" to (if ((settings.effectiveValue ?: 0) == 0) t("settings.active.unlimitedSuffix", "label" to unlimitedLabel) else ""), "source" to (settings.effectiveSource ?: t("common.unknown"))) +
                        t("settings.active.allowedRange", "min" to min, "max" to max, "label" to unlimitedLabel),
                )
            }
            PiTextButton(text = t("settings.active.refresh"), onClick = { vm.loadActiveSettingsFor(hostId, force = true) })
        }
        HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PiTextButton(
                text = "−",
                onClick = { editText = ((parsed ?: savedValue) - 1).coerceIn(min, max).toString() },
                enabled = parsed != null && parsed > min && !st.saving,
            )
            PiTextField(
                value = editText,
                onValueChange = { v -> editText = v.filter { it.isDigit() }.take(7) },
                modifier = Modifier.width(72.dp),
                keyboardType = KeyboardType.Number,
                centered = true,
                enabled = !st.saving,
            )
            PiTextButton(
                text = "+",
                onClick = { editText = ((parsed ?: savedValue) + 1).coerceIn(min, max).toString() },
                enabled = parsed != null && parsed < max && !st.saving,
            )
            Spacer(Modifier.weight(1f))
            PiTextButton(
                text = if (st.saving) t("settings.active.saving") else t("settings.active.save"),
                onClick = { parsed?.let { vm.setMaxLiveFor(hostId, it) } },
                enabled = !st.saving && parsed != null && parsed in min..max &&
                    parsed != (settings.maxLive ?: settings.effectiveValue),
            )
        }
        if (parsed == null || parsed < min || parsed > max) {
            HintText(t("settings.active.mustBeInteger", "min" to min, "max" to max), tone = HintTone.Warn)
        }
        settings.fileError?.takeIf { it.isNotBlank() }?.let {
            HintText(t("settings.active.fileBroken", "detail" to it), tone = HintTone.Warn)
        }
        st.error?.takeIf { it.isNotBlank() }?.let {
            HintText(it, tone = HintTone.Danger)
        }
    }
    Spacer(Modifier.height(SettingsDimens.GapRow))
    HintText(t("settings.active.listTitle", "n" to st.liveSessions.size))
    if (st.liveSessions.isEmpty() && st.liveError.isNullOrBlank()) {
        HintText(t("settings.active.none"))
    } else {
        st.liveError?.takeIf { it.isNotBlank() }?.let {
            HintText(it, tone = HintTone.Danger)
        }
        st.liveSessions.forEach { row ->
            PiCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.title,
                            fontSize = 14.sp,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            liveRowStatusLabel(row),
                            fontSize = 12.sp,
                            color = c.secondary,
                            maxLines = 1,
                        )
                    }
                    PiTextButton(
                        text = t("settings.active.reclaim"),
                        onClick = { vm.setSessionInactiveFor(hostId, row.id, true) },
                    )
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapInner))
        }
    }
}

/* ------------------------- 7 关于与教程 ------------------------- */

@Composable
private fun AboutSettingsPage(vm: AppViewModel, st: UiState) {
    var notesOpen by rememberSaveable { mutableStateOf(false) }
    var serverNotesOpen by rememberSaveable { mutableStateOf(false) }
    val hint = updateHomeHint(st.appInfo.result, st.appInfo.versionName, st.appInfo.error, st.appInfo.checking)
    SettingsPage(title = t("settings.category.about"), onBack = { vm.closeSettingsSection() }) {
        // 本版更新内容（vX）：离线来自 assets/CHANGELOG.md（gradle copyChangelog 生成）。
        NavRow(
            title = t("settings.changelog.thisVersion", "version" to st.appInfo.versionName),
            expanded = notesOpen,
            onClick = { notesOpen = !notesOpen },
        )
        if (notesOpen) {
            val notes = st.versionNotes
            if (notes == null) {
                HintText(t("settings.changelog.missing"))
            } else {
                notes.title?.let { HintText(it, tone = HintTone.Body) }
                notes.items.forEach { item ->
                    HintText("· $item", modifier = Modifier.padding(start = SettingsDimens.ListIndent))
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapRow))
        }
        // 服务端更新内容（R2）：最近一次 /v1/update 的 server.currentNotes，持久可查（可展开）。
        st.appInfo.result?.server?.currentNotes?.let { serverNotes ->
            NavRow(
                title = t("settings.changelog.serverVersion", "version" to serverNotes.version),
                expanded = serverNotesOpen,
                onClick = { serverNotesOpen = !serverNotesOpen },
            )
            if (serverNotesOpen) {
                serverNotes.title?.let { HintText(it, tone = HintTone.Body) }
                serverNotes.items.forEach { item ->
                    HintText("· $item", modifier = Modifier.padding(start = SettingsDimens.ListIndent))
                }
                Spacer(Modifier.height(SettingsDimens.GapRow))
            }
        }
        if (!hint.isNullOrBlank()) {
            HintText(
                hint,
                tone = when {
                    hint.startsWith(t("update.newVersionPrefix")) -> HintTone.Primary
                    hint == t("settings.changelog.checkFailed") || hint == t("settings.changelog.unknownLatest") -> HintTone.Warn
                    else -> HintTone.Secondary
                },
            )
            Spacer(Modifier.height(SettingsDimens.GapRow))
        }
        // 服务端对客户端版本的 release notes（`android.notes`，§2.1）：**只有真的比本机新**才显示
        // （服务端给的是 GitHub latest 的 body，本机已装更新版时会比本机旧 —— 那种不能叫「新版本」）。
        st.appInfo.result?.android?.notes
            ?.takeIf { compareVersions(it.version, st.appInfo.versionName) > 0 }
            ?.let { notes ->
                HintText(t("settings.changelog.newVersion", "version" to notes.version), tone = HintTone.Body)
                notes.items.take(6).forEach { item ->
                    HintText("· $item", modifier = Modifier.padding(start = SettingsDimens.ListIndent))
                }
                Spacer(Modifier.height(SettingsDimens.GapRow))
            }
        HorizontalDivider(color = LocalPiColors.current.outline)
        Spacer(Modifier.height(SettingsDimens.GapRow))
        AboutEntryRow(versionName = st.appInfo.versionName, onOpen = { vm.openAbout() })
        TutorialEntryRow(onOpen = { vm.openTutorial() })
    }
}

/** 设置/首连页尾部的「关于 ›」入口：一行可点，右侧带当前客户端版本。 */
@Composable
internal fun AboutEntryRow(versionName: String, onOpen: () -> Unit) {
    NavRow(title = t("settings.about"), trailingText = "v$versionName", onClick = onOpen)
}

/** 「使用教程 ›」入口：复用导航行的一份实现，不新造控件。 */
@Composable
internal fun TutorialEntryRow(onOpen: () -> Unit) {
    NavRow(title = t("settings.tutorial"), trailingText = t("settings.tutorial.trailing"), onClick = onOpen)
}

/* --------------------------- 地址表的一行 --------------------------- */

/**
 * 行内编辑服务器地址（真机反馈：编辑时 URL 在右边界被裁、手指拖不动也看不到尾部）。
 *
 * 以前这一行复用 `PiFieldRow(trailing = 保存/取消)`：两个按钮占掉右侧 ~120dp，单行输入框只剩
 * 一半宽；单行 TextField 的横向滚动只跟着光标走（手指横拖是选区，不是滚动），
 * 所以长地址（`https://xuqianhui.tail7a2807.ts.net`）的 `host:port` 尾巴永远够不到。
 * 现在：输入框独占整行 + 允许折到 3 行（地址不再需要横向滚动），按钮另起一行右对齐。
 */
@Composable
private fun AddressEditRow(
    value: String,
    onChange: (String) -> Unit,
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        PiFieldRow(label = null, value = value, onChange = onChange, mono = true, maxLines = 3)
        Row(
            Modifier.fillMaxWidth().padding(top = SettingsDimens.GapInner),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PiTextButton(text = t("settings.address.cancel"), onClick = onCancel, secondary = true)
            Spacer(Modifier.width(SettingsDimens.GapRow))
            PiTextButton(text = t("settings.address.save"), onClick = onSave, enabled = canSave)
        }
    }
}

/**
 * 多地址列表的一行（F1）：完整 URL + 延迟徽标 + 选中点 + 编辑/删除。
 * 点整行 = 手动选用（写 baseUrl 并重建连接；同时关掉「自动选最快」= 用户接管）；只剩一个地址时删除禁用。
 *
 * 两个行内 IconButton 都是 48dp 点按区（审计 P0-3：以前 `size(30.dp)` 只有 29.9dp 宽、且两个同款控件
 * 一个 29.9 / 一个 48，右边缘还差 1dp）。
 *
 * 操作按钮下沉到第二行（2026-12-11 vivo 实测）：300dp 宽 + 系统字号 1.25 的机器上，
 * 「16dp 状态点 + 8dp + 文本 + 8dp + 延迟徽标 + 2×48dp 按钮」把地址文本挤到 ~101dp，
 * `https://xuqianhui.tail7a2807.ts.net` 这类长 URL 只能看到前十几个字符且被省略号吃掉尾巴。
 * 现在地址占整行宽（至少 197dp @300dp），编辑/删除靠右对齐放第二行，点按区仍 48dp。
 */
@Composable
private fun HostAddressRow(
    address: String,
    active: Boolean,
    latency: String?,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalPiColors.current
    PiClickableRow(
        onClick = onSelect,
        background = if (active) c.surfaceVariant else Color.Transparent,
    ) {
        Column(Modifier.fillMaxWidth()) {
            // Top：地址折 3 行时延迟徽标/状态点贴首行基线，不浮到三行块的正中间（vivo 截图可见）。
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (active) t("settings.address.active") else t("settings.address.notSelected"),
                    tint = if (active) c.primary else c.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(SettingsDimens.GapRow))
                Text(
                    address,
                    fontSize = 13.sp,
                    color = c.onBackground,
                    // 3 行：v6 字面量（`http://[2001:da8:...:c793]:16770` = 52 字符）在 300dp 宽下
                    // 2 行只会断在数字中间并被省略号吃掉尾巴（vivo 真机截图为证）。
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (latency != null) {
                    Spacer(Modifier.width(SettingsDimens.GapRow))
                    HintText(
                        latency,
                        tone = when (latency) {
                            t("settings.address.timeout") -> HintTone.Danger
                            t("settings.address.probing") -> HintTone.Secondary
                            else -> HintTone.Success
                        },
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = SettingsDimens.GapInner),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onEdit, modifier = Modifier.size(SettingsDimens.RowMinHeight)) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = t("settings.address.edit"),
                        tint = c.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    enabled = canDelete,
                    modifier = Modifier.size(SettingsDimens.RowMinHeight),
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = t("settings.address.delete"),
                        tint = if (canDelete) c.secondary else c.outline,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/* ------------------------------ 设备配对 ------------------------------ */

/**
 * 「设备与配对」卡片（PLAN auth-simple §1.5）：输入电脑上显示的 6 位码 → 一次 claim → 已配对。
 * 首连页与设置页共用（首连页也必须能配对）。
 *
 * 卡内所有非标题行都补一个 24dp 图标槽（16 图标 + 8 间隔）：以前标题行有 icon+7dp spacer、摘要行没有，
 * 卡内两条文本基线错 22dp（审计 P1-4）。
 */
@Composable
internal fun DevicePairingCard(
    state: PairingState,
    deviceId: String,
    deviceName: String,
    pairedAt: Long,
    onClaim: (String) -> Unit,
    onUnpair: () -> Unit,
) {
    val c = LocalPiColors.current
    var code by rememberSaveable { mutableStateOf("") }
    // 已配对时输入框默认不出现（F4）：必须先点「重新配对」才展开。
    var repair by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by rememberSaveable { mutableStateOf(false) }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(t("settings.pair.unpairTitle"), fontSize = 16.sp) },
            text = {
                Text(
                    t("settings.pair.unpairNote"),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                DangerTextButton(t("settings.pair.unpair"), onClick = {
                    confirmUnpair = false
                    repair = false
                    onUnpair()
                })
            },
            dismissButton = { PiTextButton(t("settings.pair.cancel"), onClick = { confirmUnpair = false }) },
        )
    }
    PiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(SettingsDimens.GapRow))
            Text(t("settings.pair.title"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            Spacer(Modifier.weight(1f))
            Text(
                when (state) {
                    is PairingState.Paired -> t("settings.pair.paired")
                    is PairingState.Pairing -> t("settings.pair.pairing")
                    is PairingState.Error -> t("settings.pair.failed")
                    PairingState.Idle -> t("settings.pair.unpaired")
                },
                fontSize = 12.sp,
                color = if (state is PairingState.Paired) c.success else c.secondary,
            )
        }

        when (state) {
            is PairingState.Paired -> {
                // F4：已配对时只留一行摘要 + 两个链接，不摆输入框/配对按钮。
                Row(
                    Modifier.fillMaxWidth().padding(start = SettingsDimens.IconSlot),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("settings.pair.statusLine", "name" to deviceName.ifBlank { t("settings.hostDetail.thisDevice") }, "id" to deviceId.take(8)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (pairedAt > 0) {
                        val whenText = java.time.Instant.ofEpochMilli(pairedAt)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        Spacer(Modifier.width(SettingsDimens.GapRow))
                        HintText(whenText)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = SettingsDimens.IconSlot),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PiTextButton(text = if (repair) t("settings.pair.cancelRepair") else t("settings.pair.repair"), onClick = { repair = !repair })
                    Spacer(Modifier.weight(1f))
                    DangerTextButton(t("settings.pair.unpairThis"), onClick = { confirmUnpair = true })
                }
            }

            else -> PairCodeForm(state = state, code = code, onCode = { code = it }, onClaim = onClaim)
        }

        // 展开后的重新配对（F4）：输入框/按钮只在这里出现，已配对摘要区永远没有。
        if (state is PairingState.Paired && repair) {
            PairCodeForm(
                state = state,
                code = code,
                onCode = { code = it },
                onClaim = { c2 ->
                    repair = false
                    onClaim(c2)
                },
            )
        }
    }
}

/** 6 位配对码表单（未配对卡片与「重新配对」共用）：输入框 + 配对按钮 + 错误文言。 */
@Composable
private fun PairCodeForm(state: PairingState, code: String, onCode: (String) -> Unit, onClaim: (String) -> Unit) {
    val busy = state is PairingState.Pairing
    HintText(
        t("settings.pair.codeHint"),
        tone = HintTone.Body,
    )
    PiTextField(
        value = code,
        onValueChange = { input -> onCode(input.filter { it.isDigit() }.take(6)) },
        modifier = Modifier.fillMaxWidth(),
        placeholder = UiCopy.pairCode,
        enabled = !busy,
        fontSize = 22.sp,
        keyboardType = KeyboardType.Number,
        letterSpacing = 6.sp,
        centered = true,
    )
    PrimaryButton(
        text = t("settings.pair.pair"),
        onClick = { onClaim(code) },
        enabled = !busy && code.length == 6,
        loading = busy,
    )
    if (state is PairingState.Error) {
        HintText(state.message, tone = HintTone.Danger)
    }
}

/* ------------------------------ 本地缓存 ------------------------------ */

/**
 * 会话本地缓存（「数据与缓存」页）：开关 + 自动清理档位 + 立即清理 + 用量。
 *
 * 缓存让「打开用过的会话」先出内容再联网；正文属于隐私面，所以关掉时**同时清空**已缓存内容
 * （见 AppViewModel.setCacheEnabled），清理档位按「最后使用时刻」判（`cacheExpired`）。
 * 磁盘按主机分目录（`history-cache/<hostId>/`，PLAN host-settings-r1 G8）：本页的用量与清理
 * **只算当前主机**，切主机后统计跟着变（`st.cacheStats` 由 refreshCacheStats 按激活主机重算）。
 * 页首不再有裸分割线（审计 P1-6）：二级页首元素统一是骨架给的 8dp 空白。
 */
@Composable
private fun SessionCacheSection(
    enabled: Boolean,
    retentionDays: Int,
    stats: CacheStats,
    onSetEnabled: (Boolean) -> Unit,
    onSetRetention: (Int) -> Unit,
    onClear: () -> Unit,
) {
    ToggleRow(
        title = t("settings.cache.title"),
        checked = enabled,
        onCheckedChange = onSetEnabled,
        // 缓存按主机分目录（PLAN host-settings-r1 G8）：开关与用量、清理都只作用在用户正在使用的那一台。
        caption = t("settings.cache.note"),
    )
    Spacer(Modifier.height(SettingsDimens.GapRow))
    SectionLabel(t("settings.cache.autoClear"))
    ChipRow {
        // 0 = 不自动清理；其余是「超过 N 天没打开就清」
        listOf(0 to t("settings.cache.off"), 7 to t("settings.cache.days7"), 30 to t("settings.cache.days30")).forEach { (days, label) ->
            FilterChip(
                selected = retentionDays == days,
                onClick = { onSetRetention(days) },
                enabled = enabled,
                label = { Text(label, fontSize = 13.sp) },
            )
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HintText(
            when {
                !enabled -> t("settings.cache.disabled")
                stats.isEmpty -> t("settings.cache.noCache")
                stats.oldestAgeDays > 0 -> t("settings.cache.statsWithAge", "sessions" to stats.sessions, "size" to formatBytes(stats.bytes), "days" to stats.oldestAgeDays)
                else -> t("settings.cache.stats", "sessions" to stats.sessions, "size" to formatBytes(stats.bytes))
            },
            modifier = Modifier.weight(1f),
        )
        PiTextButton(
            text = t("settings.cache.clearNow"),
            onClick = { onClear() },
            enabled = !stats.isEmpty,
            secondary = stats.isEmpty,
        )
    }
}
