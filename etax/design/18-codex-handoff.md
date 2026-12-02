# 18 · 交接给 Codex（2026-12-01，接 2026111657）

这份文件是给 Codex 的总任务书：先读第 0–2 节（规矩、环境、现状），再从第 3 节按顺序领任务。
每个任务包都写了**目标、从哪里下手、难点、验收、不要做**。任务包是按「一个版本」切的，做完一个出一个版本，
在第 5 节的进度表里填一行。

> 用户的原话：「给他出一些难题和大的任务」。所以这里的任务大多是**跨模块、要设计、要测试基础设施**的硬活，
> 不是改文案。做不完没关系，按顺序做，**每个都做到能验收**，比铺开十个半成品好。

---

## 0. 先读：不能碰的规矩（违反任何一条都要回滚）

### 0.1 安全与隐私（硬性）

- **配对码、令牌一律不进源码、不进 APK、不进文档、不进提交信息**：`pxp://`、`pxd://` 链接，`~/.dsh-bridge/token`，
  `/etc/pangxiaopang/*` 下的任何内容。仓库和 Release 是**公开的**。
- **不关 TLS**（包括测试里图省事的 `trustAll`）；电脑连接的证书固定（pinning）逻辑不要动。
- **不把 17788 / 7788 端口暴露到公网**（frp / Caddy 配置、文档示例都不能写成公网直连）。
- 电脑（DSH）功能**只给用户自己用**：不做公开配对、不做多用户、不做分享入口。
- 不保存、不复用用户在对话里给过的任何服务器密码。
- 崩溃、日志、诊断**不自动上传**；导出由用户自己决定发不发。
- 不做「一二布布」等受版权保护的角色形象。

### 0.2 界面（用户明确要求，别「优化」回去）

- 只用 **Miuix 0.9.5 液态玻璃**；**不加回 COUI 17 磨砂**，不加回 `thirdparty/coui`。
- 对话框、`EtaSheet`、`EtaWindowDialog` 都是**屏幕中间的小框**（`GlassDialog(largeScreen = true)`），**不是贴底半窗**。
- 字体只用**系统无衬线体**；字号走 `EtaTheme.type`。
- 焦糖色（默认主题）只表示「AI 在做」；从 2026111657 起主题色和流光都可以换，**新加的流光 / 运行态颜色必须读
  `EtaGlow.stops` 或 `EtaTheme.colors.brand`，不许再写死珊瑚色**。
- 新文案必须三语：`values/`（英文）、`values-b+zh+Hans/`、`values-b+zh+Hant/`。英文里不要用 ASCII 双引号（会被
  aapt 当成引号吃掉），用 “ ” 或转义 `\"`。

### 0.3 流程

- **不开 PR、不合 main、不发 Release，除非用户明说。** 在开发分支上提交、推送；CI 会跑测试。
- `main` 推送会**自动发预发布 Release**（见 `.github/RELEASING.md`），所以推 main 等于发版。
- 不要 force-push。
- 引擎（`etax/engine/src/`）改动：**只做必要修改**，每次升 `VDrive.java` 的 `BUILD`，关键路径写 `vdrive.log`
  （带 `event=` 键），更新说明里写清「需要用户在真机上验什么、验完发什么日志」。
- 上游（Mangi-11/Eta）**按功能挑着合**，不整体 rebase；冲突时保留我们的界面和后台引擎，只取上游逻辑。
- 用户网络很差：交付物（APK、截图）尽量小；截图用 PNG，能拼成一张就拼一张。

---

## 1. 环境与工作方式

### 1.1 分支

- 2026-12-01 用户同意把开发分支 `claude/deepseek-mobile-sync-j54ub0`（2026111643–1657 + 本交接文档）合进 `main`。
  **从 `main` 开始干**。开工前先 `git log --oneline origin/main -3` 确认最上面是「合并 2026111657」那次；
  如果不是（合并没成功），就从开发分支开始，不要从旧的 `main` 开始（会丢 15 个版本）。

### 1.2 构建与测试

按 `.github/RELEASING.md`：JDK 25、Android SDK `platforms;android-37.0` + `build-tools;35.0.0`。

