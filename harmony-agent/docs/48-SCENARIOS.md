# 48 号场景索引

按 40 号逐项对照。只给出相关场景名，包含各候选线的文件。查找范围为 tests/ui、tests/pang 和 tests/device。未改原验收表。

“首页”表示从 FoundationPreview 起步的脚本。带 devicePage 的独立预览在设备启动时映射到正式首页，仍在其他入口列中登记。独立夹具或安装版脚本另列。重启列只记录文件内显式的 restart 步骤。一个文件可能只测到某条的入口或设置，例如语音服务页不能证明录音或播报成功。表内所有条目均待装机逐项核对成功、取消、故障、重启后的状态，不能由脚本名推断通过。

| 项 | 功能 | 首页场景 | 其他入口或安装版 | 含重启的文件 |
|---|---|---|---|---|
| A1 | 首页、底栏四格、侧栏 | `01-home`、`30-pang-local-hub-tabs`、`50-pang41-sidebar-history`、`shell48-navigation-reopen-in-app` | — | `shell48-navigation-reopen-in-app` |
| A2 | 会话列表：搜索、置顶、重命名、归档、删除 | `38-pang-conversation-management`、`50-pang41-sidebar-history`、`shell48-history-reopen-in-app` | — | `shell48-history-reopen-in-app` |
| A3 | 流式回复、停止和断线保留 | `03-compose-send`、`15-stop`、`88-pang-home-stop-before-complete`、`89-pang-home-broken-after-thinking` | `61-pang-partial-disconnect` | `88-pang-home-stop-before-complete`、`89-pang-home-broken-after-thinking` |
| A4 | Markdown 表格、代码、公式、链接 | `82-pang-home-table-copy`、`83-pang-home-code-copy`、`84-pang-home-math-copy`、`85-pang-home-link-confirm` | `54-pang-code-viewport`、`62-pang-markdown-link-confirm`、`63-pang-math-operator-spacing` | `82-pang-home-table-copy`、`83-pang-home-code-copy`、`84-pang-home-math-copy`、`85-pang-home-link-confirm` |
| A5 | 思考和工具过程折叠卡 | `64-pang-chat-tool`、`86-pang-home-thinking-reopen`、`87-pang-home-tool-reopen`、`91-pang-home-read-work` | `52-pang-recorded-thinking` | `86-pang-home-thinking-reopen`、`87-pang-home-tool-reopen`、`91-pang-home-read-work` |
| A6 | 排队、插话、改了重发、重新生成、删除 | `14-message-actions`、`76-pang-chat-selection-system`、`78-pang-chat-delete-user`、`79-pang-chat-delete-assistant`、`70-pang-message-revision`、`shell48-bubble-selection-in-app`、`95-pang-home-reply-text`、`99-pang-home-answer-menu` | `51-pang-queue`、`55-pang-queue-explicit-draft`、`80-pang-chat-delete-retry`、`81-pang-chat-delete-unmapped` | `78-pang-chat-delete-user`、`79-pang-chat-delete-assistant`、`80-pang-chat-delete-retry`、`81-pang-chat-delete-unmapped`、`70-pang-message-revision`、`shell48-bubble-selection-in-app`、`95-pang-home-reply-text`、`99-pang-home-answer-menu` |
| A7 | 附件：图片、文件、拍照 | `65-pang-attachments`、`data48-attachment-in-app` | `upgrade-attachments` | `data48-attachment-in-app`、`upgrade-attachments` |
| A8 | 切后台继续回复 | `shell48-background-reply-in-app` | — | `shell48-background-reply-in-app` |
| A9 | 杀掉重开不丢 | `88-pang-home-stop-before-complete`、`89-pang-home-broken-after-thinking` | `restart-keeps-chat`、`old-1500-paragraphs`、`upgrade-keeps-old-chats` | `restart-keeps-chat`、`upgrade-keeps-old-chats`、`88-pang-home-stop-before-complete`、`89-pang-home-broken-after-thinking` |
| A10 | 自动起标题 | `shell48-title-in-app`、`90-pang-home-title-picker` | `66-pang-conversation-title` | `shell48-title-in-app`、`90-pang-home-title-picker` |
| A11 | 上下文压缩和用量 | `67-pang-compact`、`96-pang-home-compaction-reopen` | `56-pang-context-ring`、`compaction-settings-in-app-preview` | `96-pang-home-compaction-reopen` |
| A12 | 每轮统计 | `44-pang-message-usage`、`43-pang-known-usage`、`model48-usage-history-in-app` | — | `model48-usage-history-in-app` |
| A13 | 项目分组 | `project-compose-in-app-preview`、`project-order-in-app-preview`、`library48-project-reopen-in-app` | — | `library48-project-reopen-in-app` |
| A14 | 记忆 | — | `42-pang-local-memory`、`memory-in-app-preview`、`memory-seeded-lifecycle-preview`、`library48-memory-save-in-app` | `library48-memory-save-in-app` |
| A15 | 角色 | — | `character-in-app-preview`、`character-favorite-in-app-preview`、`library48-character-notes-in-app` | `library48-character-notes-in-app` |
| B1 | 服务商增删改和排序 | `08-providers`、`09-provider-edit`、`29-provider-order`、`shell48-default-model-in-app` | — | `shell48-default-model-in-app` |
| B2 | 四种协议 | `model48-protocols-in-app` | — | `model48-protocols-in-app` |
| B3 | 内置服务商、官方目录、社区目录 | `model48-catalog-in-app` | `model41-catalog-preview`、`model41-provider-cover` | `model48-catalog-in-app` |
| B4 | 拉取模型、能力编辑、自定义请求头和请求体 | `model41-provider-detail-tabs`、`model48-custom-body-in-app` | — | `model48-custom-body-in-app` |
| B5 | 对话里换模型和思考强度 | `04-model-sheet`、`47-pang-model-sheet-reopen`、`model45-picker-in-app`、`model48-completion-review-in-app` | `model48-default-effort-in-app` | `model48-completion-review-in-app`、`model48-default-effort-in-app` |
| B6 | 模型预设 | `model41-presets-in-app`、`model43-preset-apply-in-app` | — | `model41-presets-in-app` |
| B7 | 重试和明确错误 | `model43-local-failure-notices`、`74-pang-chat-inline-retry`、`97-pang-home-rate-limit` | `71-pang-initial-retry` | `97-pang-home-rate-limit` |
| B8 | 密钥安全存储 | — | `98-pang-home-secure-profile` | `98-pang-home-secure-profile` |
| D1 | 任务中心 | `26-pang-local-task-center`、`task-history-in-app`、`task48-capsule-stop`、`task48-completed-history`、`task48-failed-history` | — | `task48-capsule-stop`、`task48-completed-history`、`task48-failed-history` |
| D2 | 通知进度、停止、完成、回到对话 | `33-pang-local-notice-preview` | `shell48-notice-settings-in-app` | `shell48-notice-settings-in-app` |
| D5 | 定时任务 | `task45-scheduled`、`task48-cancel-invalid-reopen`、`task48-switch-model` | — | `task48-cancel-invalid-reopen`、`task48-switch-model` |
| D6 | 应用内运行胶囊条 | `33-pang-local-notice-preview`、`task48-capsule-stop` | `51-pang-queue` | `task48-capsule-stop` |
| E1 | 配对连接和重连 | `desktop-setup`、`desktop48-manual` | `desktop48-forget` | `desktop-setup` |
| E2 | 会话列表、状态、已读同步 | — | `desktop-grouped-preview`、`desktop48-linked`、`desktop48-forget`、`desktop48-controls`、`desktop48-session-search`、`desktop48-session-actions` | — |
| E3 | 流式对话、工具详情、图片 | — | `desktop48-linked` | — |
| E4 | 发消息、新建对话 | — | `desktop48-compose` | — |
| E5 | 审批 | — | `desktop48-linked`、`desktop48-session-search` | — |
| E6 | 权限预设、计划模式、目标、后台任务 | — | `desktop48-linked`、`desktop48-controls`、`desktop48-goals`、`desktop48-board` | — |
| E7 | 电脑定时任务和团队看板 | — | `desktop48-linked`、`desktop48-controls`、`desktop48-schedule-life`、`desktop48-schedule-offline`、`desktop48-board`、`desktop48-schedule-rules`、`desktop-schedule-weekdays` | — |
| E8 | 浏览文件、上下文明细、耗时 | — | `desktop48-inspect` | — |
| F1 | 联网搜索、读网页 | `tools45-web`、`64-pang-chat-tool`、`tools48-capabilities`、`tools48-switch-touch`、`tools48-web-browser-restart` | — | `tools48-web-browser-restart` |
| F2 | 应用内浏览器 | `tools45-browser`、`tools48-browser-companion`、`tools48-browser-back`、`tools48-web-browser-restart` | — | `tools48-web-browser-restart` |
| F3 | MCP（含登录授权） | `tools45-mcp`、`tools48-mcp-confirm`、`tools48-mcp-client-restart` | `tools48-mcp-saved`、`tools48-mcp-refresh`、`tools48-mcp-add` | `tools48-mcp-client-restart` |
| F4 | Skills | `tools44-bundled-skills-in-app`、`tools48-skill-link`、`tools48-skills-restart` | — | `tools48-skills-restart` |
| F5 | 子代理 | `tools45-subagents`、`tools48-subagents-restart`、`shell48-subagent-choices` | — | `tools48-subagents-restart`、`shell48-subagent-choices` |
| F6 | 应用自己目录内工作区文件 | `tools45-workspace`、`tools48-workspace-full`、`tools48-file-restart` | — | `tools48-file-restart` |
| F7 | 读PDF和Office | `68-pang-document-pages`、`70-pang-attachment-citation`、`media48-word-pages-in-app` | — | `media48-word-pages-in-app` |
| F8 | 画图和图库 | `data48-image-settings-in-app`、`image-settings` | — | `data48-image-settings-in-app` |
| F9 | 系统允许的设备状态 | `shell48-status-check-in-app` | — | `shell48-status-check-in-app` |
| F10 | 日历 | `shell48-calendar-cancel-in-app`、`shell48-calendar-invalid-in-app` | — | `shell48-calendar-cancel-in-app`、`shell48-calendar-invalid-in-app` |
| F11 | 提醒 | — | `task48-personal-device-draft`、`task48-personal-in-app` | `task48-personal-device-draft` |
| F12 | 本机提供MCP服务 | `tools45-local-mcp`、`tools48-mcp-confirm`、`tools48-mcp-host-restart` | — | `tools48-mcp-host-restart` |
| G1 | 语音输入 | `media45-speech-settings`、`media48-oss-in-app`、`media48-oss-fields-in-app` | — | `media48-oss-in-app`、`media48-oss-fields-in-app` |
| G2 | 朗读 | `media45-speech-settings`、`media48-voice-read-in-app` | — | `media48-voice-read-in-app` |
| G3 | 连续对话 | `media45-speech-settings`、`media48-voice-read-in-app` | — | `media48-voice-read-in-app` |
| G4 | 系统自带识别和朗读 | `media45-speech-settings`、`media48-voice-read-in-app` | — | `media48-voice-read-in-app` |
| H1 | 图表、网页、表格预览 | `47-pang-web-artifact`、`47-pang-svg-artifact`、`data48-web-reopen-in-app`、`data48-svg-reopen-in-app` | — | `data48-web-reopen-in-app`、`data48-svg-reopen-in-app` |
| H2 | 成品库 | `data48-gallery-in-app`、`58-pang41-existing-gallery-full` | — | `data48-gallery-in-app` |
| H3 | 长图、导出Markdown | `69-pang-long-image-output`、`data48-markdown-in-app`、`data48-long-image-in-app`、`76-pang-chat-selection-system`、`99-pang-home-answer-menu` | `73-pang-chat-selection-copy`、`75-pang-chat-copy-unavailable`、`77-pang-chat-selection-share` | `data48-markdown-in-app`、`data48-long-image-in-app`、`99-pang-home-answer-menu` |
| H4 | 导入ChatGPT、Claude记录 | `31-local-import-entry`、`data48-import-check-in-app` | — | `data48-import-check-in-app` |
| H5 | 备份恢复及安卓PANG备份 | `41-pang-backup-inventory-entry`、`65-pang-backup-password`、`data48-backup-in-app` | — | `data48-backup-in-app` |
| H6 | 用量页 | `36-pang-local-usage`、`43-pang-known-usage`、`model48-usage-history-in-app` | — | `model48-usage-history-in-app` |
| I1 | 两层设置与搜索 | `23-pang-settings-search`、`49-pang41-settings-categories`、`shell48-settings-search-in-app`、`shell48-navigation-reopen-in-app` | `settings-every-category` | `shell48-navigation-reopen-in-app` |
| I2 | 深浅色、字体大小 | `07-appearance`、`35-pang-interface-scale-state`、`shell48-appearance-in-app` | — | `shell48-appearance-in-app` |
| I3 | 权限与连接页、上手引导 | `shell45-onboarding` | `shell48-notice-settings-in-app` | `shell48-notice-settings-in-app` |
| I5 | 本地诊断、复制报告、连续崩溃安全模式 | `34-pang-local-diagnostics`、`shell48-report-reopen-in-app` | — | `shell48-report-reopen-in-app` |
| I6 | 简体、繁体、英文 | `shell48-language-in-app` | `62-pang-language-regional-selection` | `shell48-language-in-app` |
| I7 | 折叠屏内外屏、大字体 | `92-pang-home-wide-title`、`93-pang-home-wide-edit`、`94-pang-home-wide-long`、`task48-workspace` | `63-pang-adaptive-workspace-candidate`、`64-pang-adaptive-workspace-settings-route` | `92-pang-home-wide-title`、`93-pang-home-wide-edit`、`94-pang-home-wide-long` |
| I8 | 桌面卡片和图标快捷方式 | — | `shell48-launcher-in-app` | `shell48-launcher-in-app` |
| I9 | 从别的应用分享进来 | — | `shell48-share-in-app` | `shell48-share-in-app` |

