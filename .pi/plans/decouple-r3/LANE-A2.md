# LANE-A2（decouple-r3）：安卓消费 `ProtocolGenerated` + 夹具单测

> 执行：worker（两次网关 502 断流后由 L0 接管）· 2026-12-12
> 边界：`app/src/main/java/dev/pi/hub/{Api.kt,ViewModel.kt,ProtocolGenerated.kt}`、`app/src/test/**`（含
> `app/src/test/resources/protocol-fixtures.json`）。未改 `Settings.kt`/`Ui.kt`（lane A 已收口）、未改 SSE 行为语义。

## 1 门读数

```
$ export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
$ bash .pi/plans/decouple-r3/gate.sh --lane a2
PASS a2:ProtocolGenerated.kt 存在
PASS a2:Api.kt 真引用 ProtocolGenerated（6 处）
PASS a2:夹具快照在
PASS a2:FixtureProtocolTest.kt 在
PASS a2:gen-protocol --check（三件产物与契约逐字节同步）
PASS a2:check-ui.sh（73 条，#61 含）
PASS a2:android gate --all（slots：单测 + assembleDebug）
PASS（lane=a2 FAIL=0 SKIP=0）
```

单测：**569 / 0 失败**（`app/build/test-results/testDebugUnitTest/*.xml` 汇总；新增 `FixtureProtocolTest` 3 条）。

## 2 交付

| 项 | 读数 |
|---|---|
| 帧类型名 | `Api.kt` 的 `SseStreamParser.endFrame()` 用 `ProtocolGenerated.GAP_FRAME` / `BOUNDARY_FRAME` 判别（契约改名从生成物红，不再靠客户端字面量） |
| 协议版本 | `HubApi.protocolVersion(health)` 读 `/v1/health.protocolVersion`（旧服务端缺字段 = 本机版本）；`ConnectData.protocolVersion`，连上后若「服务端 > 本机」给一条 WARN 横幅（升级 App 后再用新能力），不改连接流程 |
| 夹具消费 | `FixtureProtocolTest`（纯 JVM，自带最小递归下降 JSON 解析器，避开 android.jar 里 org.json 桩）：sse 34 条 `data.type ∈ EVENT_TYPES`、errors 94 条 `body.code ∈ ERROR_CODES`、connection 3 条（live→`Live`、gap 边界前也交付→`Gap`、`: ping` 注释帧不结算）；并断言快照 `protocolVersion == ProtocolGenerated.VERSION` |

## 3 过程中的坑（写进门/注释的）

1. Kotlin **块注释可嵌套**：KDoc 里写 `protocol/fixtures/**` 会开一个内层注释，导致 EOF「Unclosed comment」。
   已改成 `fixtures/`（并把这条写进提交说明需要的地方）。
2. `slots` / `JAVA_HOME` 在非交互 shell（`auto_bg`）里缺省 ⇒ 安卓门退 77（灰）。gate.sh 已把 `slots`
   解析改成 `command -v || $HOME/.pi/agent/bin/slots`；跑安卓 lane 必须显式 `export JAVA_HOME/ANDROID_HOME`。

## 4 遗留

- `ViewModel.kt` 的 40+ 事件 `when` 分支仍是字面量（PLAN 非目标；`check-protocol` 的 clients 对照已钉住）。
- 缺少「服务端协议版本更新」的真实样本（要起一个假健康响应）；当前逻辑由既有连接路径覆盖，未加 MockWebServer。