```bash
bash etax/check_hooks.sh
python3 -m unittest discover -s etax/engine/tests -v
bash etax/embed_engine.sh            # 直接跑 Gradle 之前必须先跑这个
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest --tests '*某个测试类*'
./gradlew :app:testDebugUnitTest      # 全量，约 3150 个，CI 上 7 分钟左右
./gradlew :app:lintDebug
```

辅助脚本（本次一起提交）：

- `python3 etax/tools/addstr.py strings.json`：一次加 / 改三语字符串，JSON 格式 `{"name": ["English", "简体", "繁體"]}`。
- `python3 etax/tools/test_summary.py`：汇总 `app/build/test-results` 里的通过 / 失败（注意：只看到**最近一次跑过的**
  测试类，旧结果会混在里面，看时间戳）。

### 1.3 CI

- 唯一工作流 `Etax Build`（`.github/workflows/etax-build.yml`）。`check`（测试与 Lint）每次推送都跑；
  `build`（签名 APK）只在 `main`、`etax-*` 或**手动触发**（workflow_dispatch）时跑。
- 开发分支要出 APK：先推送，**等这次推送的 run 出现在列表里**，再手动触发 workflow_dispatch。
  同一分支有并发取消（`cancel-in-progress`），**在手动构建跑着的时候再推送，会把手动构建取消掉**。
- APK 在 run 的 artifacts 里（名字以 `.apk` 结尾的那个 artifact，下载下来的 zip 就是 APK 本身）。
- CI 偶发失败：foojay 插件下载失败、Maven 429。重跑失败的 job 即可，不要改代码绕。

### 1.4 测试里踩过的坑（都是真踩过的）

- **纯 JVM 单测（没有 Robolectric）不能碰 `android.graphics`**：`ColorUtils`、`android.graphics.Color` 会抛
  「Method not mocked」。颜色换算用 `ui/theme/EtaGlow.kt` 里的 `EtaHsl`。本机只跑 Robolectric 测试时发现不了，
  CI 全量会挂（`EtaContrastTest`）。
- Robolectric 截图测试：照抄 `DeviceModeScreensTest` 的注解——`@Config(sdk = [34], application = Application::class,
  qualifiers = "w411dp-h896dp-xhdpi")` + `@GraphicsMode(NATIVE)` + `@Before DeviceModeScreens.initEnvironment()`。
  漏了 `GraphicsMode` 会在 `capture` 里 NPE。中文截图用 `qualifiers = "zh-rCN-w411dp-h896dp-xhdpi"`。
- **不要在 Compose 测试的主线程上 `runBlocking` 等 DataStore**：界面里 `update { }` 的 transform 要回主线程跑，
  主线程又在等它 → 死锁，整个测试进程挂到超时。改为看界面状态（例如 contentDescription 变成「…, selected」），
  `act` 结束以后再读存储。
- 用 `application = EtaApp::class` 的测试会启动主进程里的各种收集器（外观、调度、电脑连接），和测试抢全局状态。
  只测纯逻辑时用 `android.app.Application::class`。
- 截图工具：`DeviceModeScreens.capture(name, dark, fontScale, deviceMode = false, act = { panel -> … }) { content }`，
  输出到 `app/build/reports/device-mode/*.png`；`Stage3TestPanel.click(node)` / `.nodes()` / `.advance(n)`。
- 已知偶发：`NotificationReplyRequestTest` 和别的改动一起并行跑时偶尔「database is locked」，单独跑通过（任务包 B2 修它）。

### 1.5 版本与说明

- `app/build.gradle.kts` 的 `versionCode`：`yyyyMMdd` + 两位当日序号，**只能递增**。现在是 `2026111657`。
  （日期部分沿用 `20261116` 前缀加序号是历史原因，继续往上加就行：下一个是 `2026111658`。）
- 每个版本：`etax/README.md` 顶部加一条（带 `<a id="release-<versionCode>"></a>` 锚点），`README.md` / `README_EN.md`
  「最新测试版本」改 versionCode、APK 名、锚点和「新：/ New:」一句话；对应方案文档的进度表填一行。
- 引擎 `BUILD` 现在是 `20261130-e53-recents-takeover`。

---

## 2. 现状（2026111643 → 2026111657 做了什么）

