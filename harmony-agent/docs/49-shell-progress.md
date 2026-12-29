# 49 外壳和设置

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| layout/AdaptiveWorkspace.kt、app/AgentAppRoot.kt 的宽屏分类入口 | 左栏可用分类 4→9，前一文件扫描 0→0 | 0a1ec0d01 | shell49-settings-unfolded | 18 处分类图标与文字偏差最高 0.5dp。右侧说明、AgentAppRoot 其他入口另计 |
| screens/settings/AppearanceColorSection.kt | 28→0 | 65b538422 | shell49-appearance-colors、shell48-appearance-in-app | 411×896dp 下 11 个色块、5 个流光条位置与大小最大误差 0.5dp。真机壁纸取色和冷启动待验 |
| app/hub/SettingsHome.kt | 3→0 | 5a8b9c71c | shell49-settings-summary、shell49-settings-gallery、shell48-default-model-in-app | 800×900dp 右栏 21 处偏差最高 1dp。权限数来自通知与麦克风授权，示例“11”只在图库预览使用。底栏编辑与截屏提示由各自源文件跟进 |
| app/hub/HubBarEditor.kt | 6→0 | 480e7420a | shell49-hub-bar、shell49-hub-gallery | 长按、设置、交换、隐藏、重开、进入记忆、重置、点外部取消。安卓 Linux 终端依赖 TerminalRuntime，鸿蒙样例用电脑代替。英文字段、图标、下拉箭头 13 处中心差 ≤1.75dp，高度差 ≤2dp。存储失败按单测验证 |
| app/hub/PangDrawer.kt | 1→0 | b7f741067 | shell49-sidebar、shell49-sidebar-gallery、50、23 | 真实首页固定记忆、进入被替换的任务、回首页重置，存储失败重开见 hubBar49。MainHubScreensTest 五条会话，侧栏 16 处位置与高度误差 ≤1dp。安卓图库只给一个图片入口，鸿蒙保留正式可用的其余入口。真机长按待验 |
| app/hub/PangHome.kt、ChatHubTab.kt 的 RunningStrip | 1→0 | 85df1e44b | shell49-home-running、shell49-home-gallery、task48-capsule-stop | 运行条从新会话返回真实任务，电脑待处理和运行任务角标，语音输入切发送，输入法发送。主样例 14 处误差 ≤1dp。保留浏览器入口，提示语不宣称能操作手机，无可用语音服务时保留禁用发送。真机麦克风、硬件回车和铰链模式待验 |
| screens/settings/ThemePresetPreference.kt | 8→0（逐项标记安卓停用） | a1d2cc3fd | 无正式入口 | 安卓正式入口已移除。AppearanceSettingsScreen.kt:30 明确 2026121802 合并四套主题，仅保留配色。SettingsScreen.kt:60 只导入未调用 ThemePresetPreference。不计成功能实现，保留安卓旧截图测试 |
| app/hub/JournalHome.kt | 9→0（逐项标记安卓停用） | a1d2cc3fd | 无正式入口 | 安卓正式入口已移除。AppearanceSettingsScreen.kt:30 明确 2026121802 合并四套主题，仅保留配色。SettingsDataStore.kt:455 固定读 CLASSIC，ChatHubTab.kt 中 MULBERRY 只由旧主题测试注入。不计成功能实现，保留安卓旧截图测试 |
| app/hub/TaskBoardHome.kt | 5→0（逐项标记安卓停用） | a1d2cc3fd | 无正式入口 | 安卓正式入口已移除。AppearanceSettingsScreen.kt:30 明确 2026121802 合并四套主题，仅保留配色。SettingsDataStore.kt:455 固定读 CLASSIC，ChatHubTab.kt 中 TIDE 只由旧主题测试注入。不计成功能实现，保留安卓旧截图测试 |
| app/hub/FocusHome.kt | 1→0（逐项标记安卓停用） | a1d2cc3fd | 无正式入口 | 安卓正式入口已移除。AppearanceSettingsScreen.kt:30 明确 2026121802 合并四套主题，仅保留配色。SettingsDataStore.kt:455 固定读 CLASSIC，ChatHubTab.kt 中 CELADON 只由旧主题测试注入。不计成功能实现，保留安卓旧截图测试 |
| app/hub/GlobalSearch.kt | 1→0 | 1de5b3c5d + ede3ad350 | shell49-global-search 45 步、50-pang41-sidebar-history 68 步。建常用任务、按子序列检索、点开新草稿、返回恢复搜索、改词后清空旧结果。启用技能和草稿落盘另有单测。 | 安卓示例拼图并入 SettingsSearch.kt，成品预览入口待设备确认。 |
| app/hub/SettingsSearch.kt | 2→0 | 2022aa97b | shell49-search-light、dark、large 20/7/7 步。shell49-global-search 45 步、50-pang41-sidebar-history 68 步，102 项单测。触感开关和设置共用偏好，聚焦取消、展开、点开并返回。 | SettingsSearchTest.kt:138 的三个样例用 measure-search49.py 核对 61 项，位置、高度差均小于 2dp。200% 字号用本机 Previewer 字号注入，云端默认字号只验路径。顶部安卓测试宿主 56dp 不计，底部只量共同可见部分。振动强度需真机。 |
| AppearanceSettingsScreen.kt | 4→0（3 项接通、1 项安卓悬浮层不适用） | de9ecaa22 | shell49-run-indicators 35 步、shell49-home-running 25 步、shell48-appearance-in-app 66 步、shell49-appearance-colors。19 项单测。实际任务出现边缘流光，能点任务卡。重进保留顶部光条、横移返回开关、深色和 95% 缩放。 | 本机与电脑各自控制 PANG 窗口内的提示，未连接时置灰。系统跨应用胶囊与摄像头校准不在范围。电脑实机流光和重启系统后的状态仍需设备。 |
| AppearanceSettingsScreen.kt / 07-appearance | 0→0 | 01f91b8c1 | 原 35 步保持顺序，新增等待配色及预览、设备各自的滚动，38 步全部通过 | 子线 52512734555 的第 4 片在新配色与两组流光加入后首屏看不到主题模式，滚动到达后仍须验证深色及返回。 |
| app/hub/OnboardingScreen.kt | 13→0 | c38e877b8 | shell49-onboarding 28 步、原 shell45-onboarding 13 步、25 项定向单测 | 新装无可用模型首次普通启动进入。外部启动与初始化失败不标已读。模型设置返回、权限页、跳过和重开可用。原生鸿蒙只保留模型和权限两步，其余为控制手机、后台屏、Root。首次启动偏好及授权仍待设备。 |
| SafeModeScreen.kt | 2→0 | 2d8b6e677 | shell49-safe-light 9 步、dark 和 large 各 3 步，8 项定向单测。诊断返回、继续到首页、取消和旧窗口失效。 | measure-safe49.py 按 DeviceModeScreensTest.safeMode 的崩溃 2 次样例测 43 处，最大差 1.5dp。真实崩溃恢复后前台事件和外观准备需设备确认。 |
| ask/AskSession.kt | 1→0 | 0e6bc1a08 | askSession49、incomingShare 12 项，含保存故障重试、截断、取消晚到、追问归档、文件只在确认时打开 | 卡片显示与系统入口见紧接的两笔。完成的多轮回答一起写入后再切会话，打开失败仍留原卡。 |
| ask/AskCard.kt | 12→0 | d8f76258b | shell49-ask 36 步，shell49-ask-rewrite 25 步。从首页加号进入、解释、追问、接着聊、在历史重开、改写、替换、取消 | 对齐源码 480dp 卡片、12dp 外距、16/12dp 内距、10dp 间距。安卓没有对应图库样例。只替换仍与原文相同的可编辑选区。 |
| ask/AskActivity.kt | 1→0 | e838cd95d | askActivity49 的原生 Want 适配器测试。三次系统分享按顺序接收，失败显示不可读，不提前复制附件。 | 使用鸿蒙系统分享和卡片，安卓 PROCESS_TEXT 只在自有编辑框提供等效改写。第三方应用实际授权仍待设备。 |
| ask/ScreenQuestion.kt | 4→0 | 175c6db2b | shell49-shot-prompt 23 步，onboarding 28 步，hub-bar 45 步，选图提示及问答 5 项测试 | 前台 PANG 窗口订阅系统截图、首次提示、超时和连续忽略 5 次自动关闭。系统事件无图片地址，点提示后由用户经系统相册授权一张。安装包截屏、授权、重启需设备。 |
| screens/settings/AssistantOverlaySettingsScreen.kt | 5→0 | 本行所在提交 | shell49-assistant 48 步，shell49-assistant-gallery 20 步；重开、停用回退、网络重试、存储失败和保留主模型。25 项定向测试。 | 只在 PANG 内从设置 → 唤起与语音 → 测试唤起进入。普通应用没有系统浮窗预授权和安卓电源键助理角色。measure-assistant49.py 用 GPT-6.1 Sol 样例实测 11 个位置，最大差 1dp。 |
