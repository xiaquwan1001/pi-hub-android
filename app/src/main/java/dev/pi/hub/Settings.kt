package dev.pi.hub

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设置（PLAN update-settings-r1 §2.7 P0-1；r13 C4 合并成**首页五类 + 五个二级页**）。
 *
 * 为什么要拆：以前设置页是一条 430 行 `ConnectScreen` 的无限长滚动，连接/配对/显示/数据/入口
 * 五类混排，找「字号」要滑过整张地址表；而首连页（1 个地址输入）和设置页（地址表/测速/推荐）
 * 是两种完全不同的信息密度。现在 `ConnectScreen` 只管首连，本文件管设置。
 *
 * FLAG_SECURE 按子页收窄（与独立 `AboutScreen`/`TutorialScreen` 同口径：**只有真的含凭据的页面才设**）：
 * 只有「连接与配对」（访问令牌 / 设备 id+name / 6 位码）进安全窗口 —— r13 把原来的「设备与配对」
 * 并进这一页后，安全窗口覆盖整页（含主机列表）；设置首页 / 显示 / 数据与缓存 / 服务器运维 / 关于
 * 不设，可以真机截图报障。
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
internal const val SETTINGS_SECTION_ADMIN = "admin"
internal const val SETTINGS_SECTION_ABOUT = "about"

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

/** 设置首页的一行：标题 + 一句「这里面有什么」+ 路由 id。 */
internal data class SettingsCategory(val id: String, val title: String, val subtitle: String)

/** 六类分组（顺序 = 用户从「要连上」到「看更新」的路径）。 */
internal val SETTINGS_CATEGORIES: List<SettingsCategory> = listOf(
    SettingsCategory(SETTINGS_SECTION_CONNECTION, "连接与配对", "主机 / 地址 / 配对 / 默认目录"),
    SettingsCategory(SETTINGS_SECTION_DISPLAY, "显示", "深浅色主题 / 字号 / 运行中发送方式"),
    SettingsCategory(SETTINGS_SECTION_DATA, "数据与缓存", "本地缓存与清理 / 已隐藏的工作区"),
    SettingsCategory(SETTINGS_SECTION_ADMIN, "服务器运维", "重启 / 更新 / 重载后恢复中断会话"),
    SettingsCategory(SETTINGS_SECTION_ABOUT, "关于与教程", "本版更新内容 / 使用教程 / 项目地址"),
)

/** 主题三档的展示顺序（值与 `Prefs.themeMode` 一一对应）。 */
private val THEME_OPTIONS = listOf(
    THEME_MODE_SYSTEM to "跟随系统",
    THEME_MODE_LIGHT to "浅色",
    THEME_MODE_DARK to "深色",
)

/** 与 `Ui.kt` 的 `PH_ALPHA` 同值（那边是 private，不能引用）；只给 [PiTextField] 的占位符用。 */
private const val PLACEHOLDER_ALPHA = 0.6f

/**
 * [addressPrefill] = 「智能推荐连接地址」的默认项（`UiState.addressPrefill`，由 AppRoot 显式传入）：
 * 只写进「添加地址」输入框的初始文本，用户可改；**不落盘、不切换生效地址**。
 */
