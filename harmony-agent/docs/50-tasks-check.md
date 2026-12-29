# 任务、定时和有关设置的第二遍验收

按安卓 bc970716 的按钮、回调和仓库逐项复核。下文“重进”指返回再打开，“冷启动”指关停应用重开。预览器没有手机网络或真实授权界面，设备步骤另列。

## ScheduledTaskEditorScreen.kt 和 ScheduledTaskEvents.kt 的 Wi-Fi 触发

- 首页 → 任务 → 定时任务 → 新建 → 触发方式 → Wi-Fi。选项先说明用途，点击“填入当前 Wi-Fi”才读取当前网络。手填不读取。首次打开、任务停用、退到后台都不订阅连接，重新进入前台只为启用的任务订阅新连接。
- 名称、间隔、上次触发时间存入本机数据库 pang_scheduled_tasks。空名称不允许保存。未连接、拒绝读取、不支持、系统故障分开提示，手填不被迟到的返回值覆盖。停用后丢弃旧回调。诊断只记阶段，其他网络名不入库。GET_WIFI_INFO 是系统静态授权，未请求定位或其他权限。
- 本地通过任务单测 102 项，含 wifiSchedule50、scheduleDelivery49。任务组 missing-rows.py 仍为零。SDK 26 检查无错误，task49-wifi-editor 从首页到重进编辑器通过。真机需按场景冷启动，切 Wi-Fi 验证间隔、退后台和熄屏。前台之外不执行，未将此项计为真机通过。

## CommonTasksScreen.kt、CommonTaskRepository.kt 和 CommonTaskShortcuts.kt

- 首页 → 任务 → 常用。空时从正文新建，有内容时从顶栏新建。点卡片编辑，点管理或长按打开操作。旧版点击管理时只刷新列表行，未生成 Menu。绑定具名菜单并保存点选行的版本后，编辑、复制为新任务、删除确认和取消都沿该行执行。安卓的逐条固定快捷方式在鸿蒙普通应用上不可用，图标长按仍能进入常用任务列表。
- 保存到 task_templates，复制保留原指令和是否询问参数，另起 ID。复核安卓限制为 64 条、名称 60 字符、指令 8000 字符、文件 2 MiB。空名称或指令不能保存。写入失败保留原稿，旧版本编辑和删除提示冲突。读入损坏只能重试，不以空列表覆盖。
- 同一 SDK 先在 task49-saved-menu 第 18 步和 task49-saved 第 20 步重现点击无响应。修复后原两条 38、32 步通过，覆盖复制另存、重进、取消删除和实际发送。savedTasks49 测过删除确认后重建仓库、读写故障与冲突。长按和设备冷启动仍待真机。

## TaskParameterDialog.kt

- 新建常用任务并打开“运行时询问参数”，实际输入带两组双花括号的模板，保存、运行。只填一个参数仍不能确认。取消后再进，模板保留，先前输入的临时值已清空。
- 每次从 task_templates 读取指定版本的模板。值只用于本次展开，不回写模板。参数总长度和展开后长度均按安卓 8000 字符限制。确认后新建对话并提交展开的正文。单测检查旧草稿保留、同名参数复用、过长及失效版本。
- 新增 task50-parameters，从正式首页到聊天记录实际出现 review news for family。本地 44 步中预览器执行 41 步，另 3 步是设备冷启动、等待和进入任务，未跑。为预览器补了 SDK 键码 2059、2060 的 Shift 组合，保留原断言。预览分组检查 12 项通过。

## ScheduledTasksScreen.kt、ScheduledTaskDetailScreen.kt、ScheduledTaskUiFormatting.kt

- 从首页打开定时任务。加号、新建提示、快速开始都进编辑，点任务进详情，可启停、修改、试跑、停止、清空记事、查看记录和删除。清空记事和删除任务各有确认。失败时旧值保留。停止只打断本次；清空记事不改计划。通知只能提醒，模型只在应用前台执行。
- 对照安卓 ScheduledTaskRepository、ScheduledTaskEditorScreen 和 ScheduledTaskModels，保留每个任务最近 100 次运行、名称 80、指令 8000、Cron 120、Wi-Fi 名称 64、记事 16000 字符。详情页按安卓展示记事前 1200 字符，清空时清整条。运行摘要和完整输出分开处理；内容相同只存一份。
- task48-cancel-invalid-reopen、task48-switch-model、task48-weekly、task49-preset-editor、task49-run-archive 包含正式入口及设备重开路线。单测重建数据库检查专属会话续写、隔离归档、不覆盖当前对话、权限拒绝、发送中停止、计时与链式约束。待设备复核通知与运行中止。

