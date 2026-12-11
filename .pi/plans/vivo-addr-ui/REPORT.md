# REPORT：vivo 真机「连接与地址」排版 + 公网直连核查（2026-12-11）

> 设备：vivo `V2454A` / `10AF5J0FHQ0039G`（Android 17 / SDK 37），租约 `dev-lease take pi-hub-android:vivo-settings-layout`（2h，已按用户要求提前结束）。
> 机型读数：`wm size 1440x3168`、`wm density` 物理 640 **override 768**（⇒ 内容宽 **300dp**）、
> `settings get system font_scale` = **1.25**（系统字号放大）、网络 **纯 4G**（`wifi_on=0`，
> `rmnet_data2 = 100.226.8.223/26 + 240e:45b:4a5:fc39:…/64`）。
> 结论先行：**在同一台机器上同时命中「窄屏 300dp + 1.25 倍字号」**，这是之前所有排版取证（华为 362dp / 字号 1.0）
> 都没覆盖的组合，所以「乱」不是偶发。

## 1 实测到的五个问题（全部可指回读数）

| # | 现象 | 读数 / 锚点 | 处置 |
|---|---|---|---|
| V1 | 整页 `screencap` 被系统当隐私内容，`exec-out screencap` 拿不到画面 | `Settings.kt` 的 `SecureWindow(enabled = section == ADDRESS \|\| section == PAIRING)`；审计 §4.1-5 「保留」 | **改**：`连接与地址` 不再 `FLAG_SECURE`（地址是「往哪连」不是凭据；只有含 token/deviceId 的「设备与配对」保留）→ 截图恢复可用，`vivo-02/04/05/06` 就是改后像素 |
| V2 | 地址长 URL 被省略号吃掉尾巴 | 改前 uiautomator：地址文本 `[211,726][698,1020]` ⇒ **宽 487px = 101dp**（行内 2×48dp 按钮 + 延迟徽标 + 状态点吃掉 260dp 里的 159dp） | 改后：地址占整行 `maxLines=3`，文本宽 `925px = 193dp`；IPv6 字面量三行完整（`vivo-04`） |
| V3 | 「端口」单独一栏，大半是空的 | 改前 `端口` label `[96,2511][288,2658]` + `EditText 110dp` + 说明整行 | **删**：端口写进地址（`192.168.1.5:6768`），地址输入框下只留一句「不带端口的 http 地址会用 :6768（也可在地址里直接写 :端口）」；首连页同口径 |
| V4 | 同页次按钮一左一右（「添加」靠右、其余靠左） | 改前「添加」按钮 `[1066,2177][1344,2407]`（`Arrangement.End`） | **改**：`添加` 回到 20dp 左边缘，与「一键测速」同一条线 |
| V5 | 「全部测速」体感只测了一个 | 代码路径实测是**全表并发**（`probeAddresses(urls)` → `urls.map{async{GET /v1/health}}`），但界面上只有按钮字变「测速中…」，且三个不可达地址都显示「超时」，看不出测了几个 | **改**：测速中每行显示「测速中…」；测完加汇总「已测 N 个地址：X 个可达（最快 M ms），Y 个不可达」 |

## 2 真机验证数字（改后）

一键测速（手机 4G，3 个地址并发；`adb reverse tcp:16770` 只用于 127.0.0.1 那条）：

| 地址 | 徽标 | 说明 |
|---|---|---|
| `http://127.0.0.1:16770` | **9–10 ms** | USB 反向转发 |
| `http://[2001:da8:d800:5098:abf:b8ff:fe8a:c793]:16770` | **106 / 166 ms** | **公网 IPv6 直连（移动网络，无 VPN）** |
| `http://114.214.195.61:6768` | **超时** | 校园网公网 IPv4 入站被封，见 §3 |
| 汇总行 | `已测 3 个地址：2 个可达（最快 6–10 ms），1 个不可达` | 与行数一致 |

排版复验：`vivo-04-address-top.png`（1440×3168）、`vivo-05-address-probed.png`（测速/汇总/开关/保存连接）、
`vivo-06-density640.png`（`wm density 640` ⇒ 360dp + 1.25 字号，**回归检查**，验完已 `wm density 768` 还原）。
改前语义图（非截屏）见审计 `SETTINGS-AUDIT.md` 的 `set-02-address-layout-map.png` 系列。

## 3 公网直达：vivo 上到底通不通（服务端侧结论）

| 路径 | 读数（手机 4G 发起） | 结论 |
|---|---|---|
| **公网 IPv6** | `ping6` 0% 丢包 42–66 ms；临时 hub `PI_HUB_HOST=:: PI_HUB_PORT=16770 PI_HUB_ALLOW_CIDRS='127.0.0.0/8,::1/128,240e::/20,2001:da8::/32'`：无令牌 `401`（0.094 s）、带令牌 `200` 返回真实会话、默认白名单实例 `403 ip_not_allowed` | **通**（需要 hub 双栈监听 + 白名单放行运营商前缀） |
| **公网 IPv4** | `ping 114.214.195.61` **100% 丢包**；`:6768` 与临时 `:18090`（`python3 -m http.server` 绑 0.0.0.0）**都 6 s 超时** | **网络层不可达**：校园网 IPv4 无公网入站（NAT/防火墙），与本 App/hub 无关；`pi-hub` 侧本次补了 `v4public` 候选（文案明写「有公网 v4 ≠ 入站可达」） |
| 白名单踩坑 | `PI_HUB_ALLOW_CIDRS='240e::/20,2001:da8::/32'` 时手机 USB 配对回 `peer not allowed ::ffff:127.0.0.1` | 已修：`allowCidrsCoverLoopback()` + 启动告警；文档/`/v1/reach` 提示示例补 `127.0.0.0/8,::1/128` |
| 前缀漂移 | 2026-12-10 记录 `2001:da8:d800:4684:…`，今天实测 `2001:da8:d800:5098:…` | RA 前缀已变（E3 待观察项被证实），长期要用 DDNS 或固定后缀 |

## 4 未做 / 交付边界

- 用户 12:4x 取走 vivo ⇒ **「保存连接 / 配对 / 智能推荐展开」未在新构建上复验**；已验的是排版、一键测速、汇总行、截图放行（构建 `versionCode 36` 之前一版）。
- 真机装的是 debug 包（release 签名包覆盖安装需先卸载，见 TODO H1），本轮因此丢失了设备原配对（已用临时实例重新配对）。
- 设备收尾：`adb reverse --remove`、输入法还原 `com.sohu.inputmethod.sogou/.SogouIME`、`wm density 768`、
  临时 hub 实例（16770/16771）按自己记录的 pid 停止，`dev-lease release`。

## 5 证据路径

`/tmp/pi-hub-ui-vivo/`：`vivo-02-address-top-after.png`（改前同版排版）、`vivo-04-address-top.png`、
`vivo-05-address-probed.png`、`vivo-06-density640.png`、`vivo-07-reach-suggestions.png`，以及 `d3/d5/e2/h*/k*/n*.xml`（uiautomator 原始 bounds）。
