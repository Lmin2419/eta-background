# 38 附件 C · 逐项复查

本表对应合成版 `753df95` 的现场和第一轮全量 XML。只在有完整证据的项目上打勾。没打勾的项目包括部分可用、在个别页面找到反例和还没验证三类。后续修正、最新截图与例外见 [汇总](summary.md) 末尾。图路径相对离线图包的 `screens/all/`。真实系统栏、手指和系统输入法由手机复验。

### 字

- [ ] **变动数字**　`EtaRollingNumber.kt` 使用 `tnum`，`motion/digits37-{false,true}.png` 的 48% → 49% 浅深各 12 格中十位和百分号像素逐格相同，但 `PangTabBar.kt` 的计数徽标未指定等宽数字，跨位数仍未测。
- [ ] **孤字与断词**　`reading/light/1.png` 首段末行完整，`EtaTypography.kt` 的正文和标题未设置 `LineBreak`，窄屏、大字和长英文标题缺逐行验证。
- [ ] **中西文间距**　`ReadingRhythm.kt` 用字距保留原文，`AnswerRhythm38Test` 2 项通过，但实际设为 0.14em，未达到四分之一字宽，也未覆盖普通界面文本。
- [ ] **文件名与标题省略**　`AgentChatFileAttachments.kt`、`LinuxFilesScreen.kt` 从文件名中间省略，`HomeConversationTopBar.kt` 从标题末尾省略，但 `FileActivityCard.kt` 第 896–902 行仍会截掉长文件名后缀。
- [ ] **大小字基线**　`UsageScreen.kt` 对标签和数值使用 `alignByBaseline`，`SettingsCategoryRows.kt` 的 17sp 标题与 13sp 状态仍按容器垂直居中，未覆盖全页。
- [ ] **字号与字距**　`EtaTypography.kt` 的 30sp 大标题、44sp 展示字及 12sp 小字均沿用默认字距，大号字未单独收紧。
- [ ] **相对日期**　`ScheduledTaskUiFormatting.kt` 用“今天”及分钟，`ConversationTimeLabelsTest` 6 项通过并覆盖“昨天”“周一”，但 `ActionTimelineScreen.kt` 的回放行仍显示 `yyyy-MM-dd HH:mm`。
- [ ] **三语标点**　`strings.xml` 的 `permission_local_network_denied` 简中用“”、繁中用「」，英文 `onboarding_intro` 用带空格的破折号，但三语 `codex38_10.xml` 的 `ask_busy` 都用单个“…”且未逐键核对。

### 对齐和形状

- [x] **播放图标右移**　`EtaSymbols.kt` 第 166–167 行的 960 单位视口中，PlayArrow 和 PlayCircle 内三角形的水平包围框中心为 522.5、507.5，均在中心 480 右侧，`ScheduledTaskDetailScreen.kt` 等调用共用该矢量，未另测厂商屏幕的视觉偏好。
- [ ] **圆钮图标重心**　`EtaIconButton.kt` 只居中图标框，按 `pages/dark/Home.png` 圆内前景亮度估算，菜单图标重心居中，搜索图标向左上各偏约 0.85px，未逐个验证其他图标。
- [ ] **细线像素对齐**　`MarkdownContent.kt` 第 610–634 行的表格行高取整数像素，但线宽直接将 0.5dp 换算为像素，未处理小数线宽与笔画中心，缺不同密度清晰度测量。
- [ ] **同心圆角**　`EtaShapes.kt` 和 `ImageGenSettingsScreen.kt` 的预览卡按外圆角 20dp 减边距 10dp 得内圆角 10dp，其他嵌套卡片与菜单未逐组测量。
- [ ] **卡内首字左缘**　`pages/light/Settings.png` 的“设置”首个深色像素在 x=17，“模型与思考”在 x=77，图标占位让文字右移 60px，其他卡片未逐页测量。
- [ ] **行尾右缘**　`pages/light/Settings.png` 中模型、对话、权限三行状态的末个深色像素都在 x=377，顶部权限箭头到 x=387，开关与数值同列时尚未测量。

### 触摸

- [ ] **热区至少 44dp**　外屏首页 `touch/Home-1.png` 对应的 `app/build/reports/page-crawl/cover-home.txt` 已无首页热区告警，同一报告的设置页返回仍为 37.5 × 37.5dp，全部对话页返回为 37.7 × 37.7dp。
- [ ] **相邻热区不重叠**　`EtaComponentBehaviorTest.kt` 第 230、342 行在 240dp 和 320dp 大字弹窗中测得两个按钮的布局框互不重叠，`HigProbe.kt` 第 100–106 行只核对单个触摸范围大小，尚未逐对检测扩大后的热区。
- [ ] **滚动时停住 60 毫秒才变色**　`EtaFeedback.kt` 第 136 行等 80 毫秒才缩放，`EtaPreferenceRow.kt` 第 93、116 行用点击反馈和按住状态着色，缺少滚动中按下及停住 60 毫秒前后的颜色测量。
- [ ] **长按后滑到菜单项松手即选**　`ChatMessageItem.kt` 第 786–788 行长按弹出菜单，`HomeConversationPresentationTest.kt` 第 326–331 行先抬手再点击菜单项，未验证同一次触摸中滑入选项并松手。
- [ ] **连点发送或返回只生效一次**　`AgentChatInputBar.kt` 第 299–306 行发送前清空文字，`ChatComposerActionTest.kt` 只验证单次点击和长按释放，`AgentNavigator.kt` 第 60–69 行每次调用都可出栈，缺少连续两次触摸的发送次数和栈深断言。

