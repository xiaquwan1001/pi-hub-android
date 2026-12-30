# A4 批次4 分账对照（旧 app → C legacy-compat → WebView）

> 由 `pi-hub-android/scripts/compat-account.mjs` 只读生成；真源：`pi-hub-server/packages/protocol/endpoints.json`。
> 旧 `app/Api.kt` 与 C `legacy-compat/Api.kt` 逐字节一致：**否**（旧文件：`app/src/main/java/dev/pi/hub/Api.kt`，C 文件：`legacy-compat/src/main/java/dev/pi/hub/Api.kt`）。

- 契约端点 95 条；Web 消费 57 条；C/旧 Api 消费 63 条；仅 Web 8 条；仅旧/C 14 条。
- 参数键 = 源码附近 `.put/opt/add` 键 ∪ 契约 `request.fields` 名；事件/错误分支 = `ViewModel.kt` 中 `ProtocolConst.*` 分支出现位置（旧/C 同源同字节）。

## 逐端点 ID

| ID | 方法/路径 | clients | 旧 app 调用 | C 调用 | 参数键 | WebView 实际入口（web） |
|---|---|---|---|---|---|---|
| `health` | GET `/v1/health` | web,android,cli | Api.kt:802 `probeAddresses`; Api.kt:957 `health` | Api.kt:802 `probeAddresses`; Api.kt:957 `health` | — | model-update.js:95 `items`; net.js:165 `checkProtocolNegotiation`; net.js:159 `api`; ops-panel.js:197 `loadOpsPanel`; panels.js:198 `renderServerInfo`; panels.js:189 `renderSettings`; panels.js:579 `openSettings`; protocol-client.js:13 `?` |
| `web-login` | POST `/v1/web/login` | web | — | — | — | net.js:704 `login` |
| `web-session` | GET `/v1/web/session` | web | — | — | — | app.js:299 `boot` |
| `web-csrf` | GET `/v1/web/csrf` | web | — | — | — | net.js:607 `loadCsrf` |
| `web-logout` | POST `/v1/web/logout` | web | — | — | — | app.js:257 `logout` |
| `web-sessions-list` | GET `/v1/web/sessions` | cli | — | — | — | — |
| `web-sessions-revoke` | DELETE `/v1/web/sessions/:id` | cli | — | — | — | — |
| `web-otp-create` | POST `/v1/web/otp` | cli | — | — | — | — |
| `web-otp-redeem` | POST `/v1/web/otp/redeem` | web | — | — | — | net.js:688 `redeemCode` |
| `pair-code` | POST `/v1/pair/code` | cli | — | — | — | — |
| `pair-claim` | POST `/v1/pair/claim` | android | Api.kt:1224 `claimPair` | Api.kt:1224 `claimPair` | code, name, platform, token, deviceId, deviceName, tlsFingerprint | — |
| `pair-request` | POST `/v1/pair/request` | admin | — | — | — | — |
| `pair-status` | GET `/v1/pair/status` | cli | — | — | — | — |
| `pair-pending` | GET `/v1/pair/pending` | cli | — | — | — | — |
| `pair-approve` | POST `/v1/pair/approve` | cli | — | — | — | — |
| `pair-deny` | POST `/v1/pair/deny` | cli | — | — | — | — |
| `devices-list` | GET `/v1/devices` | android,cli | Api.kt:1237 `devices` | Api.kt:1237 `devices` | devices, id, name, platform, createdAt, lastSeenAt, revoked, fingerprintShort | — |
| `devices-revoke` | DELETE `/v1/devices/:id` | android,cli | Api.kt:1256 `revokeDevice` | Api.kt:1256 `revokeDevice` | — | — |
| `settings-get` | GET `/v1/settings` | web,android | Api.kt:1326 `settingsGet` | Api.kt:1326 `settingsGet` | — | ops-panel.js:198 `loadOpsPanel`; panels.js:398 `refreshLiveSettings`; panels.js:221 `renderServerInfo`; panels.js:224 `renderServerInfo`; panels.js:282 `liveRowName` |
| `settings-set` | POST `/v1/settings` | web,android | Api.kt:1334 `settingsSet` | Api.kt:1334 `settingsSet` | maxLive | panels.js:747 `bindPanels`; panels.js:221 `renderServerInfo`; panels.js:224 `renderServerInfo`; panels.js:282 `liveRowName` |
| `reach` | GET `/v1/reach` | web,android | Api.kt:1013 `reach` | Api.kt:1013 `reach` | candidates, url, mode, label, usable, hint, reason, requires, action, source, listen, port, host, listeningLoopbackOnly, nextStep, firstRun, loopbackOnly, wildcard | model-firstrun.js:19 `firstRunGuide`; model-update.js:131 `formatUptime`; panels.js:661 `maybeShowFirstRun`; panels.js:657 `toggleConnDetail`; panels.js:695 `maybeShowFirstRun` |
| `update-check` | GET `/v1/update` | web,android,cli | Api.kt:987 `update`; Api.kt:988 `update` | Api.kt:987 `update`; Api.kt:988 `update` | current, latest, url, currentNotes, newer, notes, checkedAt, source, error, server, android | i18n.en.js:166 `?`; i18n.zh-CN.js:167 `?`; model-update.js:60 `shouldAutoCheckUpdate`; model-update.js:73 `updateNoticeText`; model-update.js:95 `items`; panels.js:198 `renderServerInfo`; panels.js:595 `checkUpdate`; panels.js:629 `checkUpdateNotice`; panels.js:189 `renderSettings`; panels.js:207 `renderServerInfo`; panels.js:579 `openSettings`; panels.js:610 `checkUpdate` |
| `models` | GET `/v1/models` | web,android | Api.kt:1260 `models` | Api.kt:1260 `models` | models, cost, input, output, cacheRead, cacheWrite, provider, id, name, contextWindow, reasoning | model-select.js:73 `pickSessionModel`; session-model-meta.js:212 `loadModels`; session-model-meta.js:208 `selectSessionModel` |
| `extensions` | GET `/v1/extensions` | web,android | Api.kt:2144 `extensions` | Api.kt:2144 `extensions` | — | model-plugins.js:1 `?`; model-plugins.js:60 `len`; plugin-admin.js:36 `fetchPluginsInfo` |
| `plugins` | GET `/v1/plugins` | web,android | Api.kt:2170 `plugins` | Api.kt:2170 `plugins` | clientIntegrationPoints, id, name, source, hub | i18n.en.js:244 `?`; i18n.zh-CN.js:245 `?`; model-plugins.js:1 `?`; model-plugins.js:14 `?`; model-plugins.js:60 `len`; plugin-admin.js:31 `fetchPluginsInfo` |
| `plugins-search` | GET `/v1/plugins/search` | web,android | Api.kt:2204 `pluginSearch` | Api.kt:2204 `pluginSearch` | results, source, name, kind, version, description, q | — |
| `plugins-install` | POST `/v1/plugins/install` | web,android | Api.kt:2224 `pluginInstall` | Api.kt:2224 `pluginInstall` | source | — |
| `plugins-remove` | POST `/v1/plugins/remove` | web,android | Api.kt:2228 `pluginRemove` | Api.kt:2228 `pluginRemove` | source | — |
| `sessions-list` | GET `/v1/sessions` | web,android,cli | Api.kt:1395 `liveSessions`; Api.kt:1488 `sessions`; Api.kt:1489 `sessions` | Api.kt:1395 `liveSessions`; Api.kt:1488 `sessions`; Api.kt:1489 `sessions` | sessions | actions.js:108 `forkSession`; actions.js:401 `setCreateBusy`; app.js:163 `handleEvent`; composer.js:39 `?`; drawer-order.js:97 `orderWorkspaceGroupsForDisplay`; drawer-search.js:89 `workspaceNameOf`; drawer-search.js:134 `nextSearchBackfill`; drawer.js:138 `activeWorkspacePath`; model-select.js:17 `modelIdPart`; model-status.js:76 `rowIsActive`; model-status.js:411 `commitRecentActivity`; model-view.js:218 `olderSessionsQuery`; model-view.js:185 `groupCollapsedText`; model-view.js:191 `groupCollapsedText`; model-view.js:258 `mergeSessionPages`; model.js:430 `rest`; panels.js:312 `fillLiveMenu`; sessions.js:133 `refreshLiveSnapshot`; sessions.js:225 `loadSessions`; sessions.js:127 `applyLocalLiveStatus`; state.js:120 `$`; state.js:123 `$`; state.js:164 `$`; state.js:235 `$` |
| `sessions-search` | GET `/v1/sessions/search` | web | — | — | q, limit, cursor, scope, cwd | drawer-search.js:85 `workspaceNameOf`; search-advanced.js:204 `runSearch`; search-advanced.js:1 `?`; search-hits.js:117 `clampSearchLimit`; search-hits.js:1 `?` |
| `sessions-create` | POST `/v1/sessions` | web,android,cli | Api.kt:1670 `createSession` | Api.kt:1670 `createSession` | cwd, model, clientRequestId, session, id, name, thinkingLevel, boot, extensions | actions.js:108 `forkSession`; actions.js:401 `setCreateBusy`; app.js:163 `handleEvent`; composer.js:320 `run`; composer.js:39 `?`; drawer-order.js:97 `orderWorkspaceGroupsForDisplay`; drawer-search.js:89 `workspaceNameOf`; drawer-search.js:134 `nextSearchBackfill`; drawer.js:138 `activeWorkspacePath`; model-select.js:17 `modelIdPart`; model-status.js:76 `rowIsActive`; model-status.js:411 `commitRecentActivity`; model-view.js:185 `groupCollapsedText`; model-view.js:191 `groupCollapsedText`; model-view.js:258 `mergeSessionPages`; model.js:430 `rest`; sessions.js:127 `applyLocalLiveStatus`; state.js:120 `$`; state.js:123 `$`; state.js:164 `$`; state.js:235 `$` |
| `workspaces` | GET `/v1/workspaces` | web,android | Api.kt:1409 `workspaces` | Api.kt:1409 `workspaces` | workspaces, path, name, sessions, live, lastUsedAt, inactive, exists | actions.js:543 `deleteSession`; drawer-order.js:95 `orderWorkspaceGroupsForDisplay`; drawer-order.js:98 `orderWorkspaceGroupsForDisplay`; drawer.js:377 `inGroupTab`; drawer.js:405 `splitByInactive`; model-status.js:555 `filterWorkspaceIndexPaths`; model-view.js:297 `setGroupPage`; sessions.js:224 `loadSessions`; state.js:200 `$`; workspace-groups.js:53 `normalizeWorkspaceGroups`; workspaces.js:27 `workspacePreviewLimit`; workspaces.js:89 `add`; workspaces.js:166 `workspaceIsDormant`; workspaces.js:180 `list`; workspaces.js:373 `serializeWorkspaceOrder`; workspaces.js:513 `applyFrozenWorkspaceOrder`; workspaces.js:533 `inactiveMenuLabel`; workspaces.js:549 `workspaceIsInactive`; workspaces.js:552 `workspaceIsInactive`; workspaces.js:639 `add`; workspaces.js:674 `mergeWorkspaceList` |
| `workspaces-inactive` | POST `/v1/workspaces/inactive` | web,android,cli | Api.kt:1444 `setWorkspaceInactive` | Api.kt:1444 `setWorkspaceInactive` | path, inactive, ok, stopped, failed | sessions.js:297 `postWorkspaceInactive`; sessions.js:291 `loadSessions` |
| `ops-boot-list-get` | GET `/v1/ops/boot-list` | web | — | — | — | — |
| `ops-boot-list-put` | PUT `/v1/ops/boot-list` | web | — | — | listContent, aliasesContent, validateOnly | — |
| `workspaces-boot-inbox-get` | GET `/v1/workspaces/boot-inbox` | web | — | — | cwd | — |
| `workspaces-boot-inbox-put` | PUT `/v1/workspaces/boot-inbox` | web | — | — | cwd, content | — |
| `pi-model-config-get` | GET `/v1/pi/model-config` | web,android | Api.kt:1369 `piModelConfig` | Api.kt:1369 `piModelConfig` | — | pi-config-panel.js:217 `loadPiConfigPanel` |
| `pi-model-config-gateway-put` | PUT `/v1/pi/model-config/gateway` | web,android | Api.kt:1376 `piGatewayPut` | Api.kt:1376 `piGatewayPut` | rev, provider, baseUrl, apiKey, clearKey, api, models, id | model-pi-config.js:120 `validateGatewayUrl`; pi-config-panel.js:306 `savePiConfig` |
| `usage` | GET `/v1/usage` | admin | — | — | since, cwd | — |
| `session-inactive` | POST `/v1/sessions/:id/inactive` | web,android,cli | Api.kt:1380 `sessionInactive` | Api.kt:1380 `sessionInactive` | inactive, ok, id, stopped | panels.js:282 `liveRowName`; sessions.js:307 `postSessionInactive`; sessions.js:301 `postWorkspaceInactive` |
| `subagents` | GET `/v1/subagents` | web,android | Api.kt:1785 `subagents` | Api.kt:1785 `subagents` | agents, caps, session, limit | model-subagent.js:10 `?`; model-subagent.js:159 `steerResultText`; model.js:602 `notifyTagOf`; panels.js:460 `refreshSubagents`; panels.js:564 `toggleAgentPanel`; panels.js:411 `refreshLiveSettings`; panels.js:417 `refreshLiveSettings`; panels.js:420 `refreshLiveSettings`; panels.js:453 `clearAgentBadge`; panels.js:481 `renderAgentPanelEmpty`; subagent.js:340 `refreshRoster`; subagent.js:47 `?`; subagent.js:104 `subagentCopyAllText`; subagent.js:327 `schedulePoll`; subagent.js:629 `switchChildSession` |
| `subagent-steer` | POST `/v1/subagents/:runId/steer` | web,android | Api.kt:1793 `subagents` (literal) | Api.kt:1793 `subagents` (literal) | agents, caps, session, text, childId | i18n.en.js:269 `?`; i18n.zh-CN.js:270 `?`; model-subagent.js:54 `steerPlan`; model-subagent.js:10 `?`; subagent.js:10 `?`; subagent.js:449 `showSteerResult` |
| `handoff-capability` | GET `/v1/handoff` | admin | — | — | — | — |
| `handoff` | POST `/v1/handoff` | admin | — | — | — | — |
| `commands` | GET `/v1/commands` | web,android | Api.kt:1933 `commands` | Api.kt:1933 `commands` | commands, name, aliases, subcommands, value, description, source, supported, hint, usage | composer.js:620 `loadCommands`; composer.js:592 `stop`; model-update.js:174 `slashNameMatches`; model-update.js:226 `slashCandidates` |
| `upload` | POST `/v1/upload` | web,android | Api.kt:1709 `upload` | Api.kt:1709 `upload` | path | composer.js:254 `uploadDocFile`; inline-edit.js:344 `schedulePersist` |
| `thinking-defaults` | GET `/v1/thinking` | web,android | Api.kt:1289 `thinking` | Api.kt:1289 `thinking` | levels, level, model | model-select.js:73 `pickSessionModel`; session-apply.js:96 `loadThinking`; session-model-meta.js:213 `loadModels`; session-model-meta.js:65 `refreshModelDefaultOption`; session-model-meta.js:208 `selectSessionModel`; state.js:179 `$`; state.js:181 `$` |
| `thinking-defaults-set` | POST `/v1/settings/session-defaults` | web | — | — | defaultModel, defaultThinkingLevel | session-defaults.js:77 `save` |
| `files` | GET `/v1/files` | web,android | Api.kt:2000 `downloadTo`; Api.kt:2061 `readFileBytes` | Api.kt:2000 `downloadTo`; Api.kt:2061 `readFileBytes` | path, session, download | actions.js:269 `fetchExport`; attachments.js:125 `fileUrl`; attachments.js:123 `formatFileSize`; attachments.js:432 `closeImageViewer`; composer.js:518 `applyNativeResult`; composer.js:517 `applyNativeResult`; markdown.js:128 `fileChipsHtml`; markdown.js:117 `alignClass`; message-bind.js:100 `prefixOf` |
| `files-head` | HEAD `/v1/files` | web,android | Api.kt:1986 `exportSession` (literal); Api.kt:2057 `copyToFile` (literal) | Api.kt:1986 `exportSession` (literal); Api.kt:2057 `copyToFile` (literal) | path, size | attachments.js:123 `formatFileSize`; attachments.js:432 `closeImageViewer`; composer.js:517 `applyNativeResult`; markdown.js:117 `alignClass`; message-bind.js:100 `prefixOf` |
| `files-list` | GET `/v1/files/list` | android | Api.kt:2096 `listFiles` | Api.kt:2096 `listFiles` | entries, name, rel, isDir, size, mtime, root, dir, parent, truncated | — |
| `workspace` | GET `/v1/workspace` | web,android | Api.kt:1314 `checkWorkspace`; Api.kt:1460 `listWorkspace` | Api.kt:1314 `checkWorkspace`; Api.kt:1460 `listWorkspace` | path, list | actions.js:408 `prepareNewSession`; cwd-picker.js:7 `?`; dir-browser.js:68 `listHostDir`; dir-browser.js:2 `?`; dir-browser.js:65 `ensureHome`; group-add-dialog.js:35 `validateWorkspaceDirs`; group-dialog.js:4 `?`; group-dialog.js:49 `?`; workspace-groups.js:159 `nextGroupId` |
| `doctor` | POST `/v1/doctor` | admin | — | — | — | — |
| `session-detail` | GET `/v1/sessions/:id` | web,android | Api.kt:1775 `sessionDetail` | Api.kt:1775 `sessionDetail` | — | drawer-search.js:85 `workspaceNameOf`; messages.js:326 `createBlockEl`; model-blocks.js:476 `historyToItems`; model-delete.js:4 `?`; model-delete.js:9 `?`; model.js:513 `handoffToastVisible`; search-advanced.js:1 `?`; search-hits.js:1 `?`; search-hits.js:117 `clampSearchLimit`; session-delete.js:3 `?`; sessions.js:580 `openSession`; sessions.js:578 `openSession`; subagent.js:2 `?` |
| `session-delete` | DELETE `/v1/sessions/:id` | web,android | Api.kt:2128 `delete` | Api.kt:2128 `delete` | — | actions.js:525 `deleteSession`; dialogs.js:448 `deleteWorkspace`; drawer-search.js:85 `workspaceNameOf`; messages.js:326 `createBlockEl`; model-blocks.js:476 `historyToItems`; model-delete.js:4 `?`; model-delete.js:9 `?`; model.js:513 `handoffToastVisible`; search-advanced.js:1 `?`; search-hits.js:1 `?`; search-hits.js:117 `clampSearchLimit`; selection.js:115 `deleteSelectedSessions`; session-delete.js:3 `?`; sessions.js:578 `openSession`; subagent.js:2 `?` |
| `session-history` | GET `/v1/sessions/:id/history` | web,android | Api.kt:1543 `historyPage`; Api.kt:1569 `historyAround` | Api.kt:1543 `historyPage`; Api.kt:1569 `historyAround` | messages, hasMore, total, nextBefore, limit, before, around | model-blocks.js:476 `historyToItems`; model-view.js:531 `historyPageQuery`; model.js:294 `historyAroundQuery`; subagent.js:292 `loadHistory`; subagent.js:2 `?` |
| `session-marks` | GET `/v1/sessions/:id/marks` | web,android | Api.kt:1598 `marks` | Api.kt:1598 `marks` | marks, entryId, kind, preview, turnIndex, total, truncated | messages.js:770 `relocateFor`; model.js:64 `flush`; state.js:152 `$`; timeline.js:136 `loadMarks`; timeline.js:123 `refreshProgressTicks` |
| `session-stats` | GET `/v1/sessions/:id/stats` | web,android | Api.kt:1861 `stats` | Api.kt:1861 `stats` | stats | model-format.js:310 `num`; net.js:194 `refreshStats` |
| `session-entries` | GET `/v1/sessions/:id/entries` | admin,web,android | Api.kt:1643 `entriesOnce` | Api.kt:1643 `entriesOnce` | entries, leafId, nextSince, since, limit | session-entries.js:3 `?` |
| `session-state` | GET `/v1/sessions/:id/state` | web,android | Api.kt:1816 `state`; Api.kt:1824 `indexState` | Api.kt:1816 `state`; Api.kt:1824 `indexState` | live | actions.js:703 `copySessionInfo`; session-apply.js:85 `loadThinking` |
| `session-thinking-get` | GET `/v1/sessions/:id/thinking` | web,android | Api.kt:1290 `thinking` | Api.kt:1290 `thinking` | levels, level, model | model-format.js:23 `formatDuration`; session-apply.js:96 `loadThinking` |
| `session-events` | GET `/v1/sessions/:id/events` | web,android | Api.kt:2255 `events` | Api.kt:2255 `events` | — | net.js:479 `connectStream` |
| `global-events` | GET `/v1/events` | web,android,cli | Api.kt:2280 `globalEvents` | Api.kt:2280 `globalEvents` | — | net.js:532 `connectGlobalStream`; net.js:440 `replaySigOf`; net.js:513 `connectStream`; sessions.js:144 `refreshLiveSnapshot`; sessions.js:458 `applyPeek`; state.js:285 `$`; stream.js:35 `?` |
| `session-prompt` | POST `/v1/sessions/:id/prompt` | web,android,cli | Api.kt:1702 `prompt` | Api.kt:1702 `prompt` | text, streamingBehavior, clientMessageId, type, data, mimeType, images | composer.js:404 `send`; inline-edit.js:449 `submitInlineEdit` |
| `session-follow-up` | POST `/v1/sessions/:id/follow-up` | admin | — | — | — | — |
| `session-steer` | POST `/v1/sessions/:id/steer` | admin | — | — | — | — |
| `session-abort` | POST `/v1/sessions/:id/abort` | web,android | Api.kt:1720 `abort` | Api.kt:1720 `abort` | — | actions.js:163 `abortRunAndWait`; actions.js:159 `finish`; composer.js:586 `stop` |
| `session-model` | POST `/v1/sessions/:id/model` | web,android | Api.kt:2138 `setModel` | Api.kt:2138 `setModel` | provider, modelId, model | protocol-path.js:3 `?`; session-model-choice.js:54 `change` |
| `session-thinking-set` | POST `/v1/sessions/:id/thinking` | web,android | Api.kt:2132 `setThinking` | Api.kt:2132 `setThinking` | level | composer.js:322 `run`; model-format.js:23 `formatDuration`; session-model-meta.js:269 `changeSessionThinking` |
| `session-name` | POST `/v1/sessions/:id/name` | web,android | Api.kt:2124 `rename` | Api.kt:2124 `rename` | name | actions.js:654 `renameSession` |
| `session-compact` | POST `/v1/sessions/:id/compact` | web,android | Api.kt:1974 `compact` | Api.kt:1974 `compact` | — | actions.js:676 `compactSession`; actions.js:670 `renameSession` |
| `session-command` | POST `/v1/sessions/:id/command` | web,android | Api.kt:1901 `runNativeCommand` | Api.kt:1901 `runNativeCommand` | text, command, message, stats, session, path, size, model, name, level, removed | actions.js:210 `rewindSessionAt`; composer.js:485 `runNativeSlash`; messages.js:326 `createBlockEl`; model-update.js:156 `usable` |
| `session-lease` | POST `/v1/sessions/:id/lease` | web,android | Api.kt:1836 `lease` | Api.kt:1836 `lease` | live, status | net.js:266 `startLease` |
| `session-auto-compaction` | POST `/v1/sessions/:id/auto-compaction` | admin | — | — | — | — |
| `session-auto-retry` | POST `/v1/sessions/:id/auto-retry` | admin | — | — | — | — |
| `session-steering-mode` | POST `/v1/sessions/:id/steering-mode` | admin | — | — | — | — |
| `session-follow-up-mode` | POST `/v1/sessions/:id/follow-up-mode` | admin | — | — | — | — |
| `session-ui-answer` | POST `/v1/sessions/:id/ui/:uiId` | web,android | Api.kt:1848 `answerUi` | Api.kt:1848 `answerUi` | — | ui-request.js:116 `answer` |
| `session-bridge-answer` | POST `/v1/sessions/:id/bridge/:reqId` | web,android | Api.kt:1857 `answerBridge` | Api.kt:1857 `answerBridge` | confirmed, password, cancelled | — |
| `session-queue-clear` | POST `/v1/sessions/:id/queue/clear` | web,android | Api.kt:1725 `clearQueue` | Api.kt:1725 `clearQueue` | — | composer.js:571 `stop`; state.js:763 `dequeueAll` |
| `session-queue-get` | GET `/v1/sessions/:id/queue` | web,android | Api.kt:1752 `queueGet` | Api.kt:1752 `queueGet` | — | state.js:636 `refreshQueueSnapshot` |
| `session-queue-move` | POST `/v1/sessions/:id/queue/move` | web,android | Api.kt:1767 `queueMove` | Api.kt:1767 `queueMove` | kind, index, id, from, to, expectedVersion, opId | state.js:665 `runQueueMove` |
| `session-queue-remove` | POST `/v1/sessions/:id/queue/remove` | web,android | Api.kt:1735 `queueRemove` | Api.kt:1735 `queueRemove` | kind, index | state.js:727 `retractQueuedItem` |
| `session-queue-update` | POST `/v1/sessions/:id/queue/update` | android | Api.kt:1744 `queueUpdate` | Api.kt:1744 `queueUpdate` | kind, index, text | — |
| `session-retry-abort` | POST `/v1/sessions/:id/retry/abort` | admin | — | — | — | — |
| `session-export` | POST `/v1/sessions/:id/export` | web,android | Api.kt:1979 `exportSession` | Api.kt:1979 `exportSession` | path, size, format | actions.js:268 `fetchExport` |
| `session-fork` | POST `/v1/sessions/:id/fork` | web,android | Api.kt:1306 `fork` | Api.kt:1306 `fork` | clone, entryId, userIndex, cancelled, session | actions.js:103 `forkSession` |
| `admin-status` | GET `/v1/admin/status` | web,android | Api.kt:1057 `adminStatus` | Api.kt:1057 `adminStatus` | restart, update, version, startedAt, pid, mode, canRestart, canUpdate, updateDisabledReason, updateMethod, updateHint, resumeAfterRestart, inProgress, last, interrupted, liveSessions | ops-panel.js:199 `loadOpsPanel` |
| `admin-settings` | POST `/v1/admin/settings` | android | Api.kt:1140 `adminSetSettings` | Api.kt:1140 `adminSetSettings` | resumeAfterRestart | — |
| `admin-restart` | POST `/v1/admin/restart` | android,cli | Api.kt:1098 `adminRestart` | Api.kt:1098 `adminRestart` | confirm, resume, reason, resumeSessions, resumePrompts, restartId, mode | — |
| `admin-restart-state` | GET `/v1/admin/restart/:id` | android | Api.kt:1109 `restartStatus` | Api.kt:1109 `restartStatus` | — | — |
| `admin-update` | POST `/v1/admin/update` | android | Api.kt:1126 `adminUpdate` | Api.kt:1126 `adminUpdate` | confirm, restart, resume, resumeSessions, resumePrompts, updateId | — |
| `admin-update-state` | GET `/v1/admin/update/:id` | android | Api.kt:1135 `updateStatus` | Api.kt:1135 `updateStatus` | — | — |
| `admin-diagnostics` | GET `/v1/admin/diagnostics` | web | — | — | — | ops-panel.js:25 `probeOpsOperator`; ops-panel.js:200 `loadOpsPanel`; ops-panel.js:14 `?` |