@Composable
fun SettingsScreen(vm: AppViewModel, st: UiState, addressPrefill: String = st.addressPrefill) {
    val section = st.settingsSection
    // 只有含凭据的「连接与配对」进安全窗口；离开时 clearFlags（DisposableEffect 的 key 变化即 remove）
    SecureWindow(enabled = section == SETTINGS_SECTION_CONNECTION)
    // 返回键两个作用域：首页 → 回聊天页；二级页 → 回设置首页（同一时刻只有一个 enabled，不双消费）。
    BackHandler(enabled = section == null) { vm.closeSettings() }
    BackHandler(enabled = section != null) { vm.closeSettingsSection() }
    when (section) {
        SETTINGS_SECTION_CONNECTION -> ConnectionSettingsPage(vm, st, addressPrefill)
        SETTINGS_SECTION_DISPLAY -> DisplaySettingsPage(vm, st)
        SETTINGS_SECTION_DATA -> DataSettingsPage(vm, st)
        SETTINGS_SECTION_ADMIN -> AdminSettingsPage(vm, st)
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
private enum class HintTone { Secondary, Body, Primary, Success, Warn, Danger }

/** 说明文字的唯一实现：12sp / 17sp 行高 / 无额外缩进；强调请传 [tone]。 */
@Composable
private fun HintText(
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
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = LocalPiColors.current.secondary,
        modifier = Modifier.padding(bottom = SettingsDimens.GapRow),
    )
}

/** 主按钮（唯一实现）：48dp 最小高 + 14dp 圆角 + 16sp；页底全宽，行内用 weight 分配。 */
@Composable
private fun PrimaryButton(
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
private fun PiTextButton(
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
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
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
                        contentDescription = if (reveal) "隐藏" else "显示",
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
private fun PiFieldRow(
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
private fun PiClickableRow(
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
            contentDescription = if (expanded == null) null else if (expanded) "收起" else "展开",
            tint = c.secondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 分组卡（唯一实现）：1dp 描边 + 14dp 圆角 + 卡内 14dp、行距 8dp。 */
@Composable
private fun PiCard(content: @Composable ColumnScope.() -> Unit) {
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
    val hintColor = if (updateHint?.startsWith("发现新版本") == true) c.primary else c.secondary
    SettingsPage(title = "设置", onBack = { vm.closeSettings() }) {
        SETTINGS_CATEGORIES.forEach { cat ->
            NavRow(
                title = cat.title,
                subtitle = cat.subtitle,
                trailingText = if (cat.id == SETTINGS_SECTION_ABOUT) updateHint else null,
                trailingColor = hintColor,
                onClick = { vm.openSettingsSection(cat.id) },
            )
            HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(SettingsDimens.GapSection))
        HintText("Pi Hub v${st.appInfo.versionName} (code ${st.appInfo.versionCode})")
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
            .statusBarsPadding()
            .navigationBarsPadding()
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
                    contentDescription = "返回",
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

/* ------------------------ 1 连接与配对（r13 C4 合并） ------------------------ */

/**
 * 「连接与配对」页（PLAN r13 C4）：页面顺序 ① 主机 ② 服务器地址表/测速/推荐 ③ 配对卡 + 令牌 + 默认目录
 * ④ 保存连接。r13 之前 address / pairing 是两个独立页，用户要改一台机器的连接得来回切两次。
 */
@Composable
private fun ConnectionSettingsPage(vm: AppViewModel, st: UiState, addressPrefill: String) {
    // 令牌/目录按**激活主机**初始化：切主机后输入框要跟着换成那台的值，不能残留上一台的。
    var token by rememberSaveable(st.activeHostId, st.token) { mutableStateOf(st.token) }
    var cwd by rememberSaveable(st.activeHostId, st.cwd) { mutableStateOf(st.cwd) }
    val home = st.home
    SettingsPage(title = "连接与配对", onBack = { vm.closeSettingsSection() }) {
        HostsSection(vm, st)
        Spacer(Modifier.height(SettingsDimens.GapSection))
        AddressSection(vm, st, addressPrefill)
        Spacer(Modifier.height(SettingsDimens.GapSection))
        // 首选路径：6 位码配对（PLAN auth-simple §1.5）；主令牌退到下面的「高级 / 回退」。
        DevicePairingCard(
            state = st.pairingState,
            deviceId = st.deviceId,
            deviceName = st.deviceName,
            pairedAt = st.pairedAt,
            onClaim = { code -> vm.claimPairing(st.baseUrl, code) },
            onUnpair = { vm.unpairLocal() },
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        PiFieldRow(
            label = "访问令牌（高级 / 回退）",
            value = token,
            onChange = { token = it },
            placeholder = UiCopy.token,
            secret = true,
        )
        Spacer(Modifier.height(SettingsDimens.GapInner))
        HintText("已配对时只带设备令牌（Bearer），不再签名；这里的长期令牌只在未配对/回退时用。")
        Spacer(Modifier.height(SettingsDimens.GapSection))
        PiFieldRow(
            label = "默认工作目录",
            value = cwd,
            onChange = { cwd = it },
            placeholder = UiCopy.cwd,
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        PrimaryButton(
            text = "保存连接",
            onClick = { vm.saveConfig(st.baseUrl, token, cwd) },
            enabled = st.baseUrl.trim().isNotBlank() &&
                (token.trim().isNotBlank() || st.pairingState == PairingState.Paired) &&
                // 默认 cwd 可留空；填了就必须是绝对路径（`~` 先展开，与手输对话框同口径）
                (cwd.isBlank() || resolveHomePath(cwd, home).trim().startsWith("/")),
        )
    }
}

/**
 * 主机列表（r13 C4）：单选（点「使用」/当前行 = **显式**切换）、改名、删除（二次确认）、添加。
 * 「添加」只入列表，点那一行的「使用」才切连接 —— 绝不在用户没点的时候换掉正在用的主机。
 */
@Composable
private fun HostsSection(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    var renameTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var newHostUrl by rememberSaveable { mutableStateOf("") }
    var newHostLabel by rememberSaveable { mutableStateOf("") }
    var newHostCwd by rememberSaveable { mutableStateOf("") }

    SectionLabel("主机")
    if (st.hosts.isEmpty()) {
        HintText("还没有主机：填一个地址添加，或在下面直接「保存连接」（会建第一台 default 主机）。", tone = HintTone.Warn)
    }
    st.hosts.forEach { host ->
        val active = host.id == st.activeHostId
        PiCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (active) "当前主机" else "切换到此主机",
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
                    if (host.cwd.isNotBlank()) {
                        Text(host.cwd, fontSize = 11.sp, color = c.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (active) Badge("当前", c.success)
                else PiTextButton(text = "使用", onClick = { vm.selectHost(host.id) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PiTextButton(
                    text = "改名",
                    onClick = {
                        renameTarget = host.id
                        renameText = host.label
                    },
                    secondary = true,
                )
                PiTextButton(text = "删除", onClick = { deleteTarget = host.id }, secondary = true)
            }
        }
        Spacer(Modifier.height(SettingsDimens.GapInner))
    }

    // 改名：只改展示名，不动地址与凭据。
    renameTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("主机改名") },
            text = {
                Column {
                    PiFieldRow(label = null, value = renameText, onChange = { renameText = it }, maxLines = 2)
                    HintText("只改显示名，不动地址与凭据。")
                }
            },
            confirmButton = {
                PiTextButton(
                    text = "保存",
                    onClick = {
                        vm.renameHost(id, renameText)
                        renameTarget = null
                    },
                    enabled = renameText.trim().isNotBlank(),
                )
            },
            dismissButton = { PiTextButton("取消", onClick = { renameTarget = null }, secondary = true) },
        )
    }

    // 删除二次确认：删最后一台会回首次连接页（令牌一起清）。
    deleteTarget?.let { id ->
        val host = st.hosts.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除主机") },
            text = {
                Text(
                    if (st.hosts.size <= 1) {
                        "删除最后一台主机会回到首次连接页；它的访问令牌、设备令牌与地址表一并清掉。"
                    } else {
                        "会从列表删掉「${host?.label ?: id}」并清掉它的令牌与地址表；删的是当前主机会切到另一台。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteHost(id)
                    deleteTarget = null
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }

    Spacer(Modifier.height(SettingsDimens.GapRow))
    PiFieldRow(
        label = null,
        value = newHostUrl,
        onChange = { newHostUrl = it },
        placeholder = "主机地址（如 192.168.1.5:6768）",
        maxLines = 3,
    )
    PiFieldRow(
        label = null,
        value = newHostLabel,
        onChange = { newHostLabel = it },
        placeholder = "名称（可选，默认取地址）",
        maxLines = 1,
    )
    PiFieldRow(
        label = null,
        value = newHostCwd,
        onChange = { newHostCwd = it },
        placeholder = "默认目录（可选，绝对路径）",
        maxLines = 1,
    )
    HintText("「添加主机」只入列表；点那一行的「使用」才切换连接。")
    PiTextButton(
        text = "添加主机",
        onClick = {
            vm.addHost(newHostUrl, newHostLabel, newHostCwd)
            newHostUrl = ""
            newHostLabel = ""
            newHostCwd = ""
        },
        enabled = newHostUrl.trim().isNotBlank(),
    )
}

@Composable
private fun ColumnScope.AddressSection(vm: AppViewModel, st: UiState, addressPrefill: String) {
    // 「添加地址」输入框：智能推荐的默认项会**自动填进来**（§2.7），只填不落盘，用户可改。
    var newAddress by rememberSaveable { mutableStateOf("") }
    // 行内编辑中的地址（null = 没在编辑）：手滑写错 IP 的常见场景，不能逼用户删了重加。
    var editingAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var editingAddressText by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(addressPrefill) {
        if (addressPrefill.isNotBlank()) newAddress = addressPrefill
    }
    val effectiveUrl = st.baseUrl

    SectionLabel("服务器地址")
    st.hostAddresses.forEach { addr ->
        if (editingAddress != null && normalizeBaseUrl(editingAddress!!) == normalizeBaseUrl(addr)) {
            AddressEditRow(
                value = editingAddressText,
                onChange = { editingAddressText = it },
                canSave = editingAddressText.trim().isNotBlank(),
                onSave = {
                    vm.updateHostAddress(addr, editingAddressText)
                    editingAddress = null
                },
                onCancel = { editingAddress = null },
            )
        } else {
            HostAddressRow(
                address = addr,
                active = normalizeBaseUrl(addr) == normalizeBaseUrl(effectiveUrl),
                // 测速进行中就把「测速中」落到每一行：以前只有按钮变字，看不出到底在测哪几个。
                latency = when {
                    st.probingAddresses -> "测速中…"
                    else -> st.addressProbes
                        .firstOrNull { normalizeBaseUrl(it.url) == normalizeBaseUrl(addr) }
                        ?.let { formatLatency(it) }
                },
                canDelete = st.hostAddresses.size > 1,
                onSelect = { vm.selectHostAddress(addr) },
                onEdit = {
                    editingAddress = addr
                    editingAddressText = addr
                },
                onDelete = { vm.removeHostAddress(addr) },
            )
        }
        Spacer(Modifier.height(SettingsDimens.GapInner))
    }
    PiFieldRow(
        label = null,
        value = newAddress,
        onChange = { newAddress = it },
        // 占位文案只写「干什么」（300dp 宽下长占位会直接被省略号吃掉）；默认端口由下面那行 HintText 说。
        placeholder = "添加服务器地址",
        maxLines = 3,
    )
    // 端口不再单占一栏（用户反馈：一行 label + 专用输入框大半是空的）：默认端口并在地址输入框下面提一句，
    // 要别的端口直接在地址里写 `:端口`。首连页同一口径（Ui.kt 只用一句 HintText）。
    HintText("不带端口的 http 地址会用 :${st.defaultPort}（也可在地址里直接写 :端口）")
    // 添加按钮与页内其它按钮同一条左边缘（20dp）：以前它单独右对齐，同页两个次按钮一左一右。
    PiTextButton(
        text = "添加",
        onClick = {
            vm.addHostAddressEntry(newAddress)
            newAddress = ""
        },
        enabled = newAddress.trim().isNotBlank(),
    )
    // 前缀/去重提示：预览要跟真落盘的值一致（没写端口的 http 地址会被套上默认端口）。
    val addPreview = withDefaultPort(newAddress, st.defaultPort)
    when {
        newAddress.isBlank() -> Unit
        st.hostAddresses.any { normalizeBaseUrl(it) == normalizeBaseUrl(addPreview) } ->
            HintText("这条已经在列表里，重复的不会再加一条")
        addPreview != newAddress.trim() -> HintText("将使用 $addPreview", mono = true)
    }
    Spacer(Modifier.height(SettingsDimens.GapRow))
    PiTextButton(
        text = if (st.probingAddresses) "测速中…" else "一键测速",
        onClick = { vm.probeAllAddresses() },
        enabled = !st.probingAddresses,
    )
    // 测速结果汇总（用户反馈「体感只测了一个」）：把「测了几个 / 几个可达」明写出来，
    // 每行徽标也各自显示「测速中…」/「11 ms」/「超时」，不再只能靠一个按钮字猜。
    if (!st.probingAddresses && st.addressProbes.isNotEmpty()) {
        val total = st.addressProbes.size
        val reachable = st.addressProbes.filter { it.reachable }
        val fastest = reachable.mapNotNull { it.latencyMs }.minOrNull()
        HintText(
            buildString {
                append("已测 $total 个地址：${reachable.size} 个可达")
                if (fastest != null) append("（最快 $fastest ms）")
                if (reachable.size < total) append("，${total - reachable.size} 个不可达")
            },
            tone = if (reachable.isEmpty()) HintTone.Danger else HintTone.Secondary,
        )
    }
    ToggleRow(
        title = "自动换线选最快",
        checked = st.autoAddress,
        onCheckedChange = { vm.setAutoAddress(it) },
        caption = if (st.autoAddress) null else "已关闭自动换线：手动选的地址会被保留（想恢复就打开这个开关）。",
    )
    // 「智能推荐连接地址」：地址来自服务端 /v1/reach + 手机侧实测，点名 + 推荐项自动填入上面的输入框。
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
    val clipboard = LocalClipboardManager.current
    // 「推荐是怎么算出来的」：ⓘ 点开一段说明（用户要求：别只给结论，要能解释原理）。
    var showWhy by rememberSaveable { mutableStateOf(false) }
    if (showWhy) {
        AlertDialog(
            onDismissRequest = { showWhy = false },
            title = { Text("推荐是怎么算出来的？", fontSize = 16.sp) },
            text = {
                Text(
                    buildString {
                        appendLine("1. 服务端看着自己的网卡与监听地址，列出每条可能的接法：局域网 / 公网 IPv4 / 公网 IPv6 / Tailscale / 反代（/v1/reach）。")
                        appendLine("2. 每条候选都写明「现在还缺哪一步」：没监听、没公网入口、需要先建 USB 转发……能修的给出可直接复制的命令。")
                        appendLine("3. 手机对每条候选真打一次 GET /v1/health，延迟与可达性是手机侧实测，不是电脑自己猜的。")
                        appendLine("4. 排序：手机实测可达 > 服务端可用 > 当前不可用；同一档里按难度从易到难（USB → 局域网 → 公网直连 → Tailscale → 反代）。")
                        append("5. 推荐从不静默换线：点「填入」只改上面的输入框，点「加入并切换」才动生效地址。")
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = { PiTextButton("知道了", onClick = { showWhy = false }) },
        )
    }
    Spacer(Modifier.height(SettingsDimens.GapSection))
    Row(verticalAlignment = Alignment.CenterVertically) {
        PiTextButton(
            text = if (loading) "获取中…" else "智能推荐连接地址",
            onClick = onLoadReach,
            enabled = !loading,
        )
        IconButton(onClick = { showWhy = true }, modifier = Modifier.size(SettingsDimens.RowMinHeight)) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = "推荐是怎么算出来的",
                tint = c.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (suggestions != null || error != null) {
            PiTextButton(text = "收起", onClick = onDismiss, secondary = true)
        }
    }
    if (listen != null) {
        HintText(
            "服务端监听 " + listenLabel(listen),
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
                nextStep?.takeIf { it.isNotBlank() } ?: "没有可用候选地址（服务端 /v1/reach 没给出来）",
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
                    if (s.current) Badge("当前", c.primary)
                    else if (s.known) Badge("已在列表", c.secondary)
                    if (s.recommended) Badge("推荐", c.success)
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
                            text = "复制",
                            onClick = { clipboard.setText(AnnotatedString(s.action)) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PiTextButton(
                        text = "填入",
                        onClick = { onPrefill(s.url) },
                        enabled = !s.current && prefilled != s.url,
                    )
                    PiTextButton(
                        text = "加入",
                        onClick = { onAdoptReach(s.url) },
                        enabled = !s.known,
                    )
                    PiTextButton(
                        text = "加入并切换",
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
private fun Badge(text: String, color: Color) {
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
        listen.wildcard -> "（所有网卡）"
        listen.loopbackOnly -> "（仅本机回环：手机连不上，需要 USB 转发或 Tailscale）"
        else -> ""
    }
    return "$host:$port$where"
}

/** 一条候选的状态文案：手机实测延迟优先，其次服务端 usable/原因（旧服务端没有 reason 时也不空白）。 */
internal fun suggestionStatusText(s: AddressSuggestion): String = when {
    s.phoneReachable == true -> "手机实测可达" + (s.latencyMs?.let { " · $it ms" } ?: "")
    s.phoneReachable == false -> "手机实测不可达" + reasonSuffix(s.reason)
    s.serverUsable -> "服务端可用（还没测）"
    else -> "当前不可用" + reasonSuffix(s.reason)
}

private fun reasonSuffix(reason: String?): String = when (reason) {
    null, "" -> ""
    "loopback_only" -> "：服务端只监听了本机回环"
    "no_tailscale" -> "：没检测到 Tailscale"
    "no_public_entry" -> "：没有公网入口"
    "usb_adb_required" -> "：需要先建 USB 转发"
    else -> "：$reason"
}

/* ---------------------------- 3 显示 ---------------------------- */

@Composable
private fun DisplaySettingsPage(vm: AppViewModel, st: UiState) {
    SettingsPage(title = "显示", onBack = { vm.closeSettingsSection() }) {
        SectionLabel("主题")
        ChipRow {
            THEME_OPTIONS.forEach { (mode, label) ->
                FilterChip(
                    selected = st.themeMode == mode,
                    onClick = { vm.setThemeMode(mode) },
                    label = { Text(label, fontSize = 13.sp) },
                )
            }
        }
        HintText(
            if (st.themeMode == THEME_MODE_SYSTEM) "跟随手机系统的深色/浅色设置"
            else "固定为${if (st.themeMode == THEME_MODE_DARK) "深色" else "浅色"}，不随系统变化",
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        SectionLabel("字号")
        FontScaleSection(
            fontScale = st.fontScale,
            onSetFontScale = { vm.setFontScale(it) },
            onSetFontScaleFollow = { vm.setFontScaleFollow(it) },
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        SectionLabel("运行中发送")
        ChipRow {
            listOf(
                STREAMING_SEND_STEER to "⇥ 插队",
                STREAMING_SEND_FOLLOW_UP to "⏳ 排队",
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = st.streamingSendMode == mode,
                    onClick = { vm.setStreamingSendMode(mode) },
                    label = { Text(label, fontSize = 13.sp) },
                )
            }
        }
        HintText(
            "插队（默认）= 一句话马上加进这一轮；排队 = 等这轮说完再发。输入框右侧竖排动作列里的那颗闪电/时钟键是同一个开关。",
        )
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
            "small" to "小",
            "normal" to "标准",
            "large" to "大",
            "xlarge" to "特大",
            "xxlarge" to "特大+",
        ).forEach { (mode, label) ->
            FilterChip(
                selected = !following && fontScale == mode,
                // 选档位 = 切到手动档（setFontScale 本身会把 follow 关掉），不需要先关开关
                onClick = { onSetFontScale(mode) },
                label = { Text(label, fontSize = 13.sp) },
            )
        }
    }
    ToggleRow(
        title = "跟随系统",
        checked = following,
        onCheckedChange = onSetFontScaleFollow,
    )
    HintText(
        if (following) "当前跟着手机系统的字号缩放；选上面任一档位即改为 App 内固定字号。"
        else "App 内固定字号（不受手机系统字号影响）；打开「跟随系统」就回到系统缩放。",
    )
}

/* -------------------------- 4 数据与缓存 -------------------------- */

@Composable
private fun DataSettingsPage(vm: AppViewModel, st: UiState) {
    val onUnhideWorkspace: (String) -> Unit = remember(vm) { { path -> vm.unhideWorkspace(path) } }
    SettingsPage(title = "数据与缓存", onBack = { vm.closeSettingsSection() }) {
        SessionCacheSection(
            enabled = st.cacheEnabled,
            retentionDays = st.cacheRetentionDays,
            stats = st.cacheStats,
            onSetEnabled = { vm.setCacheEnabled(it) },
            onSetRetention = { vm.setCacheRetentionDays(it) },
            onClear = { vm.clearCacheNow() },
        )
        if (st.hiddenWorkspaces.isNotEmpty()) {
            Spacer(Modifier.height(SettingsDimens.GapPage))
            SectionLabel("已隐藏的工作区")
            HintText("侧边栏隐藏的工作区不会自动回来；要恢复就在这里逐条取消。")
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
                    PiTextButton(text = "取消隐藏", onClick = { onUnhideWorkspace(path) })
                }
            }
        }
    }
}

/* -------------------------- 5 服务器运维 -------------------------- */

@Composable
private fun AdminSettingsPage(vm: AppViewModel, st: UiState) {
    var confirmRestart by rememberSaveable { mutableStateOf(false) }
    // 进这一页才拉状态（旧服务端 404 → 卡片显示「升级 hub」）；监听态来自 /v1/reach.listen。
    LaunchedEffect(Unit) {
        vm.loadAdminStatus()
        vm.loadReachListen()
    }
    val status = st.adminStatus
    SettingsPage(title = "服务器运维", onBack = { vm.closeSettingsSection() }) {
        HintText("只重启/更新电脑上的 hub 进程，不改会话内容。默认不自动恢复中断的会话（保守）。")
        Spacer(Modifier.height(SettingsDimens.GapSection))
        when {
            status == null && st.adminLoading -> HintText("读取服务端状态…")
            status == null -> {
                HintText(
                    st.adminError ?: "还没读到服务端状态",
                    tone = if (st.adminError != null) HintTone.Danger else HintTone.Secondary,
                )
                PiTextButton(text = "重试", onClick = { vm.loadAdminStatus() })
            }
            else -> AdminStatusCard(status, st)
        }
        if (st.adminError != null && status != null) {
            Spacer(Modifier.height(SettingsDimens.GapRow))
            HintText(st.adminError!!, tone = HintTone.Danger)
        }
        Spacer(Modifier.height(SettingsDimens.GapSection))
        // 「重载后恢复中断会话」：默认关（§2.4 保守语义：不自动 spawn、不重放任何消息）。
        ToggleRow(
            title = "重载后恢复中断会话",
            checked = status?.resumeAfterRestart ?: false,
            onCheckedChange = { vm.setResumeAfterRestart(it) },
            caption = "打开后重启会把中断的会话按 idle 重建（不重发消息、不跑工具）；关闭时只在上面提示。",
            enabled = status != null,
        )
        Spacer(Modifier.height(SettingsDimens.GapSection))
        // 主/次按钮同族同高（审计 P0-4）：并排各占一半，间距 8dp。
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SettingsDimens.GapRow)) {
            PrimaryButton(
                text = "重启服务端",
                onClick = { confirmRestart = true },
                enabled = status != null && st.adminProgress == null,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = "更新服务端",
                onClick = { vm.updateHub() },
                enabled = status?.canUpdate == true && st.adminProgress == null,
                modifier = Modifier.weight(1f),
            )
        }
        if (status != null && !status.canUpdate) {
            Spacer(Modifier.height(SettingsDimens.GapRow))
            // 原因 + 主机上真该执行的命令都由服务端给（git 检出部署不是 npm i -g），
            // 这里只做折行展示，不把命令写死在客户端。
            HintText("自更新未开启：" + (status.updateDisabledReason ?: "服务端未开启该开关"))
            status.updateHint?.takeIf { it.isNotBlank() }?.let { HintText(it, tone = HintTone.Body) }
        }
        if (st.adminProgress != null) {
            Spacer(Modifier.height(SettingsDimens.GapRow))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = LocalPiColors.current.primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(SettingsDimens.GapRow))
                HintText(st.adminProgress!!, modifier = Modifier.weight(1f), tone = HintTone.Body)
            }
        }
    }
    if (confirmRestart && status != null) {
        RestartConfirmDialog(
            status = status,
            onDismiss = { confirmRestart = false },
            onConfirm = {
                confirmRestart = false
                vm.restartHub()
            },
        )
    }
}

/** 运维状态卡：版本 / 运行时长 / 监听 / 模式 / 能力 + live 会话 + 中断会话提示。 */
@Composable
private fun AdminStatusCard(status: AdminStatus, st: UiState) {
    val c = LocalPiColors.current
    PiCard {
        AdminRow("版本", status.version?.let { "v$it" } ?: "未知")
        AdminRow("运行时长", formatUptime(status.startedAt, System.currentTimeMillis()) ?: "未知")
        AdminRow(
            "监听",
            st.reachListen?.let { listenLabel(it) }
                ?: "在「连接与地址 → 智能推荐」里查看",
        )
        AdminRow(
            "重启方式",
            if (status.mode == "systemd") "systemd（systemctl --user restart）" else "reexec（自己再起一份）",
        )
        // 点「更新服务端」到底会跑什么：npm 全局装 / git 检出拉取（服务端 env 决定），
        // 手机端看得见才能判断这台机器上点下去有没有意义。
        status.updateMethod?.takeIf { it.isNotBlank() }?.let { AdminRow("更新方式", it) }
        AdminRow("live 会话", "${status.liveSessions.size} 个")
        status.lastRestart?.let { last ->
            AdminRow(
                "上次重启",
                last.state + (last.startedAt?.let { " · $it" } ?: "") +
                    if (last.resume) "（恢复 ${last.resumed} / 跳过 ${last.skipped}）" else "（未恢复会话）",
            )
        }
        if (status.interrupted.isNotEmpty()) {
            HintText(
                "上次重启中断了 ${status.interrupted.size} 个会话" +
                    if (status.resumeAfterRestart) "（已按开关尝试恢复）" else "（未自动恢复，内容还在磁盘上）",
                tone = HintTone.Warn,
            )
            status.interrupted.take(5).forEach { s ->
                // 会话标题只占一行（审计 P0-2）：以前单条 7 行会把状态卡撑成一堵字墙、把按钮推出首屏。
                Text(
                    "· " + (s.title ?: s.sessionId.take(8)) + if (s.wasStreaming) "（当时正在生成）" else "",
                    fontSize = 12.sp,
                    color = c.secondary,
                    maxLines = 1,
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

/** 重启二次确认：列出 live 会话（§2.3 要求用户看见会被打断的是什么）+ 当前 resume 开关状态。 */
@Composable
private fun RestartConfirmDialog(status: AdminStatus, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重启服务端？", fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SettingsDimens.GapInner)) {
                HintText(
                    "手机连接会断 1–3 秒，重启后自动重连。当前方式：" +
                        if (status.mode == "systemd") "systemd" else "reexec",
                    tone = HintTone.Body,
                )
                if (status.liveSessions.isEmpty()) {
                    HintText("当前没有正在运行的会话。")
                } else {
                    HintText("会打断这些会话：", tone = HintTone.Warn)
                    status.liveSessions.take(6).forEach { s ->
                        HintText(
                            "· " + (s.title ?: s.id.take(8)) + if (s.streaming) "（正在生成）" else "",
                            tone = HintTone.Body,
                        )
                    }
                    if (status.liveSessions.size > 6) {
                        HintText("… 还有 ${status.liveSessions.size - 6} 个")
                    }
                }
                HintText(
                    if (status.resumeAfterRestart) "重载后会按开关尝试恢复（idle 重建，不重发消息）。"
                    else "当前不恢复中断会话（只在运维页提示）。",
                )
            }
        },
        confirmButton = { DangerTextButton("确认重启", onConfirm) },
        dismissButton = { PiTextButton("取消", onDismiss) },
    )
}

/* ------------------------- 6 关于与教程 ------------------------- */

@Composable
private fun AboutSettingsPage(vm: AppViewModel, st: UiState) {
    var notesOpen by rememberSaveable { mutableStateOf(false) }
    val hint = updateHomeHint(st.appInfo.result, st.appInfo.versionName, st.appInfo.error, st.appInfo.checking)
    SettingsPage(title = "关于与教程", onBack = { vm.closeSettingsSection() }) {
        // 本版更新内容（vX）：离线来自 assets/CHANGELOG.md（gradle copyChangelog 生成）。
        NavRow(
            title = "本版更新内容（v${st.appInfo.versionName}）",
            expanded = notesOpen,
            onClick = { notesOpen = !notesOpen },
        )
        if (notesOpen) {
            val notes = st.versionNotes
            if (notes == null) {
                HintText("没找到本版更新内容（assets/CHANGELOG.md 未生成）")
            } else {
                notes.title?.let { HintText(it, tone = HintTone.Body) }
                notes.items.forEach { item ->
                    HintText("· $item", modifier = Modifier.padding(start = SettingsDimens.ListIndent))
                }
            }
            Spacer(Modifier.height(SettingsDimens.GapRow))
        }
        if (!hint.isNullOrBlank()) {
            HintText(
                hint,
                tone = when {
                    hint.startsWith("发现新版本") -> HintTone.Primary
                    hint == "检查失败" || hint == "无法确认最新版本" -> HintTone.Warn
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
                HintText("新版本 v${notes.version} 的更新内容", tone = HintTone.Body)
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
    NavRow(title = "关于", trailingText = "v$versionName", onClick = onOpen)
}

/** 「使用教程 ›」入口：复用导航行的一份实现，不新造控件。 */
@Composable
internal fun TutorialEntryRow(onOpen: () -> Unit) {
    NavRow(title = "使用教程", trailingText = "配对 / 换网络", onClick = onOpen)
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
            PiTextButton(text = "取消", onClick = onCancel, secondary = true)
            Spacer(Modifier.width(SettingsDimens.GapRow))
            PiTextButton(text = "保存", onClick = onSave, enabled = canSave)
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
                    contentDescription = if (active) "当前生效地址" else "未选中",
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
                            "超时" -> HintTone.Danger
                            "测速中…" -> HintTone.Secondary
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
                        contentDescription = "编辑地址",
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
                        contentDescription = "删除地址",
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
            title = { Text("解除本机配对？", fontSize = 16.sp) },
            text = {
                Text(
                    "本机会忘掉设备令牌，下次要重新输 6 位码。电脑端的设备记录仍在（彻底作废用 pi-hub devices --revoke）。",
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                DangerTextButton("解除配对", onClick = {
                    confirmUnpair = false
                    repair = false
                    onUnpair()
                })
            },
            dismissButton = { PiTextButton("取消", onClick = { confirmUnpair = false }) },
        )
    }
    PiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(SettingsDimens.GapRow))
            Text("设备配对", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            Spacer(Modifier.weight(1f))
            Text(
                when (state) {
                    is PairingState.Paired -> "已配对"
                    is PairingState.Pairing -> "配对中…"
                    is PairingState.Error -> "配对失败"
                    PairingState.Idle -> "未配对"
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
                        "已配对 · ${deviceName.ifBlank { "本机" }} · ${deviceId.take(8)}",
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
                    PiTextButton(text = if (repair) "取消重新配对" else "重新配对", onClick = { repair = !repair })
                    Spacer(Modifier.weight(1f))
                    DangerTextButton("解除本机配对", onClick = { confirmUnpair = true })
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
        "在电脑上打开 pi-hub，屏幕/终端会显示一个 6 位配对码（5 分钟内有效、只能用一次），输在下面。",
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
        text = "配对",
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
        title = "本地缓存会话",
        checked = enabled,
        onCheckedChange = onSetEnabled,
        caption = "打开用过的会话先显示缓存内容，再后台拉最新；关掉会清空已缓存内容",
    )
    Spacer(Modifier.height(SettingsDimens.GapRow))
    SectionLabel("自动清理")
    ChipRow {
        // 0 = 不自动清理；其余是「超过 N 天没打开就清」
        listOf(0 to "不自动清理", 7 to "7 天未用", 30 to "30 天未用").forEach { (days, label) ->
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
                !enabled -> "缓存已关闭"
                stats.isEmpty -> "还没有缓存"
                stats.oldestAgeDays > 0 -> "已缓存 ${stats.sessions} 个会话 · ${formatBytes(stats.bytes)} · 最旧 ${stats.oldestAgeDays} 天"
                else -> "已缓存 ${stats.sessions} 个会话 · ${formatBytes(stats.bytes)}"
            },
            modifier = Modifier.weight(1f),
        )
        PiTextButton(
            text = "立即清理",
            onClick = { onClear() },
            enabled = !stats.isEmpty,
            secondary = stats.isEmpty,
        )
    }
}
