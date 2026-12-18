package dev.pi.hub

/*
 * 使用教程屏（新文件，包 dev.pi.hub，不引任何新依赖）。
 *
 * 定位：设置页/首次连接页的二级页（与 AboutScreen 同级），讲「不同网络下怎么接、手机填什么、
 * 怎么配对、连不上怎么查」。文案与 WIRING 里的接线一一对应；字符串真源见
 * .pi/plans/tutorial-r1/drafts/onboarding-copy.md。
 *
 * 只依赖仓里已有的东西（构建脚本 build.gradle.kts 的 compose BOM 2024.10.01）：
 *   - LocalPiColors / PiColors（Theme.kt）
 *   - LocalClipboardManager + AnnotatedString（Ui.kt 既有用法，:956 / :119-124）
 *   - Icons.Outlined.ArrowBack / ExpandLess / ExpandMore / ContentCopy（material-icons-extended，
 *     ArrowBack/ExpandLess/ExpandMore 已在 Ui.kt 用到；ContentCopy 在同一 icon 包里，
 *     **需编译核对一次**，见文末「未实测」）
 *   - rememberSaveable(inputs)（Ui.kt 已用无参形式；带 inputs 的重载在 compose-runtime-saveable 里，
 *     同一 BOM 提供，也需编译核对）
 *
 * 未实测：本 lane 不许写 pi-hub-android/，所以这份文件**没有编译过**。
 * 已知需要在接线后 `:app:assembleDebug` 核对的两处用 `// 编译核对` 标出；
 * 其余 API 都在 Ui.kt/Theme.kt 里有同样写法的现成用例。
 */

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 使用教程屏。
 *
 * @param serverAddress 当前设置的服务器地址（只为回显「你现在填的是哪个」，不做解析）
 * @param paired 本机是否已配对：已配对时换网络只需改地址，令牌不用重新配
 * @param onBack 返回设置页（二级页语义，不退出 App）
 */
@Composable
fun TutorialScreen(
    serverAddress: String,
    paired: Boolean,
    onBack: () -> Unit,
) {
    val c = LocalPiColors.current
    BackHandler(enabled = true) { onBack() }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = t("common.back"), tint = c.onBackground)
            }
            Text(t("settings.tutorial"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
        }
        Spacer(Modifier.height(8.dp))
        Text(t("tutorial.tagline"), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            t("tutorial.currentServer") + serverAddress.ifBlank { t("tutorial.notFilled") },
            fontSize = 12.sp,
            color = c.secondary,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.height(12.dp))

        QuickStartCard(paired)
        Spacer(Modifier.height(10.dp))

        TUTORIAL_SCENARIOS.forEach { scenario ->
            ScenarioCard(scenario, paired)
            Spacer(Modifier.height(8.dp))
        }

        TokenSourceCard()
        Spacer(Modifier.height(10.dp))
        Text(
            t("tutorial.moreOnline"),
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(32.dp))
    }
}

/* ------------------------------- 数据 ------------------------------- */

/** 一个网络场景。字段顺序即屏上顺序：适用 → 主机 → 手机 → 配对 → 安全 → 排查。 */
private data class TutorialScenario(
    val id: String,
    /** 难度标签（从易到难）：屏上直接标在标题前，新手不用读完五种就知道先试哪个。 */
    val level: String,
    val title: String,
    val whenToUse: String,
    val host: List<String>,
    val phone: String,
    val pairing: String,
    val security: String,
    val checks: List<String>,
    val defaultOpen: Boolean = false,
)

/**
 * 五种网络场景，**按从易到难排序**（与服务端 docs/FIRST-RUN.md、网页教程同一顺序口径）：
 * 同一 WiFi → 手机热点 → Tailscale → USB 数据线（adb reverse）→ 公网反代 / Funnel。
 * 与网页教程 web/tutorial.html 的 §1–§5 同一顺序（服务端 docs/FIRST-RUN.md 是这份顺序的详版）。
 * 文案短句，窄屏只换行不截断；对错都由 server 侧真实实现兜底。
 */