## 事件分支（ViewModel 旧 → C）

| 事件 | scope | clients | 常量 | 旧 app ViewModel | C ViewModel | Web 引用 |
|---|---|---|---|---|---|---|
| `agent_end` | session | — | `—` | — | — | — |
| `assistant_message` | session | web,android | `EVENT_ASSISTANT_MESSAGE` | ViewModel.kt:7332 `applyEvent` | ViewModel.kt:7332 `applyEvent` | app.js×1, net.js×4 |
| `assistant_start` | session | web,android | `EVENT_ASSISTANT_START` | ViewModel.kt:7306 `applyEvent` | ViewModel.kt:7306 `applyEvent` | app.js×1, messages.js×1, net.js×3 |
| `closed` | session | web,android | `EVENT_CLOSED` | ViewModel.kt:7446 `applyEvent` | ViewModel.kt:7446 `applyEvent` | app.js×1, ops-panel.js×1 |
| `compaction_end` | session | web,android | `EVENT_COMPACTION_END` | ViewModel.kt:7576 `applyEvent` | ViewModel.kt:7576 `applyEvent` | app.js×1 |
| `entry_appended` | session | android | `EVENT_ENTRY_APPENDED` | ViewModel.kt:7612 `applyEvent` | ViewModel.kt:7612 `applyEvent` | — |
| `error` | session | web,android | `EVENT_ERROR` | ViewModel.kt:7484 `applyEvent` | ViewModel.kt:7484 `applyEvent` | app.js×2, drawer-search.js×1, model-blocks.js×4, model-format.js×2, model-status.js×1, model-update.js×1, sessions.js×1 |
| `extension_error` | session | android | `EVENT_EXTENSION_ERROR` | ViewModel.kt:7592 `applyEvent` | ViewModel.kt:7592 `applyEvent` | — |
| `forked` | session | web | `—` | — | — | app.js×1 |
| `gap` | session | web,android | `—` | — | — | net.js×1, stream.js×2 |
| `heartbeat` | both | android | `EVENT_HEARTBEAT` | ViewModel.kt:7442 `applyEvent` | ViewModel.kt:7442 `applyEvent` | — |
| `live` | both | web,android | `—` | — | — | app.js×1, live-status.js×1, model-status.js×1, net.js×3, protocol-client.js×1, sessions.js×3, stream.js×13 |
| `queue` | session | web,android | `EVENT_QUEUE` | ViewModel.kt:7533 `applyEvent` | ViewModel.kt:7533 `applyEvent` | app.js×1, model-queue.js×2, net.js×2, state.js×3 |
| `ready` | session | web | `—` | — | — | app.js×1 |
| `retry` | session | android | `EVENT_RETRY` | ViewModel.kt:7574 `applyEvent` | ViewModel.kt:7574 `applyEvent` | — |
| `retry_end` | session | android | `EVENT_RETRY_END` | ViewModel.kt:7575 `applyEvent` | ViewModel.kt:7575 `applyEvent` | — |
| `live_sessions` | both | web,android | `EVENT_LIVE_SESSIONS` | ViewModel.kt:7239 `applyEvent` | ViewModel.kt:7239 `applyEvent` | app.js×1, live-status.js×2, model-status.js×1, net.js×2, sessions.js×3 |
| `session_live` | both | web,android | `EVENT_SESSION_LIVE` | ViewModel.kt:7239 `applyEvent` | ViewModel.kt:7239 `applyEvent` | app.js×1, live-status.js×2, model-status.js×1, net.js×1, sessions.js×2 |
| `session_added` | both | web,android | `EVENT_SESSION_ADDED` | ViewModel.kt:7220 `applyEvent` | ViewModel.kt:7220 `applyEvent` | app.js×2, drawer.js×1, model.js×2, net.js×1, session-prefs.js×1, sessions.js×1, state.js×1 |
| `session_renamed` | both | web,android | `EVENT_SESSION_RENAMED` | ViewModel.kt:7619 `applyEvent` | ViewModel.kt:7619 `applyEvent` | app.js×1 |
| `session_deleted` | both | web,android | `EVENT_SESSION_DELETED` | ViewModel.kt:7452 `applyEvent` | ViewModel.kt:7452 `applyEvent` | app.js×1, model-delete.js×5, model.js×1, net.js×1, session-delete.js×3 |
| `settled` | session | web,android | `EVENT_SETTLED` | ViewModel.kt:7494 `applyEvent` | ViewModel.kt:7494 `applyEvent` | actions.js×1, app.js×1, live-status.js×1 |
| `status` | session | web,android | `EVENT_STATUS` | ViewModel.kt:7560 `applyEvent` | ViewModel.kt:7560 `applyEvent` | app.js×1, live-status.js×1, model-status.js×2 |
| `summarization_retry` | session | android | `EVENT_SUMMARIZATION_RETRY` | ViewModel.kt:7579 `applyEvent` | ViewModel.kt:7579 `applyEvent` | — |
| `text_delta` | session | web,android | `EVENT_TEXT_DELTA` | ViewModel.kt:7226 `applyEvent`; ViewModel.kt:7320 `applyEvent` | ViewModel.kt:7226 `applyEvent`; ViewModel.kt:7320 `applyEvent` | app.js×1, model-blocks.js×1, net.js×3 |
| `text_end` | session | web,android | `EVENT_TEXT_END` | ViewModel.kt:7329 `applyEvent` | ViewModel.kt:7329 `applyEvent` | app.js×1, model-blocks.js×1, net.js×2 |
| `thinking_delta` | session | web,android | `EVENT_THINKING_DELTA` | ViewModel.kt:7226 `applyEvent`; ViewModel.kt:7324 `applyEvent` | ViewModel.kt:7226 `applyEvent`; ViewModel.kt:7324 `applyEvent` | app.js×1, model-blocks.js×1, net.js×3, scroll-anchor.js×1 |
| `thinking_end` | session | web,android | `EVENT_THINKING_END` | ViewModel.kt:7330 `applyEvent` | ViewModel.kt:7330 `applyEvent` | app.js×1, model-blocks.js×1, net.js×1 |
| `thinking_level` | session | web,android | `EVENT_THINKING_LEVEL` | ViewModel.kt:7614 `applyEvent` | ViewModel.kt:7614 `applyEvent` | app.js×1 |
| `tool_call` | session | web,android | `EVENT_TOOL_CALL` | ViewModel.kt:7353 `applyEvent` | ViewModel.kt:7353 `applyEvent` | app.js×1, net.js×2 |
| `tool_end` | session | web,android | `EVENT_TOOL_END` | ViewModel.kt:7464 `applyEvent` | ViewModel.kt:7464 `applyEvent` | app.js×1, messages.js×2, net.js×1 |
| `tool_progress` | session | web,android | `EVENT_TOOL_PROGRESS` | ViewModel.kt:7407 `applyEvent` | ViewModel.kt:7407 `applyEvent` | app.js×1, messages.js×1, net.js×1 |
| `tool_start` | session | web,android | `EVENT_TOOL_START` | ViewModel.kt:7353 `applyEvent` | ViewModel.kt:7353 `applyEvent` | app.js×1, messages.js×1, net.js×2 |
| `turn_end` | session | web,android | `EVENT_TURN_END` | ViewModel.kt:7528 `applyEvent` | ViewModel.kt:7528 `applyEvent` | app.js×1, model-format.js×1 |
| `ui_notify` | session | web,android | `EVENT_UI_NOTIFY` | ViewModel.kt:7462 `applyEvent` | ViewModel.kt:7462 `applyEvent` | app.js×1 |
| `bridge_request` | session | web,android | `EVENT_BRIDGE_REQUEST` | ViewModel.kt:7458 `applyEvent` | ViewModel.kt:7458 `applyEvent` | — |
| `bridge_resolved` | session | web,android | `EVENT_BRIDGE_RESOLVED` | ViewModel.kt:7459 `applyEvent` | ViewModel.kt:7459 `applyEvent` | — |
| `ui_request` | session | web,android | `EVENT_UI_REQUEST` | ViewModel.kt:7455 `applyEvent` | ViewModel.kt:7455 `applyEvent` | app.js×1 |
| `usage` | session | android | `EVENT_USAGE` | ViewModel.kt:7602 `applyEvent` | ViewModel.kt:7602 `applyEvent` | dialogs.js×1, message-icons.js×1, model-actions.js×1, model-composer-panel.js×1, model-view.js×1, msg-menu.js×1, rewind-points.js×2, turn-actions.js×2 |
| `user_message` | session | web,android | `EVENT_USER_MESSAGE` | ViewModel.kt:7245 `applyEvent` | ViewModel.kt:7245 `applyEvent` | app.js×1, composer.js×1, drawer.js×1, echo.js×2, history-paging.js×1, net.js×2, rewind-pending.js×1 |

