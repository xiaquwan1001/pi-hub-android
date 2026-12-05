# 真机验收 · SSH 配对 + 设备签名（2026-12-05 14:33–14:36）

- 设备：华为 ELS-AN00（无锁屏密码，`KEYCODE_WAKEUP` + 上滑即唤醒）
- 客户端：commit `5190f08`，APK 17 598 709 B（14:29:44），`install -r` Success
- 服务端：commit `d9305a2` + 本机补丁（`revokeDevice` 支持 id 前缀），systemd 已重启

## 1 配对全链路（PASS）

| 步骤 | 命令/操作 | 结果 |
|---|---|---|
| 手机发起 | 设置 → 设备配对 → 开始配对 | 屏幕显示 `525437`，`剩余 4:56` |
| 主机查看 | `pi-hub pair` | `525437  ELS-AN00  android 12` |
| 无 SSH 批准（反证） | `env -u SSH_CONNECTION -u SSH_TTY node bin/pi-hub.mjs pair --approve ...` | exit=1，「必须在 SSH 会话或主机 TTY 里执行」 |
| SSH 会话批准 | `SSH_CONNECTION=... pi-hub pair --approve 525437` | 生成 `device id edb83cfe…`，token 只打印一次 |
| 手机自动完成 | 2 s 轮询 | 「已配对 / ELS-AN00 · edb83cfe / 配对于 2026-12-05 14:34（设备令牌 + 签名）」 |
| 设备列表 | `pi-hub devices` | active，`fp=227cf1f543b65c9e`，`lastSeen` 随请求更新 |

截图：`/tmp/pi-hub-ui-r3/r3-09-pairing-paired.png`

## 2 签名请求（PASS）

配对后打开会话、刷新列表、SSE 均正常（App 无 401、内容正常渲染）。
服务端侧用脚本独立验证同一协议：GET 空体 200、POST 带 body 200、改 body → `bad_signature`、重放 nonce → `replay`、ts 偏差 → `stale_timestamp`。
截图：`/tmp/pi-hub-ui-r3/r3-11-paired-signed-requests.png`

## 3 吊销（PASS）

```
pi-hub devices --revoke edb83cfe     # 前缀即可（修复后）；此前只能全 id
```
手机下一个请求 → 横幅 `⚠ device ELS-AN00 is revoked`，列表/历史不再加载。
截图：`/tmp/pi-hub-ui-r3/r3-10-pairing-revoked.png`

## 4 重新配对（PASS）

「解除本机配对」→ 重新配对 → 批准 `375656` → 新 `device id b1ecd507…`，
**fingerprint 仍是 `227cf1f543b65c9e`**（同一 Keystore 密钥，说明续配不换硬件身份）。
恢复后打开会话正常；旧记录保持 REVOKED。

## 5 未覆盖/限制

- 卸载重装会销毁 Keystore 密钥 → 必须重新配对（设计如此；本轮未卸载，避免清掉用户配置）。
- 并发多设备未测（协议按 deviceId 隔离，列表可见多条）。
- 主令牌（高级/回退）仍可无签名访问，属刻意保留。