## 系统服务异常

| 入口与实现 | 首次与空值 | 拒绝、故障和恢复 |
| --- | --- | --- |
| ScheduledEnvironment.ets | 首访只写一次提示，读取偏好失败同一进程也不重复显示。只有开启通知投递、运行进度或系统提醒时才询问权限。 | 系统拒绝引导去设置；查询失败显示未知，回到前台重读。进度通知同步报错仍执行任务，结果通知失败不回滚运行记录。 |
| ScheduledEnvironment.ets 充电 | 不打开“仅充电”不查电量，手动运行不受此条件限制。 | 未知、空值、接口异常和明确未充电分别记为无法确认或未在充电，均不触发自动运行；重开后可看原因。 |
| ScheduledReminder.ets | 只列本应用的个人日历提醒。无提醒给空状态；非法日期、过期、无有效系统编号不显示成功。 | 自动重排不申请授权。用户新建可发起一次授权，结束后重查。关闭通知、服务不可用和系统拒绝创建分别提示。撤销前核对内容和时间。 |
| PrivateNotification.ets | 默认只给公开标题。锁屏状态未知或读取失败时不显示正文。 | API 23 以上解锁时私密通知禁止锁屏显示；旧版用公开提示。授权和锁屏行为均待真机。 |
| AppUpdates.ets | 只在点击检查更新时联网，按安卓只读最近 10 个发布条目，过滤草稿、其他平台和插件。 | 当前版本无效、网络中断、响应损坏与暂时没有鸿蒙安装包分开处理。未自动安装。 |
| TaskEvidenceDevice.ets、TaskStorageDevice.ets | 检查应用私有目录，缺失和空目录可作为空状态。选择照片才打开系统选择器。 | 读取受阻显示重试；局部扫描失败不能批量清除。写入失败或中断保留原有记录，清理不完整复查剩余大小。文件选择、打开和拒绝由真机确认。 |
| StartupGuard.ets | 首次运行没有异常标记不提示。异常恢复只读取本机记录。 | 短暂写失败仍尝试清除启动标记，安全模式已处理的异常不再叠加提示。 |

新增 scheduledPlatform50 检查首次访问失败、前台恢复重查、通知服务异常、拒绝、充电未知、未充电、手动执行和系统提醒空结果。本地任务组 106 项通过，其中本表相关专项 24 项，未将设备行为计作通过。

## 其他安卓源文件的按钮和数据去向

| 安卓文件 | 操作和重开 | 失败入口与检查范围 |
| --- | --- | --- |
| TasksScreen.kt、TaskAccessibility.kt | 首页任务区切换进行中、常用、已完成。进行中可继续对话或停止；历史读取实际会话和执行记录。 | task48-capsule-stop、task48-failed-history、task48-completed-history 从首页检查停止、异常、重进及重试。 |
| TaskCompletionCard.kt、TaskEvidenceContent.kt | 完成工具对话后展开结果，保存为常用、转成每日计划、查看本次证据。常用写 task_templates，计划需确认保存，证据写 task_evidence。 | task49-completion，taskEvidence49 检查副本、清理、覆盖写失败、跨会话隔离和敏感内容过滤。 |
| TaskEvidenceStorageScreen.kt | 设置 → 存储管理，点类别查看或清理。清理需要确认，取消不删。 | task49-storage、task49-storage-dark、storage49，覆盖部分读取与清理失败。 |
| TaskLockScreenSettings.kt、PrivateNotification.kt | 设置内修改锁屏内容和通知档位，设置与本地运行提示独立保存。 | task49-lock，privateNotification49，锁屏实际显示待真机。 |
| SettingsScreen.kt、SettingsGroup.kt | 从首页设置分组进入模型、对话、工具、任务、关于。常亮写 task_keep_screen_mode，运行提示写 task_visibility，完成通知写 chat_notice_enabled。对话重开策略和过程折叠用实际运行偏好。 | task49-runtime、task49-run-indicators、task49-settings-rows、task49-update。普通鸿蒙应用无 Android 引擎、无障碍及系统按钮增强。 |
| WebToolsSettingsStore.kt、WebToolsSettingsScreen.kt | 联网总开关、搜索来源和自定义端点写 tools_settings，密钥用系统安全存储。关闭总开关不清除子选项。 | task49-web-tools、task49-browser-group、webSettingsStore49，检查字段错误、空密钥复用条件、并发写和读失败后禁止覆盖。 |
| AgentToolsScreen.kt、ToolCard.kt | 点工具卡进入实际联网页、模型服务、图片或权限页。查看和撤销已有提醒不需先开通知。 | task49-tool-actions、toolCard49；无对应服务时不跳空页面。 |
| AgentAppRoot.kt、AppUpdateChecker.kt | 启动恢复草稿、异常提示跳转本机诊断，关于页检查更新。 | task49-startup-notice、startup49、startupNotice49、appUpdates49。无历史时不覆盖已有草稿。 |
| BackgroundReadiness.kt、PermissionHealthCard.kt、OverlayPermissionSettings.kt | 只保留当前应用真实可用的权限状态和系统通知入口。 | 前台之外不保证执行。未申请悬浮窗、后台常驻、操作手机或其他附加权限。 |

