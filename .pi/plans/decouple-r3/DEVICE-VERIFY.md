# DEVICE-VERIFY decouple-r3（安卓 v0.24.0 / versionCode 45）

> 设备：华为 **ELS-AN00 / MDX5T20730009849**（唯一真机，`dev-lease run` 按次租约，装包后租约随进程释放）
> 制品：GitHub Release `v0.24.0` 资产 `pi-hub-android-v0.24.0-release.apk`，**11 822 809 B**
> sha256 `11563a3502962561163bdb83960c3be9ac0cf2783a7ca8ac88da900ef42ae403`（下载后本地复算一致，前 20 位 `11563a3502962561163b`）
> 安装：`adb -s MDX5T20730009849 install -r`（与 0.23.0 同签名 ⇒ 覆盖安装保数据）→ `Success`
> 取证时间：2026-12-12 15:49–15:56 · 证据目录 `/tmp/pi-hub-ui-r3/`（截图）+ `dumps/`（uiautomator XML）

## 1 实装读数

| 项 | 读数 | 来源 |
|---|---|---|
| versionName / versionCode | **0.24.0 / 45** | `adb shell dumpsys package dev.pi.hub` |
| 覆盖安装 | `Performing Streamed Install` → `Success`（数据保留：抽屉里 4 个工作区、本会话消息在） | 安装输出 + `r3-05-home-after.png` |
| 更新提示 | 启动即弹「已更新到 v0.24.0 · 本版改了什么」= 新 CHANGELOG 生效 | `r3-01-home-0.24.0.png` + dump |
| 崩溃 | logcat 无 `FATAL EXCEPTION`；无 `pi-hub-sse` 报错 | `adb logcat -d` |

## 2 功能验证（uiautomator 逐屏读文本，XML 存 `dumps/`）

| # | 断言 | 证据（dump 关键文本） |
|---|---|---|
| D1 | 设置首页仍是**四类**（连接与配对 / 显示 / 数据与缓存 / 关于与教程），版本行 `Pi Hub v0.24.0 (code 45)` | `ui4.xml` |
| D2 | 连接与配对 = **主机列表**（当前主机 `192.168.42.97:6768`，`当前` + `已配对` 徽标） | `ui5.xml` |
| D3 | 点主机进**主机详情**（主机设置页：名称/地址/令牌/默认目录/服务器运维） | `r3-03`（截图在 15:50 后设备侧 `screencap` 返回 0 字节，见 §4）、`ui6/ui7.xml` |
| D4 | **默认工作目录仍是「每台主机」的入口**：`HostSettingsPage` 有 cwd 输入（占位 `/home/me/project`）、`保存目录` 按钮、文案「只改这台主机的档案，不动别的」，与「服务器运维」同页 | `ui7.xml`/`ui11.xml` |
| D5 | **首连页不再有「默认工作目录」**：全屏 dump 无该文案（设备已配置，进不到首连页；该项由 `check-ui.sh #61` 逐函数体断言 + 4 类阴性对照覆盖，见 LANE-A §3.4） | `ui9.xml` `has 默认工作目录: False` |
| D6 | 服务端运维并入主机详情且作用这台（版本 v0.31.2 / 运行 51 分钟 / 监听 0.0.0.0:6768 / live 会话 3 个 / systemd 重启方式） | `ui7.xml` |
| D7 | 首页正常（`π / 有什么可以帮您的？ / 抽屉 4 个工作区`），**无协议升级横幅**（服务端 `protocolVersion=1` = 本机版本 ⇒ 不误报） | `r3-05`、`ui9/ui10.xml` |
| D8 | 三端连接正常：抽屉拉到会话列表（含本会话消息），`服务器状态` 入口在 | `ui10.xml` |

## 3 与上批（host-settings-r1）的差异点

- 唯一用户可见变化：**首连页少了一个「默认工作目录」输入框**（路径只在主机详情里配，D4）。
- `prefs.cwd` 不再从首连页写（`rg 'prefs\.cwd\s*='` 零命中）；legacy 迁移读取保留，所以**已有机器的目录不变**（D4 里该主机 cwd 段仍显示其档案值，未被清空）。
- 协议消费是端内改动（帧名/版本号来自生成常量），用户不可见；D7 证明没有误报横幅。

## 4 诚实登记

- **截图缺 2 帧**：`r3-03-host-detail.png` / `r3-04-host-cwd.png` 为空（0 字节）。15:50 之后设备侧 `screencap`（含 `screencap -d 0` 与 `exec-out`）一律返回 0 字节，`/data/local/tmp` 落盘也是 0；`SurfaceFlinger` 仍报 Display 0 存在、uiautomator dump 正常。判断为设备显示子系统的一时问题，不是 App 崩溃（logcat 干净、UI 可点击、dump 正常）。该两条断言已用同屏 uiautomator XML（`ui6/ui7/ui11.xml`）取证，未重装/重启设备。
- 未做的真机项：gap 断档/弱网退避（本批未改连接层行为，回归由 `decouple-r2` 的真机取证 + 单测承担）；未发消息（避免占用模型额度），连接正确性由 D7/D8 的会话列表与无错误日志证明。