| 版本 | 内容 |
| --- | --- |
| 1643–1646 | 15 号方案（Miuix 玻璃、去 COUI）、16 号方案（2.0 底部四个空间） |
| 1647 | 引擎 e53：多任务界面点 AI 正在后台操作的应用 → 拿到主屏、AI 暂停（`RecentsTapListener`、`TaskStackListener` 桩） |
| 1648 | 17.0 底部导航可自定义（`HubBar`、`HubBarEditorDialog`） |
| 1649 | 17.1 五步上手引导、机型适配表 `device-matrix.md`、上游 33be0314 |
| 1650–1652 | 17.2 放心交给 AI：`ActionSafetyGate`（付款 / 发送 / 删除前确认，22 个预填受保护应用）、`ActionTimeline` 操作记录、通知里「允许 / 不要」 |
| 1653–1655 | 17.3 用量页（`UsageLedger`）、回答一键复用（存为常用 / 每天再做 / 记住办法）、计划清单工具 `update_plan` |
| 1656 | 「我」页默认模型卡片直接切换 |
| 1657 | 配色：11 个色块 + 自定义颜色 + 流光配色（`EtaGlow` / `EtaGlowPalettes` / `EtaHsl`） |

方案文档：`etax/design/17-full-chain-plan.md`（总方案，第 9 节是进度），图片版在 `etax/design/mockups/17/`。
更早的方案见 `etax/design/README.md`。

**关键架构点**（动手前要知道）：

- 所有工具调用（前台、后台）都经过 `RoutingToolExecutor`（`agent/mcp/McpRunContext.kt`）：先过 `ActionSafetyGate`，
  再分到 `AgentLocalTools`（前台）或 `TaskScreenSession`（后台屏）。新的「拦截 / 记录 / 计量」都挂在这里。
- 每次运行由 `AgentRuntimeRunExecutor` 组装（会话 id、模型、计时 `AgentRunTiming`、用量 `RunUsageAccumulator`）。
- 通知、完成提示、通知内回复：`AgentExecutionService`。
- 主界面：`ui/app/AgentAppRoot.kt`（路由 `ui/navigation/AppRoute.kt`），底部导航 `ui/app/hub/`。
- 外观设置：`AppearanceSettings` + `SettingsDataStore`（`APPEARANCE_*` 键）；主题 `AgentAppTheme`。
- 进程：主进程跑完整运行时；`:voice`（电源键助手）、`:recognition`（语音识别）是轻进程，`EtaApp.onCreate`
  里 `AppProcessPolicy` 决定初始化多少。**全局单例在每个进程各有一份。**

---

## 3. 任务包（按顺序领）

难度：★ 一两天 ／ ★★ 要设计 ／ ★★★ 要搭基础设施或改引擎。

### A. 工程底座（先做，它们决定后面改引擎敢不敢放手）

#### A1 ★★★ 模拟器跑后台屏引擎冒烟测试，进 CI

**为什么**：现在所有引擎改动只能靠用户真机验，这是最大的风险（17 号方案 §4「工程与发布」）。

**目标**：CI 里起一个带 Root 的 Android 模拟器（`google_apis` x86_64 镜像可以 `adb root`），装 debug APK，
部署 `vdrive` 引擎，跑完下面六步并出报告：

1. 引擎部署、版本握手（`BUILD` 一致）；
2. 建后台虚拟屏；
3. 在后台屏启动一个测试应用（自己写一个极小的测试 APK，或用系统设置）；
4. 点击 / 输入 / 截图，截图里能看到点击后的变化；
5. 交接：后台屏应用切到主屏再切回（e50 接回）；
6. 多任务界面点开（e53，`event=recents_takeover`）。

**从哪里下手**：`etax/engine/src/`（`VDrive.java`、`VDriveWorker.java`）、`etax/embed_engine.sh`、
`etax/engine/tests/`（现有的是 Shell 部署回归，不跑 Android）、`app/src/main/java/com/eta/shadow/`（App 侧部署与调用）。
可以用 `reactivecircus/android-emulator-runner`（固定版本号）或自己写 `sdkmanager` + `emulator` 脚本。

**难点**：KVM 在 GitHub 托管 runner 上要开（`/dev/kvm` 权限）；模拟器的显示 / SurfaceFlinger 行为和真机不同，
引擎里依赖厂商行为的分支要能在模拟器上走通用路径；冒烟测试必须**不依赖网络和模型**（直接调引擎命令，不跑 Agent）。

