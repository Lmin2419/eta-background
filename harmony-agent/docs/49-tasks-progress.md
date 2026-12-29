# 任务和定时

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| ScheduledTaskEditorScreen.kt | 46 → 0 | 8e1c1b3a4（共用日期时间控件基于电脑线 a6ae62719，合入 d93ab8cf0） | task49-preset-editor、task49-wifi-editor、task48-weekly、task48-switch-model、task48-cancel-invalid-reopen、task45-scheduled | 仅前台订阅 Wi-Fi 新连接，系统通知订阅需 system_basic，手机操作和后台虚拟屏按约定排除。基础字号 411vp 截图按系统栏差值比对，任务名和指令位置误差 1.5vp。待真机网络切换、通知权限和锁屏。 |
| ScheduledTaskDetailScreen.kt | 25 → 0 | 255f059cc | task49-run-archive（44 步，试跑、点开归档继续聊天、再进历史、取消与确认删除）、task45-scheduled | 前台运行；系统不支持的设备操作项不显示。真机归档和实时长回复待复核。 |
| ScheduledTaskUiFormatting.kt | 17 → 0 | 255f059cc | 同一时间线的来源、完成、耗时和时间格式；scheduleDelivery49 的状态、清除和取消竞态 | 已接入任务详情，未单独移植无入口的辅助页。 |
| ScheduledTasksScreen.kt | 14 → 0 | e9856dd95（复用 70b88c262 的收紧标题，合入 faef80291） | task49-health 从首页进出、点击通知修复、预设保存和状态汇总，46 个任务测试通过。411vp 安卓首个预设 y=344.5，高 84；扣除系统栏后鸿蒙 y=289，高 84。 | 电量豁免和精确闹钟是 Android 专用授权，鸿蒙显示通知授权状态。通知系统跳转还需真机验证。 |
| TaskEvidenceStorageScreen.kt | 20 → 0 | 327d3a187（崩溃与启动记录来自 70b88c262） | task49-storage 和 task49-storage-dark 共 53 步，19 个专项测试。安卓 storage-cleanup-light 扣系统栏后分组 y=189、高 368，鸿蒙 y=189、高 367.5。 | 真机文件、通知及持久化失败仍待复核。任务证据只处理应用私有副本，待完成卡片接入。 |
| TasksScreen.kt | 4 → 0 | 37f28c956 | task49-saved、task-history-in-app、task48-capsule-stop 共 110 步，56 个任务单测通过。常用模板持久化、冲突校验、新会话提交，活动电脑会话按连接状态展示。 | 安卓示例手机操作的暂停与恢复按约定排除，保留当前聊天原有直接停止入口。411vp 分段高 44，标题与首项间距已收紧，待同状态截图复核。 |
| TaskParameterDialog.kt | 1 → 0 | 37f28c956 | 参数逐项填写，支持重复占位符、空值和超长检测。 | 仅普通聊天，不接入操作手机、自动执行或系统快捷方式。真机大字体与软键盘待复核。 |
| TaskAccessibility.kt | 1 → 0 | 37f28c956 | 区分当前会话、后台会话，停止后台会话先确认并重新核对正在运行的会话与任务。 | 屏幕朗读器需真机核听。 |
| TaskCompletionCard.kt | 9 → 0 | 5bdef4dfb | task49-completion 16 步、原 87-pang-home-tool-reopen 40 步与 61 个任务测试通过。只有真实工具轮次的终态才呈现，失败、停止和正常结束单独判定。 | 常用模板直接保存，每日任务进入编辑页等确认，记住做法须手动点选并沿用当前模型及工具授权。暂无相同内容的安卓截图可量。 |
| TaskEvidenceContent.kt | 8 → 0 | 5bdef4dfb | 同卡片及 taskEvidence49。单测覆盖完整写入的副本、编辑后原件、来源过滤、失败回滚、跨会话隔离与清理中选图。missing-rows.py 重扫任务和定时组剩 0。 | 仅收集成功工具结果，不录屏；截图由用户通过系统选择。文件和图片只按应用私有标识取回。文档选择、照片缩放、其他应用打开与设备持久化待真机跑通。 |
| CommonTaskShortcuts.kt | 1 → 0 | 92c3a18bb | 9 项入口与记录测试通过，从冷启动和前台进入常用任务列表，保留草稿，读库重试后按现有 ID 打开，删除或失效提示，不自动执行。 | 通过 ohos.ability.shortcuts 提供应用图标长按入口。API 26 的 shortcutManager 只支持读取和显隐静态条目，launcher 和 atomicService 都不支持普通应用固定、改名、停用单条动态图标。桌面长按显示待真机确认。 |
| notifications/PrivateNotification.kt | 1 → 0 | 473ff7191 | 三项通知内容隔离测试通过，覆盖 API 20–26、锁定状态未知、用户明确选择，公开通知不带任务名称或摘要。 | 系统不支持 Android 的双层通知。API 23 起未锁屏时用 notificationFlags.lockScreenEnabled 禁止私密正文在后续锁屏显示。旧版和锁定时只出现定时任务入口及解锁提示，真实通知栏需设备复核。 |
| notifications/TaskLockScreenSettings.kt | 2 → 0 | ffc9eaae5 | 23 项通知和运行测试通过。task49-lock 从首页到设置改值、返回重开、复原的 17 步通过。覆盖关掉详情时多条通知刷新失败、读库、写入失败、撤销、清除后不重发。 | 默认关闭，不因更改此项申请通知权限。开启后仅对普通对话展示标题和固定阶段，定时通知仍独立脱敏。遵循系统通知设置，需真机复核锁屏样式。 |
| SettingsScreen.kt 后台执行、通知和常亮 | 13 → 0（6 条手机操作排除） | 6f5a9131a / 2daf82612 | 从设置的手机任务入口切换常亮、打开系统通知设置、切换任务横幅并保留通知卡。38 项单测、SDK 类型和界面结构检查通过。搜索「后台执行」找到四行设置。 | 默认为前台和对话，所有任务档也覆盖定时任务，仅在 PANG 窗口可见时保持常亮。跟随系统息屏，不唤醒手机。完成、停止、失败保留原卡，横幅遵循选择、屏幕状态和当前会话。需真机核实系统能否展示。 |
| components/BackgroundReadiness.kt | 3 → 0（3 条排除） | 同提交 | 逐个核对 Android 引用。readinessItems 仅供 PermissionHealthCard 和 Stage5 测试。正式 AppRoot 和 PermissionHealthScreen 仅调用引擎诊断等手机操作逻辑。 | 无障碍代操作、悬浮层、Root 与 ADB 引擎不接。真实通知权限和任务通知开关已在原权限页和设置读取，回到窗口自动刷新。 |
| components/PermissionHealthCard.kt | 5 → 0（5 条排除） | 同提交 | 检查 app/src 引用，生产代码只有定义。Stage8LayoutTest 使用模拟权限状态渲染卡片。 | 不新增测试专用入口。正式权限页仍检查真实通知与麦克风授权，系统开关按点击打开，通知关闭或授权失败时保留可重试操作。 |
| SettingsScreen.kt 复测 | 0 | 1858cc5f3 | 直接在行回调构造图标会导致运行时异常，已拆成 Builder。29 步常亮和横幅、17 步锁屏详情、原 51 步系统通知权限全部通过。 | 使用原断言，保留 API 26 以下系统设置返回时刷新授权状态。 |
| screens/tools/WebToolsSettingsStore.kt | 10 → 0 | d6632869d | 9 项存储、配置和网页运行测试通过。验证各类错误、损坏记录、未保存修改、GET 参数、POST 模板和密钥轮换。 | 仅在选择 DeepSeek 服务且目标与模型服务相符时读取该模型现有密钥，运行时解析，不写入工具文档。延续鸿蒙 HTTPS 传输要求。 |
| screens/tools/WebToolsSettingsScreen.kt | 9 → 0 | ebce64d55 | 54 步配置、校验、保存重开和原 22 步网页入口通过。原场景首轮 Inspector 无响应，单独复跑全部断言通过。ArkTS 和资源检查通过。 | 无对应安卓截图，按源码侧边距 16、说明 32×8、表单 12 排列。安卓 Debian 与 Scrapling 安装提示替换为鸿蒙现有动态网页读取支持范围。 |
| 任务线预览登记修复 | 0 | 71c3325a2、3a0027385 | 锁屏场景曾借用外壳预览器，云检的任务线登记阶段拒绝。迁到已登记的任务预览器，并接入原通知模拟器。17 步锁屏、原 104 步提醒和 29 步常亮通过。 | 29 步首轮预览器拒绝第二次菜单点击，单独复跑通过。云上 52516484132 已绿，测试清单和断言均保留。 |
| screens/tools/AgentToolsScreen.kt | 1 → 0（安卓 Root 增强入口排除） | ae3dcb581 | 工具分类接入网页总开关。12 项运行与存储测试、25 步设置和原 38 步工具能力通过。关闭后拒绝搜索、网页读取和全部浏览器操作，保留每项开关和密钥。 | 按安卓 pages5/tools-light-after.png 调整标题和分段条。398dp 宽时区段顶 113、高 44，安卓、鸿蒙一致。移除安卓专属增强卡后分组行位置随 ToolCard 同步对齐。 |
| screens/tools/ToolCard.kt | 13 → 0（9 条平台排除） | 5fb6ca9b2 | 46 步新场景从首页打开搜索、读取、生图、权限、浏览器及分组授权，单项开关保持独立。7 个逻辑测试、原能力页 38 步、网页 22 步、分组 25 步及 ArkTS 检查通过。 | 安卓 398dp 外屏中 Root 卡及间隔占 78dp。扣除后权限提示顶 247、高 66，本端 247.5 与 66。只有创建系统提醒需要通知授权，列出和撤销仍可用。 |
| app/AgentAppRoot.kt 定时任务 | 1 → 0 | d103e34e1 | 21 个执行和归档测试、原 39 步从首页试跑、查看归档、返回再打开和删除通过。 | 删除归档后再点击该轮只提示无可查看对话，保留运行记录，不创建空会话。 |
| SettingsGroup.kt | 4 → 0（3 项排除） | 8a6c4494d | 首页经任务设置进入运行提示，选择顶部光条并返回重开。19 步新场景、原 29 步后台设置及 12 项检索和设置测试通过。 | 预览器只支持 ASCII 输入，中文与繁体检索由三语真实资源测试。原版已移除的界面主题、手机代操作安全及系统助手接管词条不建空入口。 |
| data/update/AppUpdateChecker.kt | 配套实现 | efbbaabc9 | 21 步关于页、更新对话框、取消和再次检查通过，单测覆盖新版、当前版本、无鸿蒙包、格式错误与离线。 | 读取安卓同一公开发布列表，实查最近 10 个版本均为 APK。仅对含已上传 PANG HAP 且链接与版本标签一致的发布引导用户到仓库，不后台安装。 |
| SettingsScreen.kt | 26 → 1（18 项已逐条标明，另 1 项由外壳负责） | b85f7fae0、5bd53cbf7 | 从首页进入对话设置，改为冷启动新对话、关掉完成折叠，返回检查模型与生图摘要，重开并实际发送工具对话，手动收起，49 步通过。17 项运行、搜索、快捷方式和草稿测试，原 87 场景 40 步、网页分组 25 步、更新 21 步、运行提示 20 步通过。 | 以 settings-cat-Conversation/Models/Tools-light 的 411dp 对照，去掉安卓截图顶部 56dp 示范栏后，首卡顶均 108.5，普通行 48、模型预设 64、过程开关 66，记忆组顶差 1.5。保留鸿蒙沙箱设置、实际模型能力和未授权状态。 |
| SettingsScreen.kt 关联 | 同上 | 108667052、98e784831 | 旧版分类可用性测试识别出运行提示依赖应单独声明，已按实际端口接入。更新弹窗取消一次在原生关闭动画结束前采样，未改原测试，完整复跑通过。 | 单线剩下的 layout_appearance_render_diagnostics_summary 由外壳 PangSettingsHome、RenderDiagnosticsOverlay 提供。保留 ColorOS、系统键和安卓无障碍增强限制，普通应用不申请这些权限。 |
| app/AgentAppRoot.kt 启动及设置 | 11 → 3（另 3 项见聊天线） | 22dd52ade | 28 项异常时间、系统启动和预设测试，SDK 检查与 10 步异常记录、29 步模型选择、49 步原设置和草稿预览通过。设置页联网开关高 51，生图设置行起点 300.5，与安卓对照图一致。 | 主进程新异常 72 小时内提示一次，查看到本机诊断；安全模式已接管时不叠加，打开无效最近会话不覆盖草稿。手机代操作提示和 Markdown 专用成功、失败消息逐条说明在 missing-rows-ok。聊天线 AgentTopBar 和 AgentChatInputBar 提供 hig_share_chat_failed、find_chat_messages 和 project_hub_input_placeholder。 |
| app/OverlayPermissionSettings.kt | 4 → 0（4 项平台差异） | 同提交 | 核对 SDK 26 @ohos.window.d.ts、PermissionDefinitions.json 和本包 module.json5。TYPE_FLOAT 要求 SYSTEM_FLOAT_WINDOW，system_basic 且采用 system_grant，本包没有相应系统预授权。 | 四条分别是安卓容器、安卓授权列表、应用详情与跳转失败兜底。原生普通签名 HAP 不能让用户在这些页面自行获得该授权，故不提供无效跳转。应用内助手由外壳线负责。 |