## PermissionHealthScreen.kt、PermissionHealthStore.kt 和 SettingsPermissions.ets

- 首页 → 会话历史 → 设置 → 权限与安全 → 权限健康。分别查询通知、麦克风。首次只读，不弹授权。按系统实际返回显示状态。拿不到应用信息、授权结果为空、系统故障时保留可读项，用重试按钮重新查询。返回前台和重新进入都重读，不把授权写入本地偏好。
- 麦克风只在用户点它时申请。拒绝后说明下次点击会打开系统授权设置。空结果和请求异常均不会自行拉起设置。通知状态和会话完成通知开关分开，点击系统入口返回后再次读取。未增加权限。
- permissionStatus50 单测覆盖拒绝、再点、同意、意外返回值和异常。task50-permissions 从正式首页进入，SDK 24 步通过，包括首次状态查询失败、重读、申请失败、重进清除旧错误。真机另测拒绝后再次点、设置中撤销、重新授权和杀进程后重开。

## ScheduledTaskEditorScreen.kt 的接续和触发方式

- 在任务 → 定时任务里从“每日晚间简报”创建首项，再新建第二项接续它。选择后一度出现内容已变、行尾仍写“每天”或“不接”的问题。现在两处都直接跟随当前编辑值刷新，保存时一并写入 pang_scheduled_tasks，重进读取实际后继任务。
- 若 A 已接 B，给 B 接 A 会提示“不能让任务循环执行”。取消接续后可以正常保存。删除后继时清空引用。保持安卓最多五步的接续规则。
- task50-chain 从首页走完 60 步。task49-wifi-editor 49 步确认空名称报错、系统无法读取后手填、选择间隔、保存重进、两次核对行尾。task49-preset-editor 44 步和 shell49-settings-summary 原场景也通过。冷启动步骤由安装包运行。

## 以安卓“每日晚间简报”比对编辑器

- Android scheduled-editor-wifi-zh-light-picker 与 SDK 411vp、2 倍密度对照。去掉安卓上方 56dp 系统空白，网络输入框起点均为 527.5dp，均高 57dp。原版鸿蒙“间隔”值纵坐标约 720.5dp，修复后 749.5dp，安卓文字约 749dp。运行时间卡片对比高度 365.5dp 和 365dp。补回当前网络和间隔两行前导图标。用途行解释鸿蒙仅前台可触发，不提供安卓后台定位入口。
- 300vp、411vp、780vp、深色、字号 2 倍各采集任务入口、定时列表、模板、时间选择器、触发方式选择、Wi-Fi 和错误七种状态。菜单是系统控件，任务主页、通知健康提示等因系统能力不同内容有差异。现有安卓素材未提供所有尺寸和语言的相同页面。未把不同内容、大字自动折行或系统弹层判作 2dp 已验收。
- 设备检查从首页依次切换模板和 Wi-Fi，填入、清空、长按输入、退回重进。确认标题和间隔及时更新，输入框有无内容高度不变，错误提示可关。未验证手机实装的软键盘和屏幕折叠。

## 权限健康的已开好分组

- 与安卓 PermissionHealthScreen.kt 一样，进入时只展开未开的项目。点“已开好”才展开已获权限。系统项状态未知时不显示错误的统计数量。授权状态由系统分别提供，页面展开状态只在当前页保留。通知管理与会话完成提醒仍为两个独立动作。
- task50-grant 用提醒预览宿主仅模拟系统授权回复，首页、设置、授权按钮、再次打开、状态统计和分组均为正式组件。SDK 37 步通过，从首次未授权、拒绝麦克风、再次操作、展开查看到开通知、重进、撤销。task50-permissions 的设备分支在干净安装未授权时检查冷启动读回；实际拒绝和再次允许由设备用户选择。
- 本轮任务组本地 108 项通过，预览分片自检 12 项通过。系统开关、麦克风和通知系统弹窗的真机结果仍待核对。