**验收**：新 job `engine-smoke`（只在 push 和手动时跑，不阻塞 `check`，失败标黄先观察两周再改成必需）；
artifacts 里有每一步的截图和 `vdrive.log`；README 写清楚怎么在本地复现。**任何一步失败要能从日志看出是哪一步。**

**解锁**：A1 做完才能做 C3（引擎自检页）和任何引擎大改。

#### A2 ★★ 崩溃和卡死（ANR）本地记录 + 诊断导出

**目标**：所有进程装 `UncaughtExceptionHandler`（先写本地、再交给原来的 handler）；启动时读
`ActivityManager.getHistoricalProcessExitReasons`（API 30+）把上次的 ANR / 原生崩溃 / 低内存杀进程记下来。
存 `filesDir/crash/`，环形保留最近 30 条；「设置 → 关于 / 诊断」里能看列表、看详情、一键导出（和现有
`RuntimeDiagnostics` 合成一个包）、一键清除。

**难点**：记录里**不能带对话内容、提示词、密钥、截图**（栈里的字符串参数也要过滤，至少把超长字符串截断）；
`:voice` 进程崩溃也要记；崩溃处理里不能再崩（全包 try/catch，不做 I/O 以外的事）。

**验收**：单测覆盖记录格式、轮转、脱敏；Robolectric 里模拟一次崩溃能看到记录；诊断导出包里有它。

#### A3 ★★ 截图对比 + 三语缺失检查

- **截图对比**：CI 已经产出 `device-mode-screens` artifact。加一步：拿上一次成功 run 的同名截图做像素 / 感知差异
  （阈值可调），差异超过阈值的出一张「前 / 后 / 差异」拼图，汇总成一个 HTML 报告放进 artifacts；只报告不失败。
- **三语检查**：写一个脚本（Python 即可，放 `etax/tools/`），比对三个 `strings.xml` 的 key 集合和格式占位符
  （`%1$s`、`%1$d` 个数和类型一致），缺翻译或占位符不一致就让 `check` 失败；顺手报告没被引用的字符串（只警告）。

**验收**：故意删一条繁体翻译，CI 失败并指出是哪条；改一个按钮颜色，报告里出现那张图的差异。

#### B2 ★ 修 `NotificationReplyRequestTest` 的「database is locked」

找到根因（多半是并行测试共用了同一个 Room 文件或 WAL），让测试各自用独立数据库或内存库，并在
`AgentExecutionService` 相关代码里确认生产环境没有同样的竞争。**不要用 `@Ignore` 或重试绕过去。**

---

### C. 17 号方案剩下的（每期一个版本）

#### C1 ★★ 17.3 收尾：完成卡片 + 胶囊 / 通知里的「第 n / m 步」

- **完成卡片**：任务结束时在对话里出一张卡：结果一句话、证据（最后一张截图 / 打开的链接 / 生成的文件，可以点开）、
  用了多久、花了多少 token（从 `UsageLedger` / `RunUsageAccumulator` 取）、卡片上「存为常用 / 每天再做 / 记住办法」
  （逻辑已在 `ui/app/TurnReuse.kt`，复用）。失败时写清卡在哪一步、可以怎么办（`AgentRunTiming` 和工具失败原因里有）。
- **截图证据要存图**：后台屏最后一帧存到 `filesDir/evidence/<runId>.webp`，限大小、限总量（比如 200 MB，超了删最老的），
  能在「空间清理」里清（见 E3）。
- **「第 n / m 步」**：`update_plan`（`agent/tool/PlanTool.kt`）的最新清单要流到任务胶囊（`agent/overlay/`）和进行中通知
  （`AgentExecutionService`），显示「第 2 / 5 步 · 正在登录」。
- **验收**：单测（卡片数据从一次假运行里算出来）、截图（成功、失败、无证据三种，浅 / 深 / 200% 字体）。

#### C2 ★★★ 17.3 省钱模式（默认关）

用户自己开、自己选一个便宜模型；只在「**这一轮明显不需要工具、上下文短、不是在执行任务**」时用便宜模型回答，
其余照旧。难点在判断：**宁可少省，不能误判**——判断规则写成纯函数、全部单测；对话里每条用便宜模型回答的消息
要标出来（统计小字里写模型名），用户可以「用默认模型重答」（已有 `RegenerateWithModel`）。
用量页里显示「省钱模式这 7 天省了多少」。**不为了省钱自动换模型**（17 号方案 §6）。

