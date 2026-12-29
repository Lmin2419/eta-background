# 49 · 角色、项目、记忆

| 安卓文件 | 缺口 | 提交 | 首页场景 | 范围与后续 |
| --- | --- | --- | --- | --- |
| CharacterWorldbookEditor.kt | 30 → 0 | 2d3db954d、9379214d4 | library49-worldbook-in-app、原有角色场景 | 编辑、次级词、禁用、滑删、触发与递归、快照、双路径备份恢复。原生预览 89 + 79 步、53 项功能断言通过。安卓无展开截图，按源码量了表单和卡片，公共行高另修。真机重启待验。云检 52479442666 的独立校验器无法解析 $book，改用受控属性回传编辑状态。输入后新增完整值断言，新预览 91 步，云检 52481922725 全绿。 |
| ProjectEditorSheet.kt | 28 → 0（23 条平台差异逐条说明） | fb338ac5a | library49-project-folder-in-app、library48-project-reopen-in-app | 主动选择目录、读权限留存与撤销、每轮重读 AGENTS.md / CLAUDE.md、附件从目录选取，无凭据导出。原生预览使用目录夹具；云检 52485099669 全绿。系统授权与重启仍待设备。 |
| ProjectEmptyChatState.kt | 1 → 0 | b6f24491c | library49-project-empty-in-app | 新对话显示项目名、目录、协作说明识别结果和失权提示，编辑取消返回原会话，文件按钮直接打开所选目录的附件选择器。原生预览走到第 55 步，39 项测试通过。按 41 号不提供 Linux 终端，系统选择器授权与重启仍待设备。 |
| ProjectsHubTab.kt | 1 → 0 | 629c0dc3c | library49-project-folder-in-app、project-compose-in-app-preview、project-order-in-app-preview | 恢复项目说明空态、项目目录与数量、最近对话时间、展开与归档管理。项目相关 21 项测试通过，原生预览对照源码 33 项位置与高度均在 2dp 内。 |
| DirectoryBrowserDialog.kt | 6 → 0（4 条平台差异逐条说明） | cc5f96e24 | library49-project-folder-in-app、library49-project-empty-in-app | 重新选择从当前已授权目录开始。对未授权目录，空列表和授权确认由系统选择器显示；无 Android Linux、Root 两种浏览路径。已跑目录、取消、失效、清除与重开流程，真实权限弹窗待设备。 |
| EtaControls.kt / EtaButton.kt / EtaPreferenceStyle.kt | 公共行高 | 本行所在提交 | 世界书、项目、设置首页和分类、搜索、外观、语音设置 | 双行设置项按 62dp 起排，按钮高至少 44dp，命中范围至少 48dp。世界书原生预览量 48 项，项目量 46 项，均在 2dp 内。内容换行后行高随字扩展。 |