private val TUTORIAL_SCENARIOS: List<TutorialScenario> get() = listOf(
    TutorialScenario(
        id = "lan",
        level = Strings.t("tutorial.level.easy"),
        title = Strings.t("tutorial.lan.title"),
        whenToUse = Strings.t("tutorial.lan.when"),
        host = listOf(
            Strings.t("tutorial.lan.host.install"),
            "pi-hub restart",
            Strings.t("tutorial.lan.host.ip"),
            Strings.t("tutorial.lan.host.pair"),
        ),
        phone = Strings.t("tutorial.lan.phone"),
        pairing = Strings.t("tutorial.lan.pairing"),
        security = Strings.t("tutorial.lan.security"),
        checks = listOf(
            Strings.t("tutorial.lan.check.health"),
            Strings.t("tutorial.lan.check.listen"),
            Strings.t("tutorial.lan.check.isolation"),
            Strings.t("tutorial.lan.check.firewall"),
        ),
        defaultOpen = true,
    ),
    TutorialScenario(
        id = "hotspot",
        level = Strings.t("tutorial.level.easy"),
        title = Strings.t("tutorial.hotspot.title"),
        whenToUse = Strings.t("tutorial.hotspot.when"),
        host = listOf(
            "pi-hub install --host 0.0.0.0 --port 6768",
            "pi-hub restart",
            Strings.t("tutorial.hotspot.host.ip"),
            "pi-hub token --pair",
        ),
        phone = Strings.t("tutorial.hotspot.phone"),
        pairing = Strings.t("tutorial.hotspot.pairing"),
        security = Strings.t("tutorial.hotspot.security"),
        checks = listOf(
            Strings.t("tutorial.hotspot.check.browser"),
            Strings.t("tutorial.hotspot.check.route"),
        ),
    ),
    TutorialScenario(
        id = "tailscale",
        level = Strings.t("tutorial.level.medium"),
        title = Strings.t("tutorial.tailscale.title"),
        whenToUse = Strings.t("tutorial.tailscale.when"),
        host = listOf(
            Strings.t("tutorial.tailscale.host.ip"),
            "pi-hub install --host 0.0.0.0 --port 6768",
            "pi-hub restart",
        ),
        phone = Strings.t("tutorial.tailscale.phone"),
        pairing = Strings.t("tutorial.tailscale.pairing"),
        security = Strings.t("tutorial.tailscale.security"),
        checks = listOf(
            Strings.t("tutorial.tailscale.check.status"),
            Strings.t("tutorial.tailscale.check.ping"),
            Strings.t("tutorial.tailscale.check.loopback"),
        ),
    ),
    TutorialScenario(
        id = "tunnel",
        level = Strings.t("tutorial.level.medium"),
        title = Strings.t("tutorial.usb.title"),
        whenToUse = Strings.t("tutorial.usb.when"),
        host = listOf(
            "pi-hub install --host 127.0.0.1 --port 6768",
            "pi-hub restart",
            Strings.t("tutorial.usb.host.reverse"),
            "pi-hub token --pair",
        ),
        phone = Strings.t("tutorial.usb.phone"),
        pairing = Strings.t("tutorial.usb.pairing"),
        security = Strings.t("tutorial.usb.security"),
        checks = listOf(
            Strings.t("tutorial.usb.check.devices"),
            Strings.t("tutorial.usb.check.list"),
            Strings.t("tutorial.usb.check.refused"),
        ),
    ),
    TutorialScenario(
        id = "proxy",
        level = Strings.t("tutorial.level.hard"),
        title = Strings.t("tutorial.funnel.title"),
        whenToUse = Strings.t("tutorial.funnel.when"),
        host = listOf(
            "pi-hub install --host 127.0.0.1 --port 6768",
            Strings.t("tutorial.funnel.host.env"),
            "pi-hub restart",
            Strings.t("tutorial.funnel.host.serve"),
            Strings.t("tutorial.funnel.host.funnel"),
            Strings.t("tutorial.funnel.host.pair"),
        ),
        phone = Strings.t("tutorial.funnel.phone"),
        pairing = Strings.t("tutorial.funnel.pairing"),
        security = Strings.t("tutorial.funnel.security"),
        checks = listOf(
            Strings.t("tutorial.funnel.check.ip"),
            Strings.t("tutorial.funnel.check.local"),
            Strings.t("tutorial.funnel.check.rate"),
        ),
    ),
)

/* ------------------------------- 卡片 ------------------------------- */