## 错误码分支（ViewModel 旧 → C）

| 错误码 | HTTP | 常量 | 旧 app ViewModel | C ViewModel | Web 引用 |
|---|---|---|---|---|---|
| `admin_requires_token` | 403 | `—` | — | — | ops-panel.js×1 |
| `already_approved` | 409 | `—` | — | — | — |
| `already_denied` | 409 | `—` | — | — | — |
| `ambiguous_device` | 409 | `—` | — | — | — |
| `attached_read_only` | 403 | `—` | — | — | — |
| `bad_signature` | 401 | `ERROR_BAD_SIGNATURE` | ViewModel.kt:2058 `deviceAuthHint` | ViewModel.kt:2058 `deviceAuthHint` | — |
| `bad_totp` | 401 | `—` | — | — | net.js×1 |
| `boot_config_invalid` |  | `—` | — | — | — |
| `brief_too_large` | 400 | `—` | — | — | — |
| `brief_too_short` | 400 | `—` | — | — | — |
| `busy` | 409 | `—` | — | — | net.js×1, subagent.js×2 |
| `code_exhausted` | 503 | `—` | — | — | — |
| `code_expired` | 410 | `ERROR_CODE_EXPIRED` | ViewModel.kt:2029 `pairingErrorMessage` | ViewModel.kt:2029 `pairingErrorMessage` | — |
| `code_locked` | 429 | `ERROR_CODE_LOCKED` | ViewModel.kt:2030 `pairingErrorMessage` | ViewModel.kt:2030 `pairingErrorMessage` | — |
| `code_used` | 410 | `ERROR_CODE_USED` | ViewModel.kt:2028 `pairingErrorMessage` | ViewModel.kt:2028 `pairingErrorMessage` | — |
| `compact_unavailable` | 409 | `—` | — | — | — |
| `csrf` | 403 | `—` | — | — | net.js×1 |
| `cwd_missing` | 400 | `—` | — | — | — |
| `device_revoked` | 401 | `ERROR_DEVICE_REVOKED` | ViewModel.kt:2057 `deviceAuthHint` | ViewModel.kt:2057 `deviceAuthHint` | — |
| `devices_file_corrupt` | 500 | `—` | — | — | — |
| `empty_message` | 400 | `—` | — | — | — |
| `file_not_found` | 404 | `—` | — | — | — |
| `follow_up_rejected` | 409 | `—` | — | — | — |
| `fork_anchor_unresolved` | 400 | `—` | — | — | — |
| `from_not_found` | 404 | `—` | — | — | — |
| `invalid_before` | 400 | `—` | — | — | — |
| `invalid_code` | 400,401 | `ERROR_INVALID_CODE` | ViewModel.kt:2027 `pairingErrorMessage` | ViewModel.kt:2027 `pairingErrorMessage` | — |
| `invalid_command_args` | 400 | `—` | — | — | — |
| `invalid_command_text` | 400 | `—` | — | — | — |
| `invalid_confirm` | 400 | `—` | — | — | — |
| `invalid_device` | 400 | `—` | — | — | — |
| `invalid_dir` | 400 | `—` | — | — | — |
| `invalid_limit` | 400 | `—` | — | — | — |
| `invalid_inactive` | 400 | `ERROR_INVALID_INACTIVE` | — | — | — |
| `invalid_path` | 400 | `—` | — | — | — |
| `invalid_max_live` | 400 | `ERROR_INVALID_MAX_LIVE` | — | — | — |
| `invalid_mode` | 400 | `—` | — | — | — |
| `invalid_name` | 400 | `ERROR_INVALID_NAME` | ViewModel.kt:2032 `pairingErrorMessage` | ViewModel.kt:2032 `pairingErrorMessage` | — |
| `invalid_pair_id` | 400 | `—` | — | — | — |
| `invalid_platform` | 400 | `ERROR_INVALID_PLATFORM` | ViewModel.kt:2032 `pairingErrorMessage` | ViewModel.kt:2032 `pairingErrorMessage` | — |
| `invalid_public_key` | 400 | `—` | — | — | — |
| `invalid_q` | 400 | `—` | — | — | — |
| `invalid_queue_index` | 400 | `—` | — | — | — |
| `invalid_queue_kind` | 400 | `—` | — | — | — |
| `invalid_queue_move` | 400 | `ERROR_INVALID_QUEUE_MOVE` | ViewModel.kt:6218 `runQueueMove` | ViewModel.kt:6218 `runQueueMove` | state.js×1 |
| `invalid_queue_text` | 400 | `—` | — | — | — |
| `invalid_root` | 400 | `—` | — | — | — |
| `invalid_session` | 400 | `—` | — | — | model-subagent.js×1 |
| `invalid_session_id` | 400 | `—` | — | — | — |
| `invalid_session_ttl` | 400 | `—` | — | — | — |
| `invalid_setting` | 400 | `—` | — | — | — |
| `invalid_settings` | 400 | `ERROR_INVALID_SETTINGS` | — | — | — |
| `invalid_since` | 400 | `—` | — | — | — |
| `invalid_streaming_behavior` | 400 | `—` | — | — | — |
| `invalid_text` | 400 | `—` | — | — | — |
| `invalid_token` | 401 | `—` | — | — | — |
| `ip_not_allowed` | 403 | `—` | — | — | — |
| `local_only` | 403 | `—` | — | — | — |
| `native_command_not_implemented` | 500 | `—` | — | — | — |
| `no_route` | 404 | `—` | — | — | — |
| `not_a_dir` | 404 | `—` | — | — | — |
| `not_a_file` | 404 | `—` | — | — | — |
| `not_alive` | 409 | `—` | — | — | model-subagent.js×1, subagent.js×1 |
| `not_live` | 404 | `—` | — | — | — |
| `not_steerable` | 409 | `—` | — | — | model-subagent.js×2, subagent.js×1 |
| `nothing_to_export` | 409 | `—` | — | — | — |
| `old_busy` | 409 | `—` | — | — | — |
| `pair_code_exhausted` | 503 | `—` | — | — | — |
| `pair_expired` | 410 | `—` | — | — | — |
| `pair_queue_full` | 429 | `—` | — | — | — |
| `pair_token_expired` | 410 | `—` | — | — | — |
| `path_not_allowed` | 403 | `—` | — | — | attachments.js×3 |
| `pi_stdin_closed` | 500 | `—` | — | — | — |
| `primary_token_required` | 403 | `—` | — | — | — |
| `prompt_rejected` | 409 | `—` | — | — | — |
| `queue_conflict` | 409 | `ERROR_QUEUE_CONFLICT` | ViewModel.kt:6197 `runQueueMove` | ViewModel.kt:6197 `runQueueMove` | state.js×1 |
| `queue_entry_not_movable` | 409 | `ERROR_QUEUE_ENTRY_NOT_MOVABLE` | ViewModel.kt:6215 `runQueueMove` | ViewModel.kt:6215 `runQueueMove` | state.js×1 |
| `queue_rewrite_failed` | 500 | `—` | — | — | — |
| `rate_limited` | 429 | `ERROR_RATE_LIMITED` | ViewModel.kt:2031 `pairingErrorMessage` | ViewModel.kt:2031 `pairingErrorMessage` | search-hits.js×1 |
| `read_only_session` | 409 | `—` | — | — | — |
| `replay` | 401 | `—` | — | — | — |
| `same_session` | 409 | `—` | — | — | — |
| `self_update_disabled` | 403 | `—` | — | — | — |
| `server_no_steer` | 409 | `—` | — | — | model-subagent.js×3, subagent.js×2 |
| `session_closed` | 409 | `—` | — | — | — |
| `session_files_disabled` | 403 | `—` | — | — | attachments.js×1 |
| `session_files_require_token` | 403 | `—` | — | — | attachments.js×2 |
| `session_locked` | 409 | `—` | — | — | actions.js×1 |
| `session_not_found` | 404 | `ERROR_SESSION_NOT_FOUND` | — | — | — |
| `session_required` | 400 | `—` | — | — | — |
| `session_token_forbidden` | 403 | `—` | — | — | — |
| `spawn_failed` | 500 | `—` | — | — | — |
| `stale_cursor` | 409 | `—` | — | — | session-entries.js×2 |
| `stale_history_cursor` | 409 | `—` | — | — | history-paging.js×1 |
| `stale_timestamp` | 401 | `—` | — | — | — |
| `steer_rejected` | 409 | `—` | — | — | — |
| `too_many_attempts` | 429 | `—` | — | — | — |
| `too_many_codes` | 429 | `—` | — | — | — |
| `too_many_live` | 429 | `—` | — | — | — |
| `unauthorized` | 401 | `—` | — | — | — |
| `unknown_anchor` |  | `—` | — | — | — |
| `unknown_device` | 404 | `—` | — | — | — |
| `unknown_entry` | 404 | `—` | — | — | model.js×1, timeline.js×1 |
| `unknown_native_command` | 400 | `—` | — | — | — |
| `unknown_pair` | 404 | `—` | — | — | — |
| `unknown_pair_code` | 404 | `—` | — | — | — |
| `unknown_restart_id` | 404 | `—` | — | — | — |
| `unknown_run` | 404 | `—` | — | — | model-subagent.js×4, subagent.js×1 |
| `unknown_session` | 404 | `—` | — | — | session-entries.js×1 |
| `unknown_ui_request` | 409 | `—` | — | — | model-ui-request.js×1 |
| `unknown_update_id` | 404 | `—` | — | — | — |
| `unsupported_native_command` | 400 | `—` | — | — | — |
| `web_disabled` | 404 | `—` | — | — | — |
| `body_too_large` | 413 | `—` | — | — | — |
| `commands_unavailable` | 503 | `—` | — | — | — |
| `empty_body` | 400 | `—` | — | — | — |
| `entries_failed` | 500 | `—` | — | — | — |
| `export_path_invalid` | 500 | `—` | — | — | — |
| `fork_failed` | 500 | `—` | — | — | — |
| `invalid_enabled` | 400 | `—` | — | — | — |
| `invalid_json` | 400 | `—` | — | — | — |
| `invalid_level` | 400 | `—` | — | — | — |
| `invalid_model` | 400 | `—` | — | — | — |
| `invalid_session_name` | 400 | `—` | — | — | — |
| `invalid_ui_answer` | 400 | `—` | — | — | — |
| `models_unavailable` | 503 | `—` | — | — | — |
| `invalid_resume_selection` | 400 | `—` | — | — | — |
| `operator_required` | 403 | `—` | — | — | dialogs.js×1, ops-panel.js×1, panels.js×2, session-defaults.js×1 |
| `unknown_bridge_request` | 409 | `ERROR_UNKNOWN_BRIDGE_REQUEST` | — | — | — |
| `invalid_bridge_answer` | 400 | `ERROR_INVALID_BRIDGE_ANSWER` | — | — | — |
| `insecure_bridge_transport` | 403 | `ERROR_INSECURE_BRIDGE_TRANSPORT` | — | — | — |
| `invalid_boot_content` | 400 | `—` | — | — | — |
| `workspace_not_found` | 404 | `—` | — | — | — |
| `boot_read_failed` | 500 | `—` | — | — | — |
| `boot_write_failed` | 500 | `—` | — | — | — |
| `boot_validator_unavailable` |  | `—` | — | — | — |
| `pi_config_invalid` | 400 | `—` | — | — | — |
| `pi_provider_not_found` | 404 | `—` | — | — | — |
| `pi_config_conflict` | 409 | `—` | — | — | pi-config-panel.js×1 |
| `pi_config_corrupt` | 409 | `—` | — | — | pi-config-panel.js×1 |
| `pi_config_read_failed` | 500 | `—` | — | — | — |
| `pi_config_write_failed` | 500 | `—` | — | — | — |
| `invalid_plugin_query` | 400 | `—` | — | — | — |
| `invalid_plugin_source` | 400 | `—` | — | — | — |
| `plugin_not_installed` | 404 | `—` | — | — | — |
| `plugin_operation_busy` | 409 | `—` | — | — | — |
| `plugin_search_failed` | 502 | `—` | — | — | — |
| `plugin_install_failed` | 500 | `—` | — | — | — |
| `plugin_remove_failed` | 500 | `—` | — | — | — |
| `plugins_unavailable` | 503 | `—` | — | — | — |