### 键盘和输入

- [ ] **键盘起落与输入条、内容同步**　`ChatComposerSurface.kt` 第 39 行使用系统键盘边距，`AgentChatBody.kt` 第 1065–1071 行在列表布局后按边距增量滚动，`AgentChatKeyboardInsetTest.kt` 模拟十步升起后才断言终点，缺少系统键盘起落逐帧位置对照。
- [ ] **键盘升起后保住阅读位置**　`AgentChatKeyboardInsetTest.kt` 第 70–80 行通过了边距从 120dp 增至 420dp 后同一消息与输入条相对距离不变的断言，未测原来那行文字的屏幕坐标。
- [ ] **光标、选中底色和手柄同色系且深色清楚**　`EtaTheme.kt` 第 26–29 行用强调色画手柄和 26% 不透明度的选中底，`AgentChatInputBar.kt` 第 446 行光标仍用正文色，`controls/controls38-true.png` 未展示深色选区与手柄。
- [ ] **一至六行时发送键贴着末行**　`AgentChatInputBar.kt` 第 464 行让发送键与输入框底部对齐，`CompactWindowTest.kt` 测得矮窗开键盘后仅显示三行，首页 `PangHome.kt` 第 139–175 行把发送键放在独立工具行，缺少逐行增长时按键与末行的位置测量。

### 图片和加载

- [ ] **图片主色占位**　`ChatMessageItem.kt` 的 `MessageImageRow` 给电脑会话图片统一填 `surfaceSunken`，未按图片主色取浅底。
- [ ] **固定尺寸后淡入**　`ChatMessageItem.kt` 的远程图预留 120dp，解码成功后直接换图，本地图片首次异步解码时还没有占位，未证实列表不会跳动。
- [ ] **加载延迟与最短停留**　`EtaMotion.kt` 和 `EtaSkeleton.kt` 让列表骨架延迟 300 毫秒出现，未规定出现后至少停留 400 毫秒，`SkeletonLayout38Test` 两项只验证等高。
- [ ] **失败图片点按重试**　`ChatImageViewer.kt` 的远程图片失败时只显示提示文字，`ChatMessageItem.kt` 的失败缩略图也没有重试入口。

### 系统边界

- [ ] **状态栏图标**　`AgentAppTheme.kt` 在同帧通知 `MainActivity.updateSystemBars` 切换图标明暗，缺不同底色页面转场期间带系统栏的逐帧图。
- [ ] **手势条底色**　`MainActivity.kt` 将导航栏设为透明，`pages/light/Home.png` 和 `pages/dark/Home.png` 底角与页面同色，图中未包含系统手势条。
- [ ] **提示条避让**　`EtaAppOverlayHost.kt` 将提示条放在状态栏下方 8dp，缺键盘、输入条和最后一行正文同时可见的画面，长提示能否避开正文待验。
- [ ] **当前窗口范围**　`EtaSheet.kt` 按当前窗口限制高度，`fold/Chat-pop3-添加附件.png` 的面板完整可见，缺横屏、分屏及折叠切换中的提示条和面板实测。
- [ ] **冷启动底色**　`values` 与 `values-night` 的 `splash_background` 分别与两张 `Home.png` 边角实测的白色、`#1F1E1D` 相同，`StartupSplashTest` 只测首帧放行及清理，未录到冷启动交接帧。
- [ ] **回前台直接到终点**　`ChatMarkdown.kt` 在暂停与恢复时让流式文字追到当前进度，未验证 `EtaLevelTransition.kt` 的页面转场和 `ChatImageViewer.kt` 的图片缩放也会直接到终点。

### 安静

- [ ] **隐藏后停动**　`StatusRingTest` 证实隐藏但保留的环没有待绘帧，`TaskThumbnailLifecycleTest` 证实离屏缩略图停止轮询，未覆盖所有隐藏页和收起的面板。
- [ ] **任务停止后一秒内结束所有循环**　`IdleCapsule38Test` 在无进度 31 秒后测得浅深胶囊随后一分钟均为零重绘、无帧等待，未测任务停止后首秒内的全屏循环数。
- [ ] **省电时降低光、雾和循环**　`AgentAppTheme.kt` 监听省电变化并关闭模糊，`EtaAssistantGlow.kt` 和 `EtaAssistantWaveform.kt` 仅在首次读取时按省电状态减效，未覆盖运行中切换和 `EtaPaw.kt` 的循环。