@Composable
private fun QuickStartCard(paired: Boolean) {
    val c = LocalPiColors.current
    Surface(
        color = c.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("tutorial.quick.title"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            StepLine("1", t("tutorial.quick.step1"))
            StepLine("2", t("tutorial.quick.step2"))
            StepLine("3", t("tutorial.quick.step3"))
            Text(
                if (paired) {
                    t("tutorial.quick.pairedNote")
                } else {
                    t("tutorial.quick.unpairedNote")
                },
                fontSize = 12.sp,
                color = if (paired) c.success else c.secondary,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun StepLine(no: String, text: String) {
    val c = LocalPiColors.current
    Row(verticalAlignment = Alignment.Top) {
        Text(no, fontSize = 12.sp, color = c.primary, modifier = Modifier.width(16.dp))
        Text(text, fontSize = 13.sp, color = c.onBackground, lineHeight = 18.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ScenarioCard(scenario: TutorialScenario, paired: Boolean) {
    val c = LocalPiColors.current
    // 折叠状态写进 saveable state（旋转/切后台不丢）；默认只展开第一个场景。
    // 编译核对：rememberSaveable(inputs) 的带参重载来自 compose-runtime-saveable（Ui.kt 用的是无参形式）。
    var open by rememberSaveable(scenario.id) { mutableStateOf(scenario.defaultOpen) }

    Surface(
        color = c.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        scenario.level + " · " + scenario.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.onBackground,
                    )
                    Text(scenario.whenToUse, fontSize = 12.sp, color = c.secondary, lineHeight = 16.sp)
                }
                Icon(
                    if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (open) t("subagent.collapse") else t("subagent.expand"),
                    tint = c.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (open) {
                Spacer(Modifier.height(10.dp))
                FieldLabel(t("tutorial.field.host"))
                scenario.host.forEach { cmd ->
                    CommandRow(cmd)
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(4.dp))
                FieldLabel(t("tutorial.field.phone"))
                BodyText(scenario.phone)
                Spacer(Modifier.height(8.dp))
                FieldLabel(t("tutorial.field.pairing"))
                BodyText(if (paired) scenario.pairing + t("tutorial.field.pairedSuffix") else scenario.pairing)
                Spacer(Modifier.height(8.dp))
                FieldLabel(t("tutorial.field.security"))
                BodyText(scenario.security, emphasize = true)
                Spacer(Modifier.height(8.dp))
                FieldLabel(t("tutorial.field.checks"))
                scenario.checks.forEach { line -> BulletLine(line) }
            }
        }
    }
}

@Composable
private fun TokenSourceCard() {
    val c = LocalPiColors.current
    Surface(
        color = c.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("tutorial.token.title"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            TokenRow(t("tutorial.token.pairCode.title"), "pi-hub token --pair", t("tutorial.token.pairCode.note"))
            TokenRow(t("tutorial.token.oneTime.title"), "pi-hub web", t("tutorial.token.oneTime.note"))
            TokenRow(t("tutorial.token.main.title"), "pi-hub token", t("tutorial.token.main.note"))
            Text(
                t("tutorial.token.revoke"),
                fontSize = 12.sp,
                color = c.secondary,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun TokenRow(title: String, command: String, note: String) {
    val c = LocalPiColors.current
    Column(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 13.sp, color = c.onBackground)
        Spacer(Modifier.height(4.dp))
        CommandRow(command)
        Spacer(Modifier.height(3.dp))
        Text(note, fontSize = 11.sp, color = c.secondary, lineHeight = 16.sp)
    }
}

/* ------------------------------- 原子件 ------------------------------- */

@Composable
private fun FieldLabel(text: String) {
    val c = LocalPiColors.current
    Text(text, fontSize = 12.sp, color = c.secondary, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun BodyText(text: String, emphasize: Boolean = false) {
    val c = LocalPiColors.current
    Text(
        text,
        fontSize = 13.sp,
        color = if (emphasize) c.warn else c.onBackground,
        lineHeight = 18.sp,
    )
}

@Composable
private fun BulletLine(text: String) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), verticalAlignment = Alignment.Top) {
        Text("·", fontSize = 13.sp, color = c.secondary, modifier = Modifier.width(10.dp))
        Text(text, fontSize = 12.sp, color = c.secondary, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

/** 一条可复制的命令：等宽 + 右侧复制按钮（点了 Toast 确认）。 */
@Composable
private fun CommandRow(text: String) {
    val c = LocalPiColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(c.codeBg)
            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = c.onBackground,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = {
                clipboard.setText(AnnotatedString(text))
                Toast.makeText(context, Strings.t("common.copied"), Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                Icons.Outlined.ContentCopy,
                contentDescription = t("tutorial.copyCommand"),
                tint = c.secondary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