#### C3 ★★★ 引擎自检页（17.1 暂缓的那项，依赖 A1）

暂缓原因：引擎在胖小胖前台时走 onscreen，开新会话可能把同包的其他任务（包括胖小胖主界面）挪到后台屏。
做法建议：自检用的测试界面放在**独立进程 + 独立 `taskAffinity` 的 Activity**（或者一个独立的小测试 APK），
自检只操作它；跑 A1 里同样的六步，每步出「通过 / 失败 + 原因 + 日志片段」，结果能一键复制发给维护者。
**先在 A1 的模拟器里证明「不会把主界面挪走」，再上真机。**

#### C4 ★★ 17.2 收尾

- 关键动作确认：按应用豁免（「在 xx 里发消息不用问我」），设置在 `ActionSafetyScreen`，逻辑在
  `agent/safety/ActionSafety.kt`。
- 受保护应用拦截要覆盖**后台屏内跳转**：AI 在 A 应用里点了一个会跳进银行应用的链接 / 按钮——现在只拦了直接打开。
  需要在 `TaskScreenSession` 观察到前台包名变成受保护应用时立即退出并告诉 AI（引擎侧也许要加事件，升 `BUILD`）。
- 胶囊、电源键面板换 2.0 样式：浮层窗口不能对后面的页面取样做液态玻璃，**不要盲改**，先在 A1 模拟器里截图、和用户确认。

#### C5 ★★★ 17.4 随手唤起

- 桌面小组件（Glance）：输入框（点开直接进新对话并弹键盘）+ 正在进行的任务（状态环、点开进对话）；
  大小两档；深色；跟随主题色（读外观设置，不要写死颜色）。
- 图标长按快捷方式：新对话 / 语音 / 最近 3 个对话（动态快捷方式随最近对话更新）。
- 下拉快捷开关（`TileService`）：唤起语音助手。
- 输入框「/」命令面板：常用任务、技能、角色，模糊搜索，键盘可操作。
- 全局搜索：对话（建 FTS 表，**要写数据库迁移和迁移测试**）、设置（已有 `SettingsSearch` 索引）、技能、常用任务，一个框。
- **验收**：每个入口一张截图；FTS 迁移测试（旧库升上来数据不丢）；搜索 1 万条消息的性能测试（< 100 ms）。

#### C6 ★★★ 17.5 自动化与复用

- 条件触发：连上某个 Wi-Fi、某时段在充电、收到某应用的通知（已有 `AgentNotificationHistoryService`）→ 运行常用任务。
  要考虑 Android 后台限制（WorkManager 约束、前台服务类型），**省电**：不常驻轮询。
- 任务链：A 做完（成功才继续）接着做 B，最多 5 步，链上每一步在定时任务页可见。
- 带参数的常用任务：「把 ___ 发给 ___」，运行前弹小框填参数。
- 技能 / 角色导入导出：文件、链接、二维码；导入前给预览、校验签名或至少校验格式，不执行任何代码。
- 对话：多选删除（先定好「从这一轮往后全删」的语义，和分支功能不冲突）、对话内搜索直达。

#### C7 ★★ 17.6 电脑（只对配对过的人显示）

按 `etax/design/12-desktop-parity-plan.md`：就地批准、压缩、分支重试、上下文用量、引用电脑文件；连接卡（延迟、
插件版本、断线重连）。**牢记 0.1：不碰配对码、不关 TLS、不暴露端口。**

#### C8 ★★★ 17.7 大屏与动效、数据

- 宽屏两栏（平板、折叠屏展开）：左列表右对话，`WindowSizeClass` 判断；所有页面在 840dp 宽时截图。
- 共享元素过渡：对话行展开成对话页、任务卡展开成预览窗（Compose `SharedTransitionLayout`）；尊重「减少动效」。
- **备份加密**：现有备份在 `data/repository/EtaBackupRepository.kt`。加可选密码：PBKDF2（≥ 310k 次）或 Argon2 派生
  密钥 + AES-GCM；文件头带版本和盐；**旧的未加密备份仍能恢复**；密码错有明确提示；写往返测试和篡改测试。
- 换手机迁移：备份 + 恢复后提示重新授权无障碍、悬浮窗、Root，引擎重新部署。
- 空间清理：截图缓存、证据图（C1）、生图、日志、崩溃记录各占多少，分别清。

