
### B1 仅在充电空闲时回收无所属任务分块 — 部分

- 提交 [dc8f616](https://github.com/Lmin2419/eta-background/commit/dc8f6165afac3e4a609658ba0fff46beb898aa81)
- 已导入归档在 AgentAppState 等保存成功后即删除，未导入和未确认结果不设年龄淘汰。新增 JobScheduler，每次扫 32 行，400ms 软预算，取消后停，SQL 原子复查三个运行表，仅回收孤儿。Manifest 注册 JobService，安全模式不调度。
- 盘点：任务证据单文档 2MiB，生图下载 32MiB/批产物 48MiB，终端单次日志读取 64KiB，诊断摘要 20 条，启动记录 10 条，WebView 缓存由系统管理。单次限制不能当成总量，用户可见文件均不按空间删。
- 新增 ChunkMaintenanceTest，待 Gradle。未完成 5000 项 2GB、64MiB 峰值验证，删除释放的 SQLite 页供重用，不主动 VACUUM。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B2 按分块主键分页，增加五万条历史回归 — 部分

- 提交 [a316019](https://github.com/Lmin2419/eta-background/commit/a31601975c10ac0ddab2ff0fe39851825ae48b7f)
- 本机 SQLite 合成 200MiB，12800×16KiB，32 块一页顺读，OFFSET 498ms → 键范围 155ms。非 Android 端到端数字。原分块连续性与长度检查保留。新增 LargeHistoryPageTest，50000 条末条 5MiB，取尾 12 条。无跨线。
- 下面 46 处按 SQL 形状盘点，未完成全部调用方改造、3000 任务、备份导入导出和搜索压力。256MiB 受限堆待执行。

| 位置 | 查询范围 | 静态判断 |
|---|---|---|
| CharacterDao.kt:10 | FROM roleplay_characters ORDER BY updated_at DESC, id ASC | 全表入口，需核对调用方 |
| CharacterDao.kt:17 | FROM roleplay_characters WHERE id = :id | 按键读取或关联明细，核对行宽 |
| CharacterDao.kt:41 | FROM roleplay_user_persona WHERE id = 'main' | 按键读取或关联明细，核对行宽 |
| ChunkedTextDao.kt:28 | FROM agent_text_chunks WHERE owner_table = :table AND owner_id = :owner  | 有界，检查调用方页长 |
| ConversationDao.kt:65 | FROM conversation_groups ORDER BY sort_order ASC, id ASC | 全表入口，需核对调用方 |
| ConversationDao.kt:135 | FROM conversation_messages ORDER BY conversation_id ASC, sort_index ASC | 全表入口，需核对调用方 |
| ConversationDao.kt:141 | FROM conversations ORDER BY updated_at ASC | 全表入口，需核对调用方 |
| ConversationDao.kt:149 | FROM conversations ORDER BY updated_at ASC, id ASC LIMIT :limit OFFSET : | 有界，检查调用方页长 |
| ConversationDao.kt:158 | FROM conversation_messages ORDER BY conversation_id ASC, sort_index ASC  | 有界，检查调用方页长 |
| ConversationDao.kt:161 | FROM conversation_context_checkpoints ORDER BY conversation_id ASC | 全表入口，需核对调用方 |
| ConversationDao.kt:167 | FROM conversation_context_checkpoints ORDER BY conversation_id ASC LIMIT | 有界，检查调用方页长 |
| ConversationDao.kt:175 | FROM conversation_messages WHERE conversation_id = :conversationId | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:179 | FROM conversation_messages WHERE conversation_id = :conversationId ORDER | 有界，检查调用方页长 |
| ConversationDao.kt:182 | FROM conversation_messages WHERE conversation_id = :conversationId AND t | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:190 | FROM conversation_messages WHERE conversation_id = :conversationId AND s | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:290 | FROM conversation_messages WHERE conversation_id = :conversationId | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:301 | FROM conversation_messages WHERE conversation_id = :conversationId | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:311 | FROM conversation_context_checkpoints WHERE conversation_id = :conversat | 按键读取或关联明细，核对行宽 |
| ConversationDao.kt:323 | FROM conversation_state WHERE id = :id | 按键读取或关联明细，核对行宽 |
| McpServerDao.kt:13 | FROM mcp_servers ORDER BY sort_order ASC | 全表入口，需核对调用方 |
| McpServerDao.kt:16 | FROM mcp_servers ORDER BY sort_order ASC | 全表入口，需核对调用方 |
| McpServerDao.kt:22 | FROM mcp_servers WHERE id = :id | 按键读取或关联明细，核对行宽 |
| ProjectDao.kt:12 | FROM conversation_groups ORDER BY sort_order ASC, id ASC | 全表入口，需核对调用方 |
| ProjectDao.kt:15 | FROM conversation_groups WHERE id = :projectId | 按键读取或关联明细，核对行宽 |
| ProviderDao.kt:14 | FROM model_providers ORDER BY sort_order ASC | 全表入口，需核对调用方 |
| ProviderDao.kt:18 | FROM model_providers ORDER BY sort_order ASC | 全表入口，需核对调用方 |
| ProviderDao.kt:28 | FROM model_providers WHERE id = :id | 按键读取或关联明细，核对行宽 |
| ProviderDao.kt:43 | FROM provider_models WHERE provider_id = :providerId ORDER BY sort_order | 按键读取或关联明细，核对行宽 |
| ProviderDao.kt:46 | FROM provider_models WHERE provider_id = :providerId ORDER BY sort_order | 按键读取或关联明细，核对行宽 |
| RuntimeRunDao.kt:35 | FROM runtime_results WHERE run_id = :runId AND handoff_payload = :owner | 按键读取或关联明细，核对行宽 |
| RuntimeRunDao.kt:81 | FROM runtime_results WHERE run_id = :runId | 按键读取或关联明细，核对行宽 |
| RuntimeRunDao.kt:118 | FROM runtime_archive_runs WHERE archive_run_id = :archiveRunId | 按键读取或关联明细，核对行宽 |
| RuntimeRunDao.kt:121 | FROM runtime_archive_events WHERE archive_run_id = :archiveRunId ORDER B | 按键读取或关联明细，核对行宽 |
| RuntimeRunDao.kt:179 | FROM runtime_inflight_runs ORDER BY created_at ASC | 全表入口，需核对调用方 |
| ScheduledTaskDao.kt:10 | FROM scheduled_tasks ORDER BY enabled DESC, COALESCE(next_run_at, 922337 | 全表入口，需核对调用方 |
| ScheduledTaskDao.kt:13 | FROM scheduled_tasks WHERE id = :taskId LIMIT 1 | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:16 | FROM scheduled_tasks ORDER BY enabled DESC, COALESCE(next_run_at, 922337 | 全表入口，需核对调用方 |
| ScheduledTaskDao.kt:19 | FROM scheduled_tasks WHERE id = :taskId LIMIT 1 | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:22 | FROM scheduled_tasks WHERE enabled = 1 AND next_run_at IS NOT NULL ORDER | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:25 | FROM scheduled_tasks WHERE enabled = 1 AND next_run_at IS NOT NULL AND n | 按键读取或关联明细，核对行宽 |
| ScheduledTaskDao.kt:37 | FROM scheduled_task_runs WHERE task_id = :taskId ORDER BY started_at DES | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:40 | FROM scheduled_task_runs WHERE task_id = :taskId ORDER BY started_at DES | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:43 | FROM scheduled_task_runs WHERE id = :runId LIMIT 1 | 有界，检查调用方页长 |
| ScheduledTaskDao.kt:46 | FROM scheduled_task_runs WHERE status = 'running' | 按键读取或关联明细，核对行宽 |
| SkillDao.kt:11 | FROM skill_registry ORDER BY skill_id ASC | 全表入口，需核对调用方 |
| SubagentSessionDao.kt:14 | FROM subagent_sessions WHERE session_scope_key = :sessionScopeKey AND su | 有界，检查调用方页长 |
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B3 保护启动顺序并补齐调试测量 — 部分

- 提交 [8fa1328](https://github.com/Lmin2419/eta-background/commit/8fa1328acd125d243af279b11895d518119b7425)
- 调试版仅写八段固定名称与毫秒到本机，保留原最慢三段规则。新增 StartupPathTest 检查异常处理、guard、安全模式、Root 先于终端恢复及直接主线程大文件、数据库、进程调用。无跨线。
- guard/safety/prefs 是同步前提，terminal 建立工作区，root 已异步探测，settings 与 repositories 为首次 UI 提供状态，xposed 注册监听。没有前后真机数字，不盲移这些初始化。未验快捷方式和四条首帧路径。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B4 调试版主线程检查与 UI 阻塞调用防回归 — 部分

- 提交 [dd68d9a](https://github.com/Lmin2419/eta-background/commit/dd68d9afc054cf65caa397994f6a6221881dfa6b)
- StrictMode 仅调试主进程启用，日志只写违规类型，保留现有策略。ui/app/AgentConversationStore.kt 的同步接口仅供旧调用，转到数据库适配层，仍会阻塞调用者，主线程触发慢调用诊断。实际 AgentAppViewModel 已传异步快照。新增 UI 源码守卫。
- 按路径静态盘点，IO 线索不能证明调用者线程。尚未逐一动态追踪；非归属目录不代改。

| 位置 | 调用 | 结论 |
|---|---|---|
| agent/browser/AgentBrowserSession.kt:959 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1079 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1151 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1303 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1509 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1580 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1775 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1800 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1888 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:1995 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2005 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2022 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2036 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2064 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2427 | sleep | 外围线程需查调用栈 |
| agent/browser/AgentBrowserSession.kt:2517 | sleep | 外围线程需查调用栈 |
| agent/browser/BrowserNativeInputDriver.kt:49 | sleep | 外围线程需查调用栈 |
| agent/browser/BrowserNativeInputDriver.kt:60 | sleep | 外围线程需查调用栈 |
| agent/browser/BrowserNativeInputDriver.kt:107 | sleep | 外围线程需查调用栈 |
| agent/device/RootAccess.kt:84 | runBlocking | 外围线程需查调用栈 |
| agent/device/RootShellDeviceController.kt:590 | sleep | 外围线程需查调用栈 |
| agent/device/RootShellDeviceController.kt:632 | sleep | 外围线程需查调用栈 |
| agent/device/RootShellDeviceController.kt:673 | sleep | 外围线程需查调用栈 |
| agent/device/RootShellDeviceController.kt:1065 | sleep | 外围线程需查调用栈 |
| agent/device/RootShellDeviceController.kt:1232 | sleep | 外围线程需查调用栈 |
| agent/device/adb/EngineAdbDeploy.kt:42 | runBlocking | 外围线程需查调用栈 |
| agent/imagegen/ImageGenToolExecutor.kt:45 | runBlocking | 外围线程需查调用栈 |
| agent/imagegen/ImageGenToolExecutor.kt:257 | runBlocking | 外围线程需查调用栈 |
| agent/imagegen/ImageGenToolExecutor.kt:288 | runBlocking | 外围线程需查调用栈 |
| agent/model/AgentContextSession.kt:174 | sleep | 外围线程需查调用栈 |
| agent/model/AgentLoop.kt:744 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/overlay/AgentOverlayClearance.kt:64 | sleep | 外围线程需查调用栈 |
| agent/phone/NativeSystemOperations.kt:205 | sleep | 附近显式线程，待动态验证 |
| agent/runtime/AgentRunArchiveStore.kt:43 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunArchiveStore.kt:70 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:42 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:70 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:84 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:115 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:122 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRunCheckpointStore.kt:129 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeResultStore.kt:30 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeResultStore.kt:42 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeResultStore.kt:49 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeResultStore.kt:61 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeResultStore.kt:72 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/runtime/AgentRuntimeRunExecutor.kt:139 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:151 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:155 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:166 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:177 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:205 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:257 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:366 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:388 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:420 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:473 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:476 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:660 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:664 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeRunExecutor.kt:667 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/AgentRuntimeService.kt:443 | runBlocking | 外围线程需查调用栈 |
| agent/runtime/LocalCrashLog.kt:170 | sleep | 外围线程需查调用栈 |
| agent/scheduler/ScheduledTaskToolExecutor.kt:35 | runBlocking | 外围线程需查调用栈 |
| agent/scheduler/ScheduledTaskToolExecutor.kt:56 | runBlocking | 外围线程需查调用栈 |
| agent/skill/SkillRuntime.kt:62 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/skill/SkillRuntime.kt:76 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/skill/SkillRuntime.kt:93 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/skill/SkillRuntime.kt:108 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
| agent/subagent/SubagentSessionStore.kt:108 | runBlocking | 外围线程需查调用栈 |
| agent/subagent/SubagentSessionStore.kt:220 | runBlocking | 外围线程需查调用栈 |
| agent/subagent/SubagentSessionStore.kt:381 | runBlocking | 外围线程需查调用栈 |
| agent/subagent/SubagentSessionStore.kt:435 | runBlocking | 外围线程需查调用栈 |
| agent/subagent/SubagentSessionStore.kt:485 | runBlocking | 外围线程需查调用栈 |
| agent/terminal/DetachedTaskSupervisor.kt:410 | sleep | 外围线程需查调用栈 |
| agent/terminal/DetachedTaskSupervisor.kt:459 | sleep | 外围线程需查调用栈 |
| agent/terminal/RootShellTerminalController.kt:501 | sleep | 外围线程需查调用栈 |
| agent/terminal/ShellProcessSupervisor.kt:488 | sleep | 外围线程需查调用栈 |
| agent/terminal/UserTerminalController.kt:356 | sleep | 外围线程需查调用栈 |
| agent/tool/AgentLocalTools.kt:91 | runBlocking | 外围线程需查调用栈 |
| agent/tool/AgentLocalTools.kt:140 | runBlocking | 外围线程需查调用栈 |
| agent/tool/AgentLocalTools.kt:1079 | runBlocking | 外围线程需查调用栈 |
| agent/tool/GuiActionFeedback.kt:95 | sleep | 附近显式线程，待动态验证 |
| agent/tool/ShellSwitches.kt:33 | runBlocking | 外围线程需查调用栈 |
| agent/voice/SpeechPcmOutput.kt:46 | sleep | 外围线程需查调用栈 |
| data/db/LegacySnapshotRead.kt:11 | runBlocking | 见 IO 调度，阻塞调用者仍需验证 |
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B5 只为安全的纯文本追加复用已排版段落 — 部分

- 提交 [40baab5](https://github.com/Lmin2419/eta-background/commit/40baab5f01cc048d2c5b26b3a726e190c0277ab1)
- 加入受限增量路径，必须同样式、同前缀、全为普通段落且末段前有空行。代码、列表、数学、表格、未闭合标记和终态全量解析。无跨线。
- 新增 PlainTailTest 守护 30001 字后追加场景（原全量输入 30006 字，期望尾段 6 字），对照全解析与前缀身份。字符数断言尚未实跑，前缀核对和键集合仍随总长度增长。混排像素和 1200 消息性能待验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B6 空闲约束与唤醒锁守卫 — 部分

- 提交 [79c243e](https://github.com/Lmin2419/eta-background/commit/79c243e69c298ef95aa78cd24e1dca008e587f35)
- 主源码 ScheduledTaskRunner 以 timeoutMs 为上限，流式解析通过 receiveCatching 挂起。新增两个检查，约束新维护任务不得轮询唤醒或持锁。无跨线。
- 下表是静态候选和随后 20 行的时间线索，不能证明任务退出。未完成十分钟设备追踪和全生命周期审核。留给 K 的补丁建议，TaskIsland 在 tucked 时不创建 dots 的帧时钟。

| 来源 | 类别 | 邻近等待 |
|---|---|---|
| agent/accessibility/AgentAccessibilityService.kt:477 | 循环 | 需跟踪调用者 |
| agent/accessibility/UiSettleGate.kt:93 | 循环 | 需跟踪调用者 |
| agent/auth/ProviderOAuthClient.kt:99 | 循环 | 需跟踪调用者 |
| agent/browser/AgentBrowserSession.kt:960 | 循环 | 需跟踪调用者 |
| agent/browser/BrowserScriptReceipt.kt:22 | 循环 | 需跟踪调用者 |
| agent/device/BoundedFileCopy.kt:65 | 循环 | 需跟踪调用者 |
| agent/device/BoundedFileCopy.kt:113 | 循环 | 需跟踪调用者 |
| agent/device/BoundedRootCommandExecutor.kt:126 | 循环 | 需跟踪调用者 |
| agent/device/RootShellDeviceController.kt:1568 | 循环 | 需跟踪调用者 |
| agent/device/adb/AdbConnection.kt:71 | 循环 | 需跟踪调用者 |
| agent/imagegen/ImageGenClients.kt:956 | 循环 | 需跟踪调用者 |
| agent/imagegen/ImageGenClients.kt:1084 | 循环 | 需跟踪调用者 |
| agent/mcp/McpHttpClient.kt:509 | 循环 | 需跟踪调用者 |
| agent/mcp/server/McpHttpServer.kt:135 | 循环 | 需跟踪调用者 |
| agent/mcp/server/McpHttpServer.kt:164 | 循环 | 需跟踪调用者 |
| agent/mcp/server/McpHttpServer.kt:169 | 循环 | 需跟踪调用者 |
| agent/mcp/server/McpHttpServer.kt:194 | 循环 | 需跟踪调用者 |
| agent/model/AgentLoop.kt:164 | 循环 | 需跟踪调用者 |
| agent/model/AgentMessageTransforms.kt:249 | 循环 | 需跟踪调用者 |
| agent/model/AgentMessageTransforms.kt:303 | 循环 | 需跟踪调用者 |
| agent/model/AgentModelRetry.kt:25 | 循环 | 需跟踪调用者 |
| agent/model/AuthorizedProviderHttp.kt:69 | 循环 | 需跟踪调用者 |
| agent/model/ProviderSseReader.kt:29 | 循环 | 需跟踪调用者 |
| agent/operate/ScreenLoop.kt:99 | 循环 | 需跟踪调用者 |
| agent/operate/ScreenLoop.kt:327 | 循环 | 需跟踪调用者 |
| agent/overlay/AgentOverlayContent.kt:166 | 无限动画 | tween(TopBarGeometry.FLOW_MS, easing = |
| agent/overlay/AgentOverlayContent.kt:175 | 无限动画 | tween(motion.auroraMillis, easing = Li |
| agent/overlay/CapsuleShell.kt:299 | 无限动画 | tween(motion.ringBreathMillis, easing  |
| agent/overlay/GestureIndicator.kt:443 | 循环 | 需跟踪调用者 |
| agent/overlay/StatusBarWatch.kt:61 | 循环 | delay(SETTLE_MS) |
| agent/overlay/TaskIsland.kt:344 | 无限动画 | tween(EtaTheme.motion.pawPeriod, easin |
| agent/remote/DesktopBridgeClient.kt:145 | 循环 | 需跟踪调用者 |
| agent/runtime/AgentExecutionService.kt:128 | 广播 | 需跟踪调用者 |
| agent/runtime/AgentRuntimeImageTransfer.kt:464 | 循环 | 需跟踪调用者 |
| agent/runtime/AgentRuntimeImageTransfer.kt:485 | 循环 | 需跟踪调用者 |
| agent/runtime/AgentRuntimeService.kt:502 | 循环 | 需跟踪调用者 |
| agent/runtime/BackgroundScreenTools.kt:44 | 循环 | 需跟踪调用者 |
| agent/runtime/GuiControlCoordinator.kt:116 | 循环 | 需跟踪调用者 |
| agent/runtime/PreviewTypingBar.kt:125 | 循环 | delay(REPEAT_EVERY_MS) |
| agent/runtime/TaskScreenSession.kt:772 | 循环 | 需跟踪调用者 |
| agent/scheduler/ScheduledTaskRunner.kt:646 | 锁 | acquire(timeoutMs) |
| agent/skill/GitHubGitTransport.kt:107 | 循环 | 需跟踪调用者 |
| agent/skill/PublicGitHubSkillSource.kt:593 | 循环 | 需跟踪调用者 |
| agent/skill/PublicGitHubSkillSource.kt:612 | 循环 | 需跟踪调用者 |
| agent/skill/SkillPackageInstaller.kt:574 | 循环 | 需跟踪调用者 |
| agent/skill/SkillPackageInstaller.kt:686 | 循环 | 需跟踪调用者 |
| agent/skill/SkillPackageInstaller.kt:741 | 循环 | 需跟踪调用者 |
| agent/skill/SkillResourceReader.kt:216 | 循环 | 需跟踪调用者 |
| agent/skill/SkillTransfer.kt:47 | 循环 | 需跟踪调用者 |
| agent/skill/SkillTransferSource.kt:39 | 循环 | 需跟踪调用者 |
| agent/subagent/SubagentExecutor.kt:666 | 循环 | 需跟踪调用者 |
| agent/terminal/AgentFileOperations.kt:161 | 循环 | 需跟踪调用者 |
| agent/terminal/AlpineEnvironmentInstaller.kt:495 | 循环 | 需跟踪调用者 |
| agent/terminal/ConsoleSessionController.kt:122 | 循环 | 需跟踪调用者 |
| agent/terminal/FileActivityDiff.kt:52 | 循环 | 需跟踪调用者 |
| agent/terminal/LinuxApkAnalysisInstaller.kt:188 | 循环 | 需跟踪调用者 |
| agent/terminal/LinuxApkAnalysisInstaller.kt:196 | 循环 | 需跟踪调用者 |
| agent/terminal/LocalFileToolBackend.kt:171 | 循环 | 需跟踪调用者 |
| agent/terminal/RootlessLinuxInstaller.kt:29 | 循环 | 需跟踪调用者 |
| agent/terminal/SessionStatusProtocol.kt:60 | 循环 | 需跟踪调用者 |
| agent/terminal/ShellProcessSupervisor.kt:489 | 循环 | 需跟踪调用者 |
| agent/terminal/UserTerminalController.kt:309 | 循环 | 需跟踪调用者 |
| agent/terminal/VerifiedArtifactDownloader.kt:73 | 循环 | 需跟踪调用者 |
| agent/terminal/VerifiedArtifactDownloader.kt:118 | 循环 | 需跟踪调用者 |
| agent/voice/AssistantSpeechForeground.kt:50 | 前台 | 需跟踪调用者 |
| agent/voice/BoundSpeechAudio.kt:83 | 循环 | 需跟踪调用者 |
| agent/voice/DeepSeekSpeechSynthesis.kt:21 | 循环 | 需跟踪调用者 |
| agent/voice/DoubaoAsrCodec.kt:63 | 循环 | 需跟踪调用者 |
| agent/voice/DoubaoTtsCodec.kt:92 | 循环 | 需跟踪调用者 |
| agent/voice/EtaAssistantGlow.kt:102 | 循环 | 需跟踪调用者 |
| agent/voice/EtaAssistantWaveform.kt:43 | 循环 | 需跟踪调用者 |
| agent/voice/EtaVoiceInteractionSession.kt:33 | 广播 | 需跟踪调用者 |
| agent/voice/FileSpeechRecognition.kt:131 | 循环 | delay(1500) |
| agent/voice/OpenAiCompatibleSpeechSynthesis.kt:23 | 循环 | 需跟踪调用者 |
| agent/voice/SpeechAudioLease.kt:43 | 广播 | 需跟踪调用者 |
| agent/web/ScraplingRuntime.kt:140 | 循环 | 需跟踪调用者 |
| agent/web/ScraplingRuntime.kt:285 | 循环 | 需跟踪调用者 |
| agent/web/WebHttpTransport.kt:135 | 循环 | 需跟踪调用者 |
| assistant/NativeAssistantRootMain.kt:220 | 循环 | 需跟踪调用者 |
| assistant/OplusPowerRoot.kt:117 | 循环 | 需跟踪调用者 |
| data/db/HistoryPayloadMigration.kt:26 | 循环 | 需跟踪调用者 |
| data/repository/CharacterRepository.kt:328 | 循环 | 需跟踪调用者 |
| data/repository/CommunityCatalogRepository.kt:213 | 循环 | 需跟踪调用者 |
| data/repository/ConversationBranchRepository.kt:95 | 循环 | 需跟踪调用者 |
| data/repository/ConversationSearchRepository.kt:124 | 循环 | 需跟踪调用者 |
| data/repository/EtaBackupJsonStreams.kt:69 | 循环 | 需跟踪调用者 |
| data/repository/EtaBackupRepository.kt:294 | 循环 | 需跟踪调用者 |
| hook/system/AccessibilityServiceEnforcer.kt:149 | 广播 | 需跟踪调用者 |
| hook/system/AccessibilityServiceEnforcer.kt:197 | 广播 | 需跟踪调用者 |
| hook/system/AccessibilityServiceEnforcer.kt:231 | 广播 | 需跟踪调用者 |
| ui/app/AgentAppTheme.kt:164 | 广播 | 需跟踪调用者 |
| ui/app/AgentConversationStore.kt:401 | 循环 | 需跟踪调用者 |
| ui/app/AgentConversationStore.kt:500 | 循环 | 需跟踪调用者 |
| ui/app/AgentConversationStore.kt:576 | 循环 | 需跟踪调用者 |
| ui/app/WorkspaceFileStore.kt:49 | 循环 | 需跟踪调用者 |
| ui/app/WorkspaceFileStore.kt:69 | 循环 | 需跟踪调用者 |
| ui/app/hub/PangTabBar.kt:137 | 循环 | 需跟踪调用者 |
| ui/app/hub/PangTabBar.kt:156 | 循环 | 需跟踪调用者 |
| ui/components/AgentChatBody.kt:984 | 循环 | 需跟踪调用者 |
| ui/components/AgentChatBody.kt:989 | 循环 | 需跟踪调用者 |
| ui/components/AgentChatBody.kt:1016 | 循环 | 需跟踪调用者 |
| ui/components/AgentChatModelControls.kt:79 | 无限动画 | tween(EtaTheme.motion.breathing, easin |
| ui/components/AgentToolActivity.kt:518 | 循环 | delay(1_000) |
| ui/components/AgentWorkProcess.kt:449 | 无限动画 | tween(EtaTheme.motion.activityPulse, e |
| ui/components/AgentWorkProcess.kt:475 | 无限动画 | tween(EtaTheme.motion.auroraMillis, ea |
| ui/components/ChatMessageItem.kt:262 | 无限动画 | tween(EtaTheme.motion.activityPulse, e |
| ui/components/EtaFormPage.kt:28 | 循环 | 需跟踪调用者 |
| ui/components/EtaPaw.kt:133 | 无限动画 | tween(EtaTheme.motion.pawPeriod, easin |
| ui/components/EtaShimmer.kt:42 | 无限动画 | tween(EtaTheme.motion.shimmerPeriod, e |
| ui/components/EtaSkeleton.kt:31 | 无限动画 | tween(EtaTheme.motion.skeletonPulse) |
| ui/components/GeneratedImageMessageCard.kt:165 | 循环 | delay(1_000L) |
| ui/components/GeneratedImageMessageCard.kt:170 | 无限动画 | tween(EtaTheme.motion.imagePulse, easi |
| ui/components/PendingReplyIndicator.kt:74 | 循环 | delay(1000 - elapsed.coerceAtLeast(0) |
| ui/components/StatusRing.kt:133 | 无限动画 | tween(motion.ringRotationMillis, easin |
| ui/components/WorkflowRunCard.kt:246 | 无限动画 | tween(EtaTheme.motion.breathing, easin |
| ui/components/coui/EtaCouiOverlays.kt:270 | 循环 | 需跟踪调用者 |
| ui/components/coui/EtaCouiPage.kt:119 | 循环 | delay(250L) |
| ui/markdown/SmoothTextReveal.kt:146 | 循环 | 需跟踪调用者 |
| ui/markdown/SmoothTextReveal.kt:156 | 循环 | 需跟踪调用者 |
| ui/markdown/StreamingMarkdownState.kt:55 | 循环 | receiveCatching() |
| ui/markdown/StreamingMarkdownState.kt:56 | 循环 | receiveCatching() |
| ui/navigation/EtaLevelTransition.kt:158 | 循环 | 需跟踪调用者 |
| ui/navigation/EtaLevelTransition.kt:179 | 循环 | 需跟踪调用者 |
| ui/screens/browser/BrowserLiveCanvas.kt:731 | 无限动画 | tween(uiMotion.pawPeriod, easing = Fas |
| ui/screens/browser/ChatBrowserDockStage.kt:641 | 无限动画 | tween(uiMotion.pawPeriod, easing = Fas |
| ui/screens/desktop/DesktopChatScreen.kt:203 | 循环 | delay(1_000) |
| ui/screens/desktop/DesktopSessionControls.kt:407 | 循环 | delay(1_000) |
| ui/screens/tasks/TasksScreen.kt:230 | 循环 | delay(1000) |
| ui/screens/tasks/TasksScreen.kt:253 | 循环 | delay(2000) |
| ui/screens/terminal/ConsoleKeyBar.kt:282 | 循环 | delay(REPEAT_INTERVAL_MS) |
| ui/voice/SpeechControls.kt:272 | 循环 | 需跟踪调用者 |
| ui/voice/SpeechControls.kt:377 | 循环 | 需跟踪调用者 |
| ui/voice/SpeechControls.kt:406 | 循环 | 需跟踪调用者 |
| ui/voice/SpeechControls.kt:451 | 循环 | 需跟踪调用者 |
| ui/voice/SpeechControls.kt:737 | 循环 | 需跟踪调用者 |
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B7 冻结 v40 结构并验证升级回滚 — 部分

- 提交 [c5e8ba6](https://github.com/Lmin2419/eta-background/commit/c5e8ba6fcc1f23f33342a781bb52478c86d5c945)
- 开启 schema 导出。用外部 Gradle init 脚本给 Room 指定输出目录，KSP 通过，21 张表，v40 identityHash 与起点一致。app/schemas 放 KSP 快照，按表换行，JSON 解析后逐字段相等。
- EtaDatabaseMigrationTest 在原 v6 夹具上先升至 39，再模拟升 40 时磁盘满，检查回滚、旧行和重新打开。定向测试启动，未完成每档数据、系统中断与恢复提示验收。
- 留给合并：G 线 app/build.gradle.kts 配置 room.schemaLocation，B 不动构建脚本。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B5-fix 为公式回退用例提供 Android 日志环境 — 部分

- 提交 [5bc786c](https://github.com/Lmin2419/eta-background/commit/5bc786c7d7c1a7e7d09b3a6ac305f42bdd6f6dec)
- 定向测试首轮 13 条，数据库链与回滚等 12 条通过。PlainTailTest 在公式回退调用 Log.w 时无 Android 环境，按同包 MarkdownMathTest 启用 Robolectric 36，原有断言一个不减。复跑已启动。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B1-seek 按行号限定孤儿清理的实际扫描范围 — 部分

- 提交 [5242528](https://github.com/Lmin2419/eta-background/commit/5242528e1a9c22293d6d149e8e99867f13679d4a)
- 原 SQL 的 EXPLAIN 显示 MULTI-INDEX OR，每一批都可能重扫整个 owner_table 索引。外层限定 INTEGER PRIMARY KEY 范围，所属表仍按主键逐个核对。新增查询计划测试。额外的 app/src/test/python/benchmark_chunk_sweep.py 是 B 线独立压力夹具，读取导出的 v40 DDL，只写临时合成库。
- Linux SQLite WAL，5000 次运行、2 GiB 文本，模拟 4000 次完成导入后删除所属行，另一路每 20ms 写探针并读保留行。每批 32 行清理 113.56s → 51.00s，并发读写 p99 203.58ms → 55.72ms，峰值 RSS 15232 KiB。实跑提交内脚本再测 42.46s、29.64ms、14976 KiB。两次保留 1000 项共 26215 块，按行号顺序内容校验一致。空闲页留待复用。仅缩成 8 行时耗时 444.60s，弃用。
- 同机重载下旧 SQL 探针 p99 曾到 2411ms，单次测量有波动。上述是宿主合成数据，连续执行 4096 批，不含 JobScheduler 空闲等待，不代表真机端到端或 Android 进程峰值。留给合并继续检查停止/续扫及界面延时。
- 上轮 [完整 CI](https://github.com/Lmin2419/eta-background/actions/runs/51529612086) 3939 条、跳过 6、失败 0，巡检 11 组通过。上轮本地定向复测 13/13。本次编译及约束 256 MiB 测试堆下 ChunkMaintenanceTest、LargeHistoryPageTest、IdlePolicyTest 共 5/5 通过，含 5 万消息末条 5 MiB。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B2-pressure 受限堆验证 200 MiB 往返、全局查找和三千条任务 — 部分

- 提交 [ba9baf8](https://github.com/Lmin2419/eta-background/commit/ba9baf829897cf9bff4fc2ff5821cba3e1c46063)
- 新增 BoundedDataPathsTest，使用独立库并调用正式 loadCompletedTasks、EtaBackupRepository 和 ConversationSearchRepository。200 条各约 1 MiB，导出 209840569 字节，删掉测试消息后重新导入，逐条比较 ID、排序和全文，再查跨分块关键词和不匹配词。3000 个任务取最新 20 个，核对顺序。
- JDK 25 + Robolectric 以 -Xmx256m、ETA_LARGE_FIXTURE=1 实跑，2/2 通过（133.212 秒）。堆上限不是整个进程的 RSS。常规 CI 同一验证用 2 条，压力复测设上面环境变量并限制 Test 堆。上一轮 [Linux CI](https://github.com/Lmin2419/eta-background/actions/runs/51540939599/job/159289484709) 3940 项、失败 0、跳过 6，Lint 0 错误。未改其他线的页面和备份实现。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B7-every 从历史库每一档独立升级并检查可见数据 — 部分

- 提交 [de013f5](https://github.com/Lmin2419/eta-background/commit/de013f5781ebf14b99d3507f5d15d66032abe7f0)
- 从 v6 非空夹具生成 34 个独立起点，分别关闭磁盘文件后从 v6–v39 进入生产 Room 构造器升到 v40。核对每版自己的标题标记、消息与会话关联、服务商、模型 ID 与顺序、quick_check 和外键。复用磁盘满测试的旧库构造链，原断言未改。没有修改数据结构或版本号。
- 首次新增断言预期 3 个模型，实得 2 个。核对生产迁移明确删除空白 model_id，原有测试也要求只保留 built-in、manual，改成逐一核对有效模型和顺序。重新编译，本地 JUnit + Robolectric 7/7，29.485 秒。上次 [B 分支 CI](https://github.com/Lmin2419/eta-background/actions/runs/51544780122) 3942 条、0 错误、0 失败、6 跳过，巡检通过。
- 合成的历史库不能覆盖所有历史用户数据。实际升级中途杀进程及恢复界面仍要单独确认。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。

### B1-resume 充电空闲清理分批续扫，失去约束时保存进度 — 部分

- 提交 [18018b6](https://github.com/Lmin2419/eta-background/commit/18018b6dbe019a0e3e30b3e1709f01e8c2e25e00)
- 旧作业 400ms 到时也调用 jobFinished(false)，大库清到一半可能长时间没有后续机会。现在每个时间片只读 rowid，取消时保留最后一个完成页，超时则向系统请求下一个充电空闲时段。只有到表尾才清零，不设置周期任务或唤醒锁。停止时只在充电或空闲约束变化时申请续作。
- 本地编译并以 JUnit 跑 ChunkMaintenanceTest、IdlePolicyTest，6/6 通过，18.609 秒。70 个孤儿分块模拟片末依次剩下 38、6、0，下一片确认结束；取消后仍保存第一批位置。未导入、可见和未知归属的保留断言继续通过。真机仍需验证 JobScheduler 实际调度及待机功耗。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。
