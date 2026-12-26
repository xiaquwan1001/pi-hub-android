# r14-hardening · LANE-D（verifier，真机取证）

产物：`DEVICE-VERIFY.md`（同目录，含全部读数与未覆盖项）、截图 `/tmp/pi-hub-ui-r3/r14-0{2..5}-*.png`、
原始件 `/tmp/pi-hub-r14/{readings.txt,logcat-gap.txt,logcat-weaknet.txt,hub-temp.log,proxy-6796.log,gap-hub.mjs,proxy.mjs,ui/}`。

三项结论：

| 项 | 结论 | 关键读数 |
|---|---|---|
| D-3 换 signed release APK + 重配 | PASS | versionName **0.22.1** / versionCode **43** / 无 `DEBUGGABLE`；release 证书 SHA-256 `a40fefb9…cdee2`（CN=Xu Qianhui）≠ 装机前 debug `b5aa186e…136d0f`（CN=Android Debug）；配对后抽屉绿点 + 1433 会话 |
| D-1 gap 帧 | PASS | logcat `gap 已滑出回放窗口 since=6607 oldest=6808 latest=8807`；随后 `subscribe since= 8807`（游标归零、不回放）；gap 后 6 条消息各 1 次 |
| D-2 弱网/断连 | PASS | 失败间隔 2.05 / 4.06 / 8.06 / 10.05 s，第 5 次（10 s）成功；重连 `since=4405` 续传 4406/4407，无重复 |

约束遵守：未改本仓任何源码/版本号/check-ui；未 commit/push；临时 hub 与代理按 pid 关停（1610895 / 1635269）；
未碰生产 6768（`MainPID=1561211` 全程不变）与 `systemctl --user`；设备独占走 `dev-lease`（holder `pi-hub-suite:r14-d`）。

未覆盖（详见 `DEVICE-VERIFY.md` §4）：真实 pi live 会话上的 gap、`since > latestSeq` 分支、65 s 心跳判死路径、
`svc data disable` 真开关（设备走 USB RNDIS，切不断）、设置页像素截图（FLAG_SECURE，0 字节）。
包版本按 L0 指示用 **v0.22.1**（11 804 961 B，sha256 `d90e7287…4054`）替代任务书原定的 v0.22.0。