---

### D. 难题（不在 17 号方案里，但值得做）

#### D1 ★★★ 启动和长对话性能

- 加 Baseline Profile（`androidx.baselineprofile`）和一个 macrobenchmark 模块（冷启动、打开 500 条消息的对话、滚动）。
  CI 上没有真机就只生成 profile、不跑基准；基准结果写进 README 的跑法。
- 长对话：1000+ 条消息时首帧、滚动掉帧；`AgentChatBody` 的 key、`remember` 范围、Markdown 解析缓存。
  用 `EtaRenderDiagnostics` 的数据说话，先量再改。

#### D2 ★★ 上游跟进：f93a4989（角色会话自动起标题）

它改的是对话状态层，所以 17.1 没合。按 `08-upstream-344.md` 的格式先出对照表，再三方合并；
写测试覆盖「角色会话第一轮后标题自动生成、用户改过的标题不被覆盖」。之后上游每发一版都先出对照表。

#### D3 ★★ 流光和主题的真机一致性

1657 让流光跟随主题色（`EtaGlow`，每进程一份，由 `AgentAppTheme` 和 `EtaApp` 的外观收集器更新）。
检查所有浮层窗口（边光 `AgentOverlayGlow`、结束闪光、摄像头光圈、顶部光条、电源键助手 `EtaAssistantEdgeGlow`、
语音波形）在**换配色后不重启**也会变；`:voice` 进程里拿不到主进程的 DataStore 变化时怎么办（现在靠面板自己的
`AgentAppTheme`）。补一个测试：改外观设置后，不重建窗口，边光颜色跟着变。

#### D4 ★★ Agent 执行质量的回放测试

把真实运行（脱敏后）的「工具调用序列 + 工具结果」存成夹具，写一个离线回放器：给定模型输出，验证
`RoutingToolExecutor` 的拦截、`ActionSafetyGate` 的判断、`PlanTool` 的清单、复核逻辑都和预期一致。
目标是以后改系统提示、改工具不用真跑模型也能发现退化。**夹具里不能有任何个人信息。**

---

## 4. 每个任务包的完成标准（通用）

1. 编译、相关单测、lint 通过；最后一个版本跑全量单测。
2. 涉及界面：浅色、深色、200% 字体三张截图（`DeviceModeScreens`），中文至少一张；**先看截图再推送**。
3. 新文案三语；新设置有默认值、能持久化、有往返测试。
4. 引擎改动：`BUILD` 升了、`vdrive.log` 有事件、说明里写了真机验证步骤。
5. 版本号、`etax/README.md`、`README.md` / `README_EN.md`、本文件第 5 节都更新了。
6. 不碰 0.1 里的任何一条。

---

## 5. 进度（Codex 每做完一个填一行）

