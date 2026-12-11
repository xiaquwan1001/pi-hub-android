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
                Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = c.onBackground)
            }
            Text("使用教程", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
        }
        Spacer(Modifier.height(8.dp))
        Text("从易到难：不同网络下怎么接、怎么配对", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            "当前服务器地址：" + serverAddress.ifBlank { "（还没填）" },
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
            "命令都在电脑上执行；更全的网页版：电脑上跑 pi-hub web --tutorial（含反代与换端口细节）。",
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
private val TUTORIAL_SCENARIOS = listOf(
    TutorialScenario(
        id = "lan",
        level = "简单",
        title = "同一 WiFi",
        whenToUse = "手机和电脑连同一个路由器",
        host = listOf(
            "pi-hub install --host 0.0.0.0 --port 6768   # 长期生效：写进 hub.env",
            "pi-hub restart",
            "hostname -I   # 查电脑的局域网 IP",
            "pi-hub token --pair   # 打印 6 位配对码",
        ),
        phone = "地址填 http://<电脑局域网 IP>:6768 —— 端口直接写在地址里（设置页没有单独的端口框）。",
        pairing = "设置页「设备与配对」输 6 位配对码，点「配对」。",
        security = "明文 HTTP，同网段可被嗅探；只在自己家的网络里这样用。",
        checks = listOf(
            "电脑上 curl http://<IP>:6768/v1/health 回 401 就是通的（没带令牌）。",
            "ss -ltnp | grep :6768 要看到 0.0.0.0:6768；看到 127.0.0.1 说明没重启。",
            "访客 WiFi / AP 隔离会让两台设备互相看不见。",
            "系统防火墙可能拦了入站 6768。",
        ),
        defaultOpen = true,
    ),
    TutorialScenario(
        id = "hotspot",
        level = "简单",
        title = "手机热点（没有共同 WiFi 时）",
        whenToUse = "没有共同 WiFi，用手机开热点给电脑",
        host = listOf(
            "pi-hub install --host 0.0.0.0 --port 6768",
            "pi-hub restart",
            "hostname -I   # 卡在手机网段的那条，通常是 192.168.x.x",
            "pi-hub token --pair",
        ),
        phone = "地址填 http://<电脑在热点网段的 IP>:6768（端口写在地址里）。",
        pairing = "输 6 位配对码；换网络后要重新填地址（令牌不用重配）。",
        security = "热点没有密码时同网段任何人可连，务必给热点设密码。",
        checks = listOf(
            "先用浏览器打开同一地址确认网页能出登录页。",
            "电脑的默认路由可能还走原来的网卡，导致手机连不上：确认地址用的是热点网段那条。",
        ),
    ),
    TutorialScenario(
        id = "tailscale",
        level = "中等",
        title = "Tailscale / 组网（外网也能连）",
        whenToUse = "不在同一网络，手机电脑都装了 Tailscale",
        host = listOf(
            "tailscale ip -4   # 形如 100.126.217.90",
            "pi-hub install --host 0.0.0.0 --port 6768",
            "pi-hub restart",
        ),
        phone = "地址填 http://100.x.y.z:6768（tailscale ip -4 的输出）。",
        pairing = "输 6 位配对码（电脑上 pi-hub token --pair 打印）。",
        security = "链路是 WireGuard 加密的，但 hub 自身仍是 HTTP：不要把这个端口映射到公网。",
        checks = listOf(
            "tailscale status 看两台设备是否都在线、同一个 tailnet。",
            "tailscale ping <手机名> 打不通是组网问题，不是 App 的问题。",
            "手机地址别填 127.0.0.1（那指手机自己）。",
        ),
    ),
    TutorialScenario(
        id = "tunnel",
        level = "中等",
        title = "USB 数据线（adb reverse）",
        whenToUse = "电脑只听回环、手机就在手边：一根线，一个端口都不用对外开",
        host = listOf(
            "pi-hub install --host 127.0.0.1 --port 6768",
            "pi-hub restart",
            "adb reverse tcp:6768 tcp:6768   # 手机 USB 连着时",
            "pi-hub token --pair",
        ),
        phone = "地址填 http://127.0.0.1:6768（走 USB 反向转发）。",
        pairing = "输 6 位配对码；USB 断开后转发失效，重新插上要再 adb reverse。",
        security = "不开任何监听端口，链路由 USB/SSH 保护；会话结束即失效。",
        checks = listOf(
            "adb devices 确认设备在线；多设备时命令要带 -s <serial>。",
            "adb reverse --list 看转发是否还在。",
            "App 报连接被拒：先在电脑上看 pi-hub status 是否真的在跑、端口是否对得上。",
        ),
    ),
    TutorialScenario(
        id = "proxy",
        level = "较难",
        title = "公网反代 / Tailscale Funnel（HTTPS）",
        whenToUse = "要在任何网络下用、或临时给别人用：必须走 https 域名",
        host = listOf(
            "pi-hub install --host 127.0.0.1 --port 6768",
            "# hub.env 里加：PI_HUB_TRUST_FORWARDED_FOR=1 与 PI_HUB_PROXY_CIDRS=127.0.0.1/32",
            "pi-hub restart",
            "tailscale serve --bg http://127.0.0.1:6768   # 只给 tailnet 内",
            "tailscale funnel --bg http://127.0.0.1:6768  # 给公网（会同时开 serve）",
            "pi-hub token --pair   # 必须在电脑本机执行",
        ),
        phone = "地址填 https://<机器名>.<tailnet>.ts.net/ 或自己的 https://<域名>/（端口就是 443，不写）。",
        pairing = "输 6 位配对码；浏览器用 pi-hub web 打印的一次性码登录。",
        security = "TLS 只在反代终止；公网暴露等于把 shell 挂出去，建议同时开 TOTP 与访问控制。",
        checks = listOf(
            "403 ip_not_allowed：来源不在 PI_HUB_ALLOW_CIDRS。",
            "403 local_only：你通过反代调了配对/一次性码管理接口，改到电脑本机执行。",
            "429 rate_limited 且所有人都被限：没开 PI_HUB_TRUST_FORWARDED_FOR。",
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
            Text("三步走", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            StepLine("1", "电脑上起服务：pi-hub start（长期配置用 pi-hub install --host … --port … 再 pi-hub restart）")
            StepLine("2", "电脑上生成 6 位码：pi-hub token --pair")
            StepLine("3", "手机设置页 →「连接与地址」添加服务器地址（端口写在地址里）→ 一键测速 → 保存连接；配对码在「设备与配对」里输")
            Text(
                if (paired) {
                    "本机已配对：换网络只需要改地址，设备令牌不用重新配。"
                } else {
                    "主令牌（设置页「访问令牌」）是回退路径：配对出问题时用它还能连回来。"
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
                    contentDescription = if (open) "收起" else "展开",
                    tint = c.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (open) {
                Spacer(Modifier.height(10.dp))
                FieldLabel("主机做什么")
                scenario.host.forEach { cmd ->
                    CommandRow(cmd)
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(4.dp))
                FieldLabel("手机填什么")
                BodyText(scenario.phone)
                Spacer(Modifier.height(8.dp))
                FieldLabel("怎么配对")
                BodyText(if (paired) scenario.pairing + "（本机已配对，换网络通常不用重配）" else scenario.pairing)
                Spacer(Modifier.height(8.dp))
                FieldLabel("安全提示")
                BodyText(scenario.security, emphasize = true)
                Spacer(Modifier.height(8.dp))
                FieldLabel("连不上怎么查")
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
            Text("令牌从哪来", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            TokenRow("6 位配对码（推荐）", "pi-hub token --pair", "5 分钟、一次性；手机自己生成令牌，服务端只存哈希")
            TokenRow("一次性登录码（浏览器）", "pi-hub web", "8 位、2 分钟、单次；只能在电脑本机生成")
            TokenRow("主令牌（回退 / curl）", "pi-hub token", "长期有效；配对出问题时用它，不会被锁在外面")
            Text(
                "吊销：电脑上 pi-hub token --devices --revoke <id|name>；丢手机就吊销那台，再重新配对。",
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
                Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                Icons.Outlined.ContentCopy,
                contentDescription = "复制命令",
                tint = c.secondary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
