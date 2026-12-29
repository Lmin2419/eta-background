# 电脑

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| DesktopSchedulesScreen.kt | 5 → 0 | a6ae62719 | desktop48-schedule-details、life、rules、weekdays，另跑会话菜单和统计面板 | 云检 52478778302 已过。随后找到安卓 desk-schedule-detail-light 样例，按详情表格行距 6、列距 12、左列 32% 比对，实测偏差小于 1vp。待真插件。 |
| DesktopScheduleDraft.kt | 1 → 0 | beaddc068 | desktop49-schedule-reference（desk-schedules-light、desk-schedule-detail-light、desk-schedule-editor-weekly-light） | Android 样例日程、今天与跨月日期已走。鸿蒙原生面板标题、关闭按钮与状态栏仍有差异，待真机和插件。 |
| DesktopScheduleDraft.kt 回归 | 0 → 0 | 5e2a7c2ed | desktop48-schedule-life | 修复未收到下次排期时列表缺投递会话。原断言保留，复跑云检 52488267575 全过。 |
| DesktopSessionSheets.kt | 52 → 0 | f84115926 | desktop49-session-sheets（37 步，计算耗时和首字、打开子代理并返回、会话提醒、压缩和分支），75 个电脑单测，真实 dsh-bridge 回环 TLS | 实插件已测分支、/compact、空子代理列表及导出取数。系统文档保存、跨设备提醒与锁屏尚需真机。 |
| DesktopLinkSettingsSections.kt | 29 → 0 | 2a2c8593f | desktop49-link-options（32 步）、77 个桌面测试、真实 dsh-bridge 回环联调关闭同步、重开不连、恢复并核对插件元数据。 | 桌面通知请求仅在明确选择时发生。鸿蒙没有不可移除通知，安静与标准接系统槽位。运行提示先用连接状态开关，后续和外观页共用。安卓独立英语样例和嵌入设置的中文版尚不能逐像素比较。 |
| DesktopSessionsScreen.kt | 1 → 0 | 2a2c8593f | 同步关闭后从会话页重新启用，支持应用启动恢复。 | 等真机确认锁屏、挂起和通知跳转行为。 |
| DesktopBridgeSettingsScreen.kt | 8 → 0 | 3789a09b2（共用标题紧凑布局来自 70b88c262，tightTitleBottom 与任务线 37f28c956 一致） | desktop49-manual-setup、desktop48-manual、desktop49-link-options、desktop-setup；4 个配对单测。安卓 desktop-settings-light 扣系统栏后配对卡 y=117.5，高 138，鸿蒙 y=119，高 137.5。 | 仅相同端点与证书指纹可复用已保存的令牌。粘贴使用系统安全控件。已配对时按原测试保留直接重新配对及清除入口。真机粘贴、密码显隐待复核。 |
| DesktopQuestionSheet.kt | 11 → 0 | e1f42a4a2 | desktop49-question-sheet 37 步，80 个电脑测试通过。实插件 dsh-bridge 回环实测单选、多选、附言、跨会话保护及重复提交。按安卓测试内容对照 411vp 截图，首个选项 y=333，安卓 y=332，其他选项、计划输入和底部按钮 y 均一致。 | 已按截图收紧标题间距，系统底部面板圆角与安卓不同。超时后补答按插件 continued 投影实现，待真实 DSH 前台复核。 |
| DesktopFailureHint.kt | 12 → 0 | fd15b82f8 | desktop49-failure-hint 15 步与 4 项分类、限流误判、诊断遮盖、损坏默认预设测试通过。 | 用户点开详情后才能复制过滤后的诊断。安卓独立错误卡的重试入口随 DesktopInlineCards 接入，预设选择随 DesktopSessionControls 接入。 |
| DesktopSessionControls.kt | 20 → 0 | de02d5d1d | 真插件列出、拒绝失效预设、按指定预设创建，19 步选择及取消，63 步原权限与目标、59 步发送队列和 48 步看板预览通过。 | 逐项对 desktop-preset-dialog-light 的标题 656、两行 764/836，修正顶栏、抓手和行侧距。云端跟进编译与原场景。 |
| DesktopInlineCards.kt | 2 → 0 | 8d6a6ff1f | 真插件命令列表和执行、3 项单测、29 步斜杠命令/失败重试/停止与原错误详情 15 步通过。 | 限制只对齐安卓六个可见候选，保留全目录。仅宿主明确 unsupported 或 unknown-op 时依照原样重发，离线、换会话、已有新输入不重发。 |
| DesktopComponents.kt | 15 → 0 | 65972e586 | 4 项连接条刷新与断线测试，16 步连接、关闭、再启用预览通过。 | 失败消息优先显示可操作分类，未知错误不回显宿主原文。权限预设弹窗重测标题中心 655.5 vp，第二行中心 835 vp，与安卓差 1 vp 内。 |
| DesktopFileReferenceDialog.kt | 4 → 0 | dc3eb0d1c | 实插件 files.complete、2 项路径与会话草稿测试、31 步 UI 查无结果、打开目录、引用空格文件、返回重开再发送均通过。 | 按安卓进程内分会话存草稿，删除、忘记与切换主机清理。仅请求路径，不主动取文件内容。 |
| DesktopFilesSheet.kt | 1 → 0 | 6121249b5 | 7 项文件和媒体测试，20 步损坏 PDF 预览、返回与继续读文本通过。 | 图片和 PDF 解码失败区别于空文件，异步返回不覆盖已更换的文件。 |
| WorkflowRunCard.kt | 14 → 0 | 4e5222371 / 48d6bb2ae | 实插件 workflow 事件、2 项乱序分页/中断/后台运行单测，32 步预览折叠阶段、成员跳转和返回通过。 | 安卓 desktop-workflow-light 的三个卡片高 200.5、37.5、135.5，鸿蒙 201、38、137。正常完成的阶段默认折叠，保留原断言并先展开阶段再核验成员。 |
| DesktopDeskSheets.kt | 8 → 0 | 49cecc9e0 | 92 项电脑单测，23 步分段切换，原文件、统计、看板和目标权限场景均本机通过。 | 工作台支持团队状态、团队开关、上下文和耗时切换，正在运行的轮次结束后刷新。 |
| DesktopChatScreen.kt | 13 → 0 | d776fc8cb | 4 项重答、迁移与文件上限测试，真插件上传及原链路全过。32 步预览附件入口、编辑取消、重新回答、返回原会话并重开。 | 上传限制取自安卓和插件 8 个文件及 14,000,000 个 Base64 字符。移动工作区后不发送旧内容，成功分支只重发原图与正文，需真机复核系统选文件授权。 |
| DesktopToolDetail.kt | 19 → 0 | d3ec6d998 | 99 项电脑测试、真插件建议操作和 36 步预览通过，取消确认、确认启用、退出重开后状态都核对。重扫电脑组剩 0。 | 安卓截图的建议卡高 104.5 dp，鸿蒙 104 vp。安卓为独立截取的工具区，鸿蒙在完整会话逐条点开，整页位置不可直接对齐。 |
| app/LocalNetworkPermissionUi.kt | 6 → 0（6 条排除） | 同提交 | Android 的 LocalNetworkPermission.kt 在 API 37 以下返回 NOT_REQUIRED，界面不显示该项。鸿蒙 26 的 HTTP 和 Socket 均使用已声明的 INTERNET 权限，无对应运行时授权。 | 不请求无关权限。电脑连接使用既有配对和 TLS 连接入口，网络错误由原连接页展示。 |
| app/DeviceCapabilitiesUi.kt | 5 → 0（5 条排除） | 同提交 | 核对五种状态均取自 Android RootAccess，监听对象为 Android Xposed。普通鸿蒙应用无这些服务，手机操作按约定排除。 | 工具页保留依应用可用执行端派生的设备能力，不添加 Root 操作、模拟授权或不可用的增强页。 |
| app/UserTerminalStore.kt | 2 → 0 | 9c94e6168 | 5 项单测、现有 DSH 插件实跑、读取失败后重试至空日志 22 步及原始非终端看板 48 步通过。 | 仅在已配对电脑明确回传 terminal 或 pty 作业时使用终端日志状态。按会话、作业启动时间和连接代次隔离，不推断命令，不启用安卓本机 Linux 服务。安卓 desktop-jobs-sheet-light 仅队列，未提供相同的日志失败截图。 |
| app/ConsoleStore.kt | 1 → 0 | 932c43e03 | 6 项单测、窄屏显示已退出并保留空日志 24 步、宽屏重试和重开 22 步通过。 | 仅使用已配对电脑显式终端退出状态。掉线、停止中和普通任务不误判为终端关闭，不创建本机 Shell。 |
| DesktopSessionControls.kt 模式条及任务下钻 | 0 → 0 | d1b6aeecb | 8 项单测，51 步模式条下钻后终止作业、完成目标、切换计划和退出重开。原 63 步权限目标、48 步看板及 24 步终端退出在布局调整期间通过。 | 使用安卓 DesktopScreensRenderTest 原例 3 个作业和暂停目标。822×1792 对照，任务行起点 704/760/816，目标卡 713、按钮 792/838，误差在 1vp 内。仅显示日志尾部采用安卓 OUTPUT_KEEP 的 96 × 1024 字符策略，保留缺口提示，不改服务端历史。 |
