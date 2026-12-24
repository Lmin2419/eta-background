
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