| 任务包 | 版本 | 结果 |
| --- | --- | --- |
| （交接时） | 2026111657 | 配色色块、自定义颜色、流光跟随主题色；17.0–17.3 主体已完成 |
| 追加 ·「我」整合设置 | 2026111659 | 九组设置直接显示；本机 14 项相关测试及 lint 通过，已核对中文浅色、深色和 200% 字号。 |
| A2 · 崩溃和 ANR 诊断 | 2026111660 | 「我的 → 关于」可查看和清除最近 30 条本地异常记录，也可随运行诊断导出。 |
| A3 · 截图对比与三语检查 | 2026111661 | CI 可查看截图的改前、改后和差异图，并检查三语文案与格式参数；已补齐 104 条繁体文案。 |
| B2 · 通知回复测试隔离 | 2026111662 | 通知回复回归测试独占数据库，并继续验证回复与确认同时发生时的事务一致性。 |
| C1 · 完成卡片与证据 | 2026111663 | 任务卡片可查看本次任务的截图、生成文档、图片和网页来源；空间清理可单独清除任务证据。 |
| D2 · 角色会话首轮标题 | 2026111664 | 角色会话在第一轮回复后自动生成标题，保留手动改过的名字。 |
| 追加 · 可选界面主题 | 2026111665 | 支持经典、青瓷专注、潮汐工作台和暮莓手记，包含首页、导航和对话布局，以及浅深预览。 |
| D4 · 工具执行离线回放 | 2026111666 | 新增脱敏工具回放，核对受保护应用拦截、清单和交卷复核。 |
| C2 · 自选省钱模式 | 2026111667 | 「我 → 用量」默认关闭，简单开场白可选模型，逐条标明并可用原默认模型重答，支持按实际用量估算近七天差额。 |
| 追加 · 首页听写与 C5 控制中心入口 | 2026111668 | 四套首页麦克风接入现有听写和授权流程，新增控制中心语音磁贴。C5 的小组件、快捷方式、命令面板和全局搜索仍待完成。 |
| 追加 · 三种主题布局重做 | 2026111669 | 留白直接提问，看板按运行状态与常用任务组织，手记按日期检索；对话分别提供阅读、工具记录和章节索引，「我」包含直达设置的入口。 |
| 追加 · 主题视觉细节 | 2026111670 | 留白输入聚焦展开，看板单层卡片，手记选中日期细圆环。输入框与设置组采用主题圆角，回归检查发送键热区与居中对齐。 |
| 追加 · 纯白浅色底 | 2026111671 | 四套浅色主题统一使用 #FFFFFF 页面底色，首页、对话和设置沿用各自布局。 |
| D3 · 浮窗配色 | 2026111672 | 修复任务预览覆盖全局配色。六种灯效在同一窗口换色并采样像素；语音入口在 `:voice`，绘制面板的服务在主进程。厂商真机观感待验。 |
| D1 · 长对话列表复用与基线 | 2026111673 | 普通问答复用时间线，500 和 1,200 条消息各实测 90 次滚动。Baseline Profile、Macrobenchmark 和真机掉帧仍待验收。 |
| C5 · 图标长按快捷方式 | 2026111674 | 新对话、语音和最多三条最近对话。测试覆盖启动路由、进程重建后避免重复建对话、系统配额、改名及归档删除。厂商桌面菜单截图、小组件、命令面板和全局搜索待验收。 |
| 追加 · 主题内的对话导航 | 2026111675 | 留白保存草稿与正文搜索词，看板按状态筛选并在原位预览，手记按有记录的日期跳转。三套主题均可进入会话管理。真机输入法与系统返回手势待验收。 |
| 追加 ·「我」的设置搜索直接操作 | 2026111676 | 九组设置与搜索共用实际控件，支持就地切换、按主题名称选布局、进入二级页后返回搜索；「通用」内可直接选主题。厂商真机输入法和返回手势待验收。 |
| C8 · 可选密码备份 | 2026111677 | 加密导出和旧 JSON 共用导入入口。覆盖跨段往返、错密、篡改、截断和保留原数据。厂商文件选择器与跨真机迁移待验收。 |
| C8 · 分类空间清理 | 2026111678 | 五类数据分别统计、确认和清理。临时图片只清理超过六小时的传输副本，任务证据、生成原图、运行日志与崩溃记录各自独立。 |
| C8 · 换机恢复指引 | 2026111679 | 导入成功后显示本机权限与引擎检查入口，可主动打开或收起。取消与失败路径均不显示指引。跨两台厂商手机的迁移仍待验收。 |
| C5 · 桌面对话与任务小组件 | 2026111680 | 两档尺寸，写消息直达新对话并请求键盘，点任务回到对应对话。已验证 RemoteViews 点击和五种尺寸、字号与状态组合。厂商桌面宿主和实体手机键盘仍待真机验收。 |
| C5 · 聊天输入框命令面板 | 2026111681 | 本机对话输入 `/` 可模糊查找任务、已启用技能和角色。任务和技能填入草稿，角色进入资料页。支持点选、方向键、回车和 Esc。全局搜索、实体手机输入法仍待验收。 |
| C5 · 全局搜索与消息索引 | 2026111682 | 「我的 → 搜索」查对话、设置、常用任务和已启用技能。Room 32 → 33 回填 FTS4 索引，验证旧消息、跨块命中、编辑、删除与归档。Robolectric 一万条短消息、五组关键词的热查询 P95 低于 100 ms。厂商真机耗时待测。 |
| C6 · 角色卡文件导入预览 | 2026111683 | 在角色库校验并预览 JSON / PNG，确认后保存预览时的内容。覆盖取消、损坏文件、文件被替换、重复确认、同名保留和浅色 / 深色 / 200% 字号。链接、二维码与技能包仍待做。 |