## 核对云端每一步

取完整运行对应的代码和 5 份预览分片日志，每份以数字任务号命名并使用 .log 后缀。运行下列命令。检查只读，不会补跑或改写场景。

```sh
python3 -B scripts/ui-preview/test-verify-cloud-steps.py
python3 -B scripts/ui-preview/verify-cloud-steps.py . 日志目录 核对结果.csv
```

检查脚本读取该版本的分片计划，核对场景全集、分片归属、每条 PASS 的原编号、动作、参数和顺序。发现缺失、重复或混用另一版的步骤就报错。若有原生崩溃重试，须单独核对故障日志，不把两次尝试拼成一次成功。输出只含文件、摘要、入口、任务号和步骤数。

| 提交 | 云端全量运行 | 场景数 | 逐步吻合 | 未在预览执行的设备步骤 | 其中设备专用重启 |
|---|---|---:|---:|---:|---:|
| bd6637025 | [集成](https://github.com/Lmin2419/eta-background/actions/runs/52297011154) | 228 | 9053 | 281 | 60 |
| bd6637025 | [主线](https://github.com/Lmin2419/eta-background/actions/runs/52300712254) | 228 | 9053 | 281 | 60 |

上述两次核对针对同一版本。149 个场景以 FoundationPreview 启动，其他 79 个用不同入口。后续提交新加的场景须另取日志。安装版三个对话重启冒烟轮次不能替代场景中的 60 个重启指令，也不覆盖 tests/device 目录。正常、取消、失败是否符合安卓仍须逐项复核。
