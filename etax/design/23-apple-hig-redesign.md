# 23 · 按苹果设计规范重做界面（方案 v2，未动手）

> **2026-12-17 作废**：用户决定改按 [`30-pang-redesign.md`](30-pang-redesign.md) 做 Claude 风格的新版。本文只留作历史记录；无障碍底线和 HigProbe 量具仍按 30 号第 10 节使用。

2026-12-08。用户的要求：「把这个 App 按照苹果官方的设计规范重新设计一遍，告诉我会变哪些东西，出个方案先看，先别动手。」并指定参考 GitHub 上的 Apple Design Skill。

**v2 比 v1 多了什么**：v1 只看了外壳（字号、颜色、底栏、顶栏、弹窗、设置）。v2 补齐：

- 实测数据：四套主题 × 深浅色共 8 套配色的对比度、触控尺寸、读屏标签、令牌表外的字号；
- 全部控件逐个对照（第 5 节）；
- 对话页里 AI 专有的部件（第 7 节）；
- 56 个路由加底栏各页逐页过（第 8 节）；
- 系统层面：启动、引导、权限、通知实况、桌面小组件、快捷方式、悬浮窗与光晕、语音（第 9 节）；
- 读屏、键盘、折叠屏（第 10 节）；
- 文案和术语（第 11 节）；
- 设置目录重排（第 12 节）。

本文只是方案，**没有改任何代码**。第 16 节的问题你拍板后再动。

> **定稿（2026-12-08）**：
>
> - 用户说「可以推翻以前的设计」「开关用 iOS 的颜色」。
> - 第 16 节 18 条**全部按加粗的建议**，第 18 条选 iOS 绿。
> - AGENTS.md、18 号文 0.2 节、19 号文里冲突的旧规矩已同时改掉。
> - **实现以第 19 节的定稿值为准**；交给 Codex 做，任务书见 [`24-codex-hig-handoff.md`](24-codex-hig-handoff.md)。

---

## 0. 前提

1. **参考**：[dickwu/apple-design-skill](https://github.com/dickwu/apple-design-skill)。MIT 协议，非苹果官方。
   - 内容：苹果官网 123 页人机界面指南（HIG）的原文，含 2026 年 6、9、10 月的更新。
   - 审法：五个镜头，按 **无障碍 → 平台惯例 → 视觉与手艺 → 交互 → 文案** 的顺序。
   - 引用写法：`页面 › 小节`；没有出处的地方标「判断」。
2. **技能自己划的界线**：只跑在 Android 上的 App，HIG 的原则和基础（无障碍、颜色、字体、布局、文案）全用；iOS 专有的操作惯例遇到和 Android 打架的，由你选（第 16 节）。
3. **版权**：SF Pro 字体和 SF Symbols 图标只许用在苹果平台。
   - 字体：继续用系统字体。
   - 图标：换成开源同类库（5.1 节）。
   - 液态玻璃：本来就是用 Miuix 画的，继续用。
4. **和你以前的决定有冲突的地方**，都写进第 16 节，不会默认推翻。主要三处：
   - 「浅色页面底保持纯白」（19 号文、AGENTS.md）；
   - 「`EtaSheet` / `EtaWindowDialog` 都是居中小框，用户明确要小框」（AGENTS.md、18 号文第 0 节）；
   - 「菜单比页面行小一号」（2026120401）。
5. **不变的**：
   - 功能、入口、数据、运行时、引擎；
   - Miuix 作为底层组件库；
   - 三种语言；
   - 不加苹果独有的东西（灵动岛等）。

## 1. 怎么查的（数字）

| 项 | 数 | 怎么得的 |
| --- | --- | --- |
| 路由（二级页） | 56 个 | `ui/navigation/AppRoute.kt` |
| 底栏页 | 对话 + 8 个可选 + 我 | `MainHubModel.kt` 的 `HubTab` |
| 设置目录 | 9 组 56 行 | `SettingsScreen.kt` 的 `settingGroup` |
| 外观页设置项 | 约 20 项 | `AppearanceSettingsScreen.kt` |
| 弹窗调用（居中小框） | 约 100 处，其中 `EtaSheet` 42 | 各页统计，见第 8 节表 |
| 提示条 `EtaToastCenter` | 103 处 | grep |
| 输入框 `TextField` | 91 个；指定键盘类型的 11 个，指定回车键的 12 个 | grep `keyboardType` / `imeAction` |
| 开关 | 68（设置行 62 + 行内 6） | grep |
| 下拉选择 | 57（浮层 45 + 小窗 7 + 旋钮 5） | grep |
| Material 胶囊选择 `EtaChoiceChip` | 19 | 主要在电脑会话、定时任务 |
| 单选 / 复选 | 4 / 5 | grep |
| 转圈 | 23；骨架屏 6 | grep |
| 空状态 `ListEmptyState` | 32 处，**带下一步按钮的 6 处** | grep `action =` |
| 分隔线 | 181 处 | grep `Divider` |
| 图标引用 | Material 线框约 510、圆角/实心约 24、Miuix 约 68 | import 统计 |
| 读屏标题标记 `heading()` | **全 App 6 处**；分组小标题都没标 | grep |
| 读屏说明 `contentDescription =` | 209；图标传 `null` 的 62 处（多数是文字旁的装饰图标，可点的要逐个查） | grep |
| 令牌表外写死的字号 | 64 处 | grep `.sp` |
| 小于 44dp 的可点元素 | 约 20 处（36 / 40dp） | grep `minHeight` / `size` |

## 2. 体检结果（按技能五个镜头）

技能给的总评：**Needs work（需要改进）**。没有「严重」级（无障碍硬伤导致不能用），但「高」级有十几处。

### 2.1 无障碍（实测）

**对比度**：正文 4.5:1、大字 3:1（`accessibility.md › Vision`）。8 套配色在四种底色（页面、卡片、抬高、下沉）上的最低值：

| 配色 | 次级文字最低 | 三级文字最低 | 主色文字最低 | 不达标的组合 |
| --- | --- | --- | --- | --- |
| 经典 浅 | 6.98 | 4.98 | 4.53 | `textQuiet` 2.52–2.77；`danger` 在下沉底 4.39；主色字在浅主色底 4.29；白字在品牌色底 3.12；`success` 4.17 / 3.79 |
| 经典 深 | 7.49 | 5.37 | 5.68 | `textQuiet` 2.78–3.51 |
| 留白 浅 | 6.96 | 5.72 | 6.30 | `danger` 下沉底 4.39；`success` 3.79–4.17 |
| 留白 深 | 6.97 | 5.08 | 7.73 | 无 |
| 看板 浅 | 7.20 | 5.47 | 6.62 | `danger` 下沉底 4.39；`success` 3.79–4.17 |
| 看板 深 | 6.97 | 5.26 | 7.30 | 无 |
| 手记 浅 | 7.86 | 5.87 | 6.74 | `danger` 下沉底 4.39；`success` 3.79–4.17 |
| 手记 深 | 6.66 | 4.79 | 6.61 | `textQuiet` 下沉底 4.31 |

结论：

- 主体文字很好，比 iOS 自己的次级文字（约 3.4:1）还清楚。
- 真正出问题的是**经典主题的 `textQuiet`**。它除了禁用态，还用在每条回答下面那行统计小字上（`ChatStatsPopover.kt`，11sp 等宽、最淡的色），字最小、颜色最淡，是全 App 最难读的一行。
- `success` 原色现在没有直接当文字用（文字用 `successText`），这条规矩要保住。
- `danger` 放在灰色下沉底上差一点点（4.39）。

**其他**：

| 级别 | 问题 | 位置 | 依据 |
| --- | --- | --- | --- |
| 高 | 底栏角标数字 9sp，低于 HIG 最小 11 | `MainHub.kt:184` | `typography.md › Ensuring legibility` |
| 高 | 分组小标题、页面标题没标成「标题」，读屏没法按标题跳 | `EtaPreferenceGroupTitle` 等，全 App 只有 6 处 `heading()` | `voiceover.md`「Use titles and headings to help people navigate」 |
| 中 | 64 处写死字号，不走令牌（生图卡 10、统计小字 7、来源 4、小组件 3…） | 见第 1 节 | `typography.md › Conveying hierarchy` |
| 中 | 约 20 处可点元素 36–40dp，低于默认 44，但高于最小 28 | 终端工具条 4、语音控制 5、电脑工具详情 3、工具活动 3、记忆 2、角色编辑 / 主视觉 4、对话正文 2、输入栏 1 | `accessibility.md › Mobility` |
| 中 | 「关闭动画」有统一开关 `EtaTheme.motion.reduceMotion`，但 32 处写死时长的动画不听它（20 号文 T13） | — | `motion.md`「Make motion optional」 |
| 中 | 没有跟系统「高对比度」（Android 14 `UiModeManager.getContrast()`） | — | `liquid-glass.md › Review checklist` 第 5 条 |
| 低 | 很多分隔线、输入框边框和底色只有 1.26–1.84:1。纯装饰的分隔线没问题，但只靠描边看出范围的输入框按 WCAG 应有 3:1（判断，HIG 没写数） | `outline` 令牌 | — |

### 2.2 平台惯例

| 级别 | 问题 | 依据 |
| --- | --- | --- |
| 高 | 字号整体比 iOS 小一号（正文 16 / iOS 17；页面大标题 24 / iOS 34） | `typography.md › Specifications` |
| 高 | 弹层只有一种（居中小框，约 100 处），选择、编辑、确认、报错不分 | `alerts.md`「Use alerts sparingly」；`sheets.md › Mobile` |
| 高 | 四套主题的底栏四种样子，手记只有文字 | `tab-bars.md`「Include tab labels」「Prefer filled symbols」 |
| 高 | 外观设置约 20 项，很多系统已有 | `settings.md`「Minimize the number of settings」；`dark-mode.md`「Avoid offering an app-specific appearance setting」 |
| 中 | 删除对话用「无法撤销」的确认框；iOS 的做法是常见的删除不弹框，给「撤销」和「最近删除」 | `alerts.md`「Avoid displaying alerts for common, undoable actions, even when they're destructive」 |
| 中 | 提示条 103 处，iOS 没有这种东西 | `feedback.md`「Consider integrating status feedback into your interface」 |
| 中 | Material 的胶囊选择 19 处、单选 4、复选 5、系统日历对话框 1 处，都不是 iOS 控件 | `toggles.md`、`segmented-controls.md`、`pickers.md`「Avoid switching views to show a picker」 |
| 中 | 输入框 91 个，只有 11 个指定了键盘类型 | `text-fields.md`「show the appropriate keyboard type」 |
| 中 | 搜索在首页顶行，不在底部 | `search-fields.md › Phone`「Place search at the bottom if there's room」 |
| 中 | 顶栏没有统一的大标题收起，按钮散放 | `toolbars.md`「Minimize the number of groups」 |
| 中 | 消息文字选择用自己画的选择条（`TurnTextSelection`，28 处引用） | `edit-menus.md`「Prefer the system-provided edit menu」 |
| 低 | 列表行没有左滑操作 | `designing-for-ios.md › Best practices` |
| 低 | 长按菜单里的操作，主界面上不一定都有入口 | `context-menus.md`「Always make context menu items available in the main interface」 |

### 2.3 视觉与手艺

| 级别 | 问题 | 依据 |
| --- | --- | --- |
| 高 | **主按钮是黑底白字，代码注释写着「与 Claude 一致」**。HIG 的主按钮用主色铺底；技能的手艺镜头也要求「没有理由的样子就是模板」 | `buttons.md › Style`；`liquid-glass.md`「color the background rather than the symbol」；`SKILL.md › Lens 3`「Is it a template?」 |
| 高 | **光晕有三种出处**：屏幕边缘流光、顶栏标记、摄像头开孔小光圈。另外 HIG 明确说不要做把人目光引向灵动岛的元素，摄像头开孔光圈正是 Android 上的同类做法 | `SKILL.md › Lens 3`「Is the boldness spent in one place?」；`live-activities.md`「Don't add elements to your app that draw attention to the Dynamic Island」 |
| 中 | 图标三套混用，粗细不跟文字 | `SKILL.md › Lens 3`「Icons share one visual language」 |
| 中 | 卡片（`Card(` 58 处）和分隔线（181 处）多，iOS 更常用分组列表 | `lists-and-tables.md`「Prefer displaying text in a list or table」 |
| 中 | 写死颜色：提示条底、8 种图标块、状态文字 | `color.md`「Avoid hard-coding system color values」 |
| 低 | 浮层阴影 3 档（`EtaElevation`），玻璃本身已经有层次 | `liquid-glass.md`「Glass stacked on glass blurs the hierarchy」 |

### 2.4 交互

| 级别 | 问题 | 依据 |
| --- | --- | --- |
| 中 | 32 个空状态里只有 6 个给了下一步按钮 | `writing.md`「Provide clear next steps on any blank screens」 |
| 中 | 加载有 23 处转圈、6 处骨架；本机小模型下载、Linux 环境安装要确认都显示百分比 | `progress-indicators.md`「When possible, use a determinate progress indicator」 |
| 中 | 同一个结果有时弹框、有时提示条、有时行内（20 号文 T12 已统计） | `feedback.md` |
| 低 | 生成式 AI 部分基本合规：做不可撤销的事先问、能重答、能换模型 | `generative-ai.md` |

### 2.5 文案

| 级别 | 问题 | 依据 |
| --- | --- | --- |
| 中 | 中文界面里的英文术语（4918 条字符串中）：API 60、Root 50、Agent 43、MCP 31、Linux 30、Token 23、Subagent 20、JSON 15、OSS 12、SSE 9 | `inclusion.md`「Avoid using specialized or technical terms without defining them」；`SKILL.md › Lens 5`「Names come from what people control and recognize, not from how the system is built」 |
| 中 | 确认框的套话：「确定删除……？此操作无法撤销。」（例：Subagent 删除框里还写着文件路径 `agents/%1$s.md`） | `alerts.md`「Write a title that clearly and succinctly describes the situation」「Include informative text only if it adds value」 |
| 低 | 英文版按钮、标题的大小写没统一 | `writing.md`「Adopt capitalization rules … apply them consistently」 |

### 2.6 要保住的

- 玻璃只在浮层上（10 处，内容区没有）；
- 48dp 触控；
- 系统字体、一种字体；
- 全部 `sp`；
- 导航字号封顶 1.3 倍；
- 主体对比度高；
- 有统一的「关闭动画」开关和触感表（`EtaFeedback.kt`）；
- 读屏：209 处说明、27 处合并朗读；
- 通知走 Android 16 实况（`ProgressStyle`），带「停止」「允许 / 拒绝」按钮——和 iOS 的实时活动是一回事，方向对；
- 引导五步，每步能跳过，最后一步「试跑」边做边教——正合 `onboarding.md`「Teach through interactivity」；
- 用量图有读屏说明；
- 分享走系统分享面板（13 处）。

## 3. 总体思路

**一句话**：

- 导航、顶栏、弹层、列表、控件换成 iOS 26 的样子和尺寸；
- 颜色、气泡、首页内容留给四套主题；
- 整个 App 只留一个招牌——**代理替你操作手机时的屏幕边缘流光**，其余都安静。

依据：`SKILL.md › Lens 3`「One signature element, everything around it quiet」；`branding.md`「Express your brand with familiar components」。

```
首页（手机）                          对话页                              设置
┌─────────────────────────┐         ┌─────────────────────────┐         ┌─────────────────────────┐
│ 对话              (🎙)(✎)│ 大标题34 │ (‹)    帮我订明天的票  (…) │ 17半粗  │ (‹)                     │
│ ┌─────────────────────┐ │         │        DeepSeek V4 ⌄     │ 12次级  │ 设置                     │ 大标题34
│ │ 有什么要我做的？      │ │ 输入卡   │                         │         │ ┌─🔍 搜索设置──────────┐ │
│ └─────────────────────┘ │         │            你的消息 ▢    │         │ └─────────────────────┘ │
│ 今天                     │ 13次级  │ ▸ 想了 3 次 · 5 步       │ 过程一行 │ 模型                     │ 13次级
│ ┌─────────────────────┐ │         │ 回答正文 17……            │         │ ┌─────────────────────┐ │
│ │ 对话标题        10:24 │ │ 白卡    │ 52 tok/s · 4.8s         │ 12三级  │ │[▣] 服务商      3 个 ›│ │ 灰底白卡
│ │ 预览一行……            │ │         │                         │         │ │[▣] 模型预设        › │ │
│ └─────────────────────┘ │         │ ░░░░ 滚动边缘渐隐 ░░░░░░  │         │ └─────────────────────┘ │
│ ░░░░ 滚动边缘渐隐 ░░░░░░  │         │ (+) ( 输入消息……      ) (↑)│ 玻璃    │ 对话与记忆               │
│ ( 💬对话 ⌘任务 👤我 ) (🔍)│ 玻璃底栏 │                         │         │ ……                      │
└─────────────────────────┘         └─────────────────────────┘         └─────────────────────────┘
```

宽屏（≥ 840dp）：底栏变成 iPad 式侧边栏（图标 + 文字，顶上搜索）；对话页最宽 720dp 居中。

## 4. 令牌

### 4.1 字号（`EtaTypography.kt`）

对照 iOS 默认字号表（`typography.md › Specifications › Large (default)`），单位仍是 `sp`，跟系统字号走。

| 用途 | 现在 | iOS 样式 | 改成 |
| --- | --- | --- | --- |
| 一级 / 二级页大标题 | 24 粗；Miuix 24 → 17 | Large Title 34/41 | **34/41 粗**，滚动收成 17 半粗居中 |
| 区块标题 | `title2` 20/28 | Title 2 22/28；Title 3 20/25 | 22/28 粗；新增 `title3` 20/25 半粗 |
| 手记日期、看板数字（现写死 44） | 44 | — | 进令牌 `display` 44（保留主题个性，判断） |
| 弹窗标题 | 18 | Headline 17 半粗 | 17 半粗 |
| 顶栏标题 | 17 半粗 | Headline | 不变 |
| 正文 | 16/26 | Body 17/22 | **17/26**（中文行距宽一点，判断） |
| 列表行标题 | 16 中粗 | Body 17 常规 | **17 常规** |
| 菜单条目 | 15 | Body 17 | **17**（冲突，第 16 节） |
| 按钮小字 | — | Callout 16/21 | 新增 `callout` |
| 次要说明 | 14 | Subheadline 15/20 | 15/20 |
| 行下说明 | 13 | Footnote 13/18 | 不变 |
| 分组小标题 | 12 中粗 | Footnote 13 | 13 常规、次级色、**标成读屏标题** |
| 统计小字、时间戳 | 11 | Caption 2 11/13 | 不变，颜色从 `textQuiet` 换成 `textTertiary` |
| 底栏文字 | 12 | 系统约 10，HIG 最小 11 | 11 中粗 |
| 角标数字 | 9 | 最小 11 | 11 |

另外：

- 64 处写死字号全部换成令牌，`FontAuditTest` 加一条「不许写死 `.sp`」。
- 字号很大时，行尾的时间、数字挪到标题下面，不截断（`typography.md`「Consider adjusting your layout at large font sizes」）。

### 4.2 颜色（`EtaColors.kt`、`EtaPresetColors.kt`）

| 项 | 现在 | 改成 |
| --- | --- | --- |
| 对话页、首页底 | 纯白 | 纯白（= iOS `systemBackground`） |
| 设置、我、列表类页面底 | 纯白 + 白卡片 | **浅灰 `#F2F2F7` + 白卡片**（= iOS 分组背景；冲突，第 16 节）。四套主题各自换一个带主题色倾向的浅灰 |
| 深色三层 | 经典：`#161616` / `#1F1F1F` / `#262626`；其他三套各带色相 | 经典：**`#000000` / `#1C1C1E` / `#2C2C2E`**（iOS），越靠前的浮层越亮；其他三套保留色相，按同样的「三层、越前越亮」排（冲突，第 16 节） |
| 主色 | 经典 `#B4532F` | **`#AD4F2C`**：白底 5.34、灰底 4.79（原色在灰底 4.46，不到 4.5）。其他三套主色在灰底上都 ≥ 6，不动 |
| 主色用在哪 | 发送、选中、排队、上下文圆环、链接…… | 只给：主按钮底色、选中的底栏图标、链接、未读角标（`branding.md`「Apply your app's accent color judiciously」） |
| `textQuiet` | 经典浅 `#9E9B96`（2.77） | 只许用在禁用态；文字一律 `textTertiary` |
| `danger` 在下沉底 | 4.39（灰底 4.33、浅红底 4.11） | 浅色加深到 `#C62F2F`：白底 5.46、下沉底 4.96、灰底 4.89、浅红底 4.65 |
| 主色字在浅主色底（经典浅） | 4.29 | 主色改成 `#AD4F2C` 后是 4.60，达标，不用再改 |
| 品牌色底上的白字（经典浅） | 3.12 | 品牌色只做图形（圆环、爪印），不放字 |
| 写死的颜色 | 提示条底、8 种图标块、状态文字 | 语义令牌，深浅各一份 |
| 高对比度 | 无 | 跟系统：描边加深到 ≥ 3:1，玻璃改不透明，次级文字换成主文字色 |

### 4.3 间距、圆角、阴影（`EtaSpacing`、`EtaShapes`、`EtaElevation`）

- **页边距**：手机 16、宽屏 24，不变（iOS 也是 16）。四套主题不再各自改页边距（19 号文第 2 节「12 / 18 / 8 / 20dp」那行只留给消息和卡片内部）。
- **行高**：最小 48（≥ 44pt），不变；分组行之间不加间距，用缩进分隔线。
- **圆角要「同心」**：浮在屏幕边上的东西（底栏、浮动面板、输入胶囊），圆角 = 屏幕圆角 − 离屏幕边的距离。
  - 依据：`toolbars.md`「corner radii that are concentric with bar corners」。
  - 现成的：`AdaptivePageLayout.kt` 已经读了设备屏幕圆角（`readBottomScreenCornerRadiusPx`），直接用。
- **阴影**：内容层不要阴影；玻璃浮层只留一档很淡的阴影；`EtaElevation` 从 3 档减到 1 档（判断）。

### 4.4 动效（`EtaMotion.kt`、`EtaTransitions.kt`、`navigation/EtaNavigationMotion.kt`）

| 场景 | 改成 |
| --- | --- |
| 二级页推入 / 返回 | iOS 式：新页从右推入，上一页左移约 1/3 并变暗；跟手返回 |
| 首页 → 对话 | 同上（现在是瞬间换，20 号文 T1） |
| 底部面板 | 从下滑上；下滑跟手关；拉到全屏时背后页面缩小一点 |
| 警告框 | 1.1 → 1 放大 + 淡入 |
| 菜单 | 从按钮位置展开 |
| 底栏切换 | 只淡入新页 |
| 关闭动画 | 一律淡入淡出；32 处写死时长收进令牌 |

### 4.5 触感

现有触感表（`EtaFeedback.kt`）基本对得上 iOS 的三类，只改三处：

1. 切底栏、分段、滑杆刻度用「选择」（`SEGMENT_TICK`）；
2. 任务失败、需要你处理用「通知·警告 / 错误」（`REJECT`），现在都是 `Confirm`；
3. 删除、清空这类危险动作确认时用「警告」。

依据：`playing-haptics.md`「Use system-provided haptic patterns according to their documented meanings」。

## 5. 控件逐个对照

### 5.1 图标

- **换库**：改用 **Material Symbols Rounded**（Apache 2.0，可变字体，能调粗细，圆头笔画，最接近 SF Symbols 的观感——判断）。
- **粗细**：跟旁边文字一致（17 号配 400，15 号以下配 500）。
- **实心 / 线框**：底栏和选中态用实心，其余线框。
- **一套到底**：Material 线框 / 圆角 / 实心、Miuix 图标四种来源合成一套。

依据：`tab-bars.md`「Prefer filled symbols」；`icons.md`。

### 5.2 控件表

| 控件 | 现在（数量） | iOS 对应 | 改法 | 依据 |
| --- | --- | --- | --- | --- |
| 按钮 `EtaButton` | 117；主按钮黑底白字，另有浅色、透明、主色字、危险 5 种 | 主按钮（主色铺底）、普通（灰底主色字）、纯文字、危险（红字） | 主按钮改主色铺底白字（第 16 节）；5 种减到 4 种；一屏最多 1–2 个主按钮；耗时操作按钮里转圈 | `buttons.md › Style`、`› Mobile` |
| 开关 | 68 | 开关（只在列表行里） | 样子照 iOS（圆钮、开是主色）。行外的 6 处（定时任务行尾、技能行、工具卡、角色世界书、模型行）都在行里，保留 | `toggles.md`「Use the switch toggle style only in a list row」 |
| 下拉选择 | 57 | 弹出按钮：行右侧显示当前值 + `⌃⌄`，点了在行旁边弹菜单，当前项打勾 | 统一成这一种；`EtaWindowSpinnerPreference`（小窗里选）去掉 | `pop-up-buttons.md`「Give people a way to predict a pop-up button's options」 |
| 胶囊选择 `EtaChoiceChip` | 19 | 2–5 个互斥项 → 分段控件；更多 → 弹出按钮 | 电脑会话权限预设、定时任务周期、子代理设置等逐个换 | `segmented-controls.md`「Limit the number of segments」 |
| 分段 `EtaSegmented` | 5 | 分段控件 | 样子照 iOS（灰底、白色滑块） | 同上 |
| 页内标签 + 左右滑页 | 服务商详情 1 处、`HorizontalPager` 2 处 | 顶部分段控件，内容不左右滑 | 换分段控件 | `segmented-controls.md`「Consider a segmented control to switch between closely related subviews」 |
| 单选 / 复选 | 4 / 5 | iOS 没有单选圈和复选框：选一个 → 行尾打勾；多选 → 编辑模式左侧圆圈 | 换成打勾行；多选沿用「选择对话」的圆圈样式 | `menus.md`「Consider using a checkmark」 |
| 日期时间 | 定时任务编辑页用系统日历对话框 | 行内紧凑日期选择：行右侧显示日期，点开在原地展开 | 换成行内展开；分钟按 5 分钟一档 | `pickers.md`「Avoid switching views to show a picker」「Use a compact date picker」「less granularity when specifying minutes」 |
| 滑杆 | 7 | 滑杆，两端放小图标 | 样子照 iOS；刻度触感 | `sliders.md` |
| 输入框 | 91 | 分组行里的输入框（无边框、左标签右内容）或独立圆角框 | 设置类表单改成分组行内；**每个都指定键盘类型**（网址、数字、邮箱、密码）和回车键；有内容时右侧「清除」钮；密钥框（21 处）保持遮挡 | `text-fields.md`、`virtual-keyboards.md` |
| 搜索框 `EtaSearchField` | 17 | 圆角灰底 + 放大镜 + 占位字 + 清除 + 「取消」 | 获得焦点时右侧出「取消」；有范围的加分段（设置搜索：全部 / 外观 / 模型……） | `search-fields.md`「Use a scope bar」 |
| 转圈 | 23 | 活动指示器 | 能知道进度的改进度条（小模型下载、Linux 安装、备份恢复） | `progress-indicators.md` |
| 骨架 | 6 | 系统没有骨架，但允许「尽快显示点东西」 | 保留，颜色跟分组底 | `loading.md`「Show something as soon as possible」 |
| 空状态 | 32（有按钮 6） | 内容不可用视图：图标 + 标题 + 一句说明 + 一个按钮 | 每个都给下一步按钮 | `writing.md`「Provide clear next steps on any blank screens」 |
| 卡片 `EtaCard` / `Card(` | 12 / 58 | 分组列表 | 文字为主的卡片改分组列表；只有图片为主（角色卡、生图、常用任务）保留卡片 | `lists-and-tables.md`、`collections.md` |
| 分隔线 | 181 | 从文字起点开始的细线 | 统一缩进 | `lists-and-tables.md` |
| 角标 | 16 | 红底白字椭圆，只用于重要的事 | 未读、需要你处理用红；数量类不用角标 | `tab-bars.md`「Reserve badges for critical information」 |
| 下拉刷新 | `EtaPullRefresh`（玻璃圆钮） | 系统转圈在列表顶上 | 去掉玻璃（它在内容层） | `materials.md`「Don't use Liquid Glass in the content layer」 |
| 折叠 / 展开 | 工作过程、分组折叠 | 展开三角 / 「显示更多」 | 一屏最多一个展开钮的规矩不适用于列表（判断），保留；统一三角图标 | `disclosure-controls.md` |
| 图片查看 `ChatImageViewer` | 全屏，有飞入飞出 | 全屏看图：点一下隐藏工具栏，下拉关闭 | 加「点一下隐藏工具」；下拉关 | `going-full-screen.md`「Prioritize content by temporarily hiding toolbars」 |
| 分享 | 系统分享面板 13 处 | 系统分享面板 | 不变 | `activity-views.md` |
| 文字选择 | 消息用自定义选择 `TurnTextSelection` | 系统编辑菜单 | 能用系统选择的地方用系统（判断：要先查当初为什么自定义，可能是长消息性能） | `edit-menus.md` |

### 5.3 弹层分工（`EtaSheet`、`coui/EtaCouiOverlays`、`EtaOverlay`、`EtaContextMenu`、`EtaToast`）

| 种类 | 用在 | 样子 |
| --- | --- | --- |
| **警告框** | 删除不能恢复的东西、退出未保存、严重错误 | 居中小框；标题一句话；最多 2–3 个按钮；危险按钮红字，一定有「取消」；不用「确定」 |
| **操作菜单** | 长按、「…」、「+」、下拉选择 | 玻璃菜单，从手指或按钮处展开，17 号字，危险项红色放最后，最多一级子菜单 |
| **底部面板** | 选模型、来源、子代理进度、附件、二维码、技能详情、导入预览、编辑类小表单 | iOS 26 浮动面板：半屏时四边留缝、四角圆、玻璃底；拉上去全屏；拖动条；下滑关；左上「取消」右上「完成」 |
| **整页** | 长表单（服务商新建、定时任务编辑、角色编辑） | 推入的二级页，不放在弹窗里 |
| **顶部小胶囊** | 后台完成、已复制等跨页结果 | 玻璃小胶囊从顶部滑下，2 秒消失（判断） |

依据：`modality.md`、`alerts.md`、`sheets.md`、`context-menus.md`、`feedback.md`。

全 App 约 100 处弹窗按这张表逐个归类（第 8 节每页写了数量）。**这和「全部居中小框」的现行规矩冲突**，见第 16 节。

### 5.4 非苹果控件怎么换（2026-12-08 补）

**原则**

1. **每种 iOS 控件只写一个封装**，放 `ui/components/`，调用处一次换完。
2. 换完**删掉旧封装**，加一个守门测试（和 `FontAuditTest` 一样）：源码里不许再出现下面这些：
   - 旧封装：`EtaChoiceChip`、`EtaRadioButtonPreference`、`EtaCheckboxPreference`、`EtaWindowSpinnerPreference`；
   - 安卓控件：`DatePickerDialog`；
   - 安卓图标：`MoreVert`、`ArrowBack`。
3. **系统自己的界面不换**（HIG 本来就要求用系统提供的组件，在 Android 上系统组件就是 Android 的）：
   - 权限弹窗；
   - 分享面板；
   - 文件选择器；
   - 输入法；
   - 通知栏和实况通知外观；
   - 快捷设置磁贴；
   - 返回手势；
   - 状态栏、导航条。

**替换表**

| # | 非苹果控件（在哪 · 多少） | 换成的 iOS 控件 | 怎么做 |
| --- | --- | --- | --- |
| 1 | Material 胶囊选择 `EtaChoiceChip`（电脑会话 12、定时 2、子代理 2、服务商模型 2、助手 1） | 互斥 2–5 项 → **分段控件**；更多或文字长 → **弹出按钮**；当开关用的（如电脑提醒「完成 / 要批准 / 提问 / 出错」4 个胶囊）→ **一组开关行** | 分段用 Miuix 现成的 `GlassSegmentedTabRow`；弹出按钮见第 4 条 |
| 2 | 单选圆圈（4） | **打勾行**：选中那行右边一个主色 ✓ | 自己写 `EtaCheckmarkRow`，很小 |
| 3 | 复选框（5） | 单个是否 → **开关**；多选列表 → **打勾行**；编辑模式多选 → **左侧圆圈** | 圆圈用 Miuix `Checkbox`（本身就是圆的），改成实心勾 |
| 4 | 三种下拉：浮层 45、小窗 7、小窗列表 5 | 一种 **弹出按钮行**：行右边显示当前值 + `⌃⌄`，点了菜单贴着行弹出，当前项打勾 | Miuix `GlassDropdownPreference` + `GlassPopupItem`（自带打勾和子菜单）改样式 |
| 5 | 系统日历对话框（定时任务一次性日期）+ 小窗里的时间滚轮 | **行内紧凑日期时间**：行右边两个灰底小胶囊「12月9日」「09:30」，点了在行下方原地展开——日期是月历、时间是滚轮（分钟 5 分钟一档） | 滚轮用 Miuix `NumberPicker`；月历自己画（7 列网格） |
| 6 | 页内标签 + 左右滑（服务商详情 1） | **分段控件**，内容不左右滑 | `GlassSegmentedTabRow`。看图、角色主视觉的左右滑是翻图片，保留（iOS「照片」也这样） |
| 7 | 数字输入框（4：界面缩放、电脑定时 2、上下文窗口） | 小范围整数 → **步进器「− 3 +」**；上下文窗口 → 弹出按钮选常见档位 + 「自定义」 | 步进器自己写；界面缩放随外观精简删掉 |
| 8 | 底部提示条（103）+ 界面里的系统 Toast | **原地反馈**（按钮变「✓ 已复制」、行内状态）；跨页结果 → **顶部玻璃小胶囊**，带「撤销」时胶囊里放按钮 | 胶囊基于现有 `EtaFloatingSurface` 自己写；后台服务里看不到界面时的系统 Toast 保留 |
| 9 | 当选择器用的居中小框（`EtaSheet` 42） | **底部面板**：拖动条、下滑关、半屏 / 全屏两档、半屏时四边留缝 | Miuix `GlassBottomSheet` 现成（拖动条、下滑关、预测返回、渐进模糊头、外边距都有）；**缺两样自己补**：半屏 / 全屏两档；浮起时底部两角也要圆（它现在底角是直的） |
| 10 | Miuix 灰底带浮动标签的输入框（91） | 表单里 → **分组行内输入**（左标题、右输入、无边框）；单独的 → 圆角灰框 + 右侧「清除」 | 行内输入自己写 `EtaFormField`；单独的用 Miuix `GlassTextField`；全部补键盘类型 |
| 11 | 按压效果：卡片「下沉」（HyperOS 的 `Sink`）、水波纹 | **行按下变灰、按钮按下变淡**，松手恢复；卡片长按才浮起 | 统一一个按压效果，替掉 `PressFeedbackType.Sink` 和 ripple |
| 12 | 安卓图标：竖三点 `⋮`（1）、箭头 `←`（6）、展开 `⌄`（15） | `…`（圆圈里横三点）、`‹`、弹出按钮用 `⌃⌄`、折叠用 `›` 转 90° | 随换图标库一起改 |
| 13 | 开关颜色（主色） | iOS 默认**绿色**（浅 `#34C759`、深 `#30D158`）；开 / 关也看圆钮位置，不只靠颜色 | `toggles.md`「Change the default color of a switch only if necessary」。要不要绿见第 16 节第 18 条 |
| 14 | 下拉刷新的玻璃圆钮 | 列表顶上的普通转圈 | 去掉玻璃 |
| 15 | 四种主题底栏 | **浮动玻璃底栏 + 右端搜索圆钮** | Miuix `GlassNavigationBar` 现成，自带 `trailingAction`（右端圆钮）和隐藏动画；「下滚收成小胶囊」要自己加 |
| 16 | 各页顶栏 | **大标题 34 → 收起 17** | Miuix `GlassTopAppBar` 现成，调字号、按钮成组 |
| 17 | 角标（16） | 红底白字椭圆，11 号 | Miuix `Badge` 现成 |
| 18 | 能算进度却在转圈的地方 | **进度条** | Miuix `LinearProgressIndicator` 现成 |
| 19 | （没有）列表左滑 | **左滑删除 / 归档、右滑置顶** | 自己写；用在对话列表、模型预设、记忆、世界书、共享文件夹 |
| 20 | 长按菜单（无预览） | **菜单 + 被按的东西浮起作为预览** | 在现有 `EtaContextMenu` 上加 |
| 21 | （没有）滚动条 | 长列表滚动时右侧细滚动条 | Miuix `VerticalScrollBar` 现成；低优先 |

**工作量**

- Miuix 现成的 10 个：分段、底部面板、底栏带右圆钮、顶栏、带勾菜单项、滚轮、圆形复选、进度条、角标、滚动条。
- 要自己写的 8 个：打勾行、行内输入、步进器、行内日期时间、左滑操作、顶部小胶囊、菜单预览、底部面板两档 + 四角圆。
- 第 1–7、10–14、17、18 条放进第 2 期（控件）。
- 第 8、9、20 条放第 4 期（弹层）。
- 第 15、16、19 条放第 3 期（导航外壳）。

## 6. 导航外壳

| 项 | 现在 | 改成 | 依据 |
| --- | --- | --- | --- |
| 底栏 | 四套四个样子 | 一个浮动玻璃胶囊；图标 + 单字标签；选中实心 + 主色；主题只换颜色 | `tab-bars.md › Phone` |
| 搜索 | 首页顶行 → 全部对话页 | 底栏右端独立玻璃圆钮，点开直接聚焦（对话 + 设置一起搜） | `tab-bars.md`「dedicated search tab at the trailing end」 |
| 下滚 | 底栏不动 | 对话列表下滚时底栏收成小胶囊，上滚或点它恢复 | `tab-bars.md`「minimize the tab bar」 |
| 宽屏 | 左侧竖栏 | iPad 式侧边栏 | `sidebars.md` |
| 顶栏 | 各页各样 | 大标题 34 → 滚动收成 17 居中；返回是单独玻璃圆钮「‹」；右侧按钮进同一个玻璃胶囊；超过两个收进「…」 | `toolbars.md` |
| 滚动边缘 | 顶栏透出模糊；关模糊时退实色 | 顶部、底部各一条「模糊 + 渐隐」带，栏本身不铺底色；关模糊时保留实色退路 | `layout.md › Visual hierarchy`；`scroll-views.md › Scroll edge effects` |
| 返回 | 系统手势 + 左上角 + 「横移返回」 | 不变：Android 两边都能滑，iOS 26 也支持页面任意处横滑返回 | 技能范围规则 |
| 底栏编辑 `HubBarEditor` | 选两个可选格 | 保留（iPad 上 HIG 也鼓励自定义标签栏，默认 ≤ 5 个） | `tab-bars.md › Tablet`「Let people customize the tab bar」 |

## 7. 对话页（AI 专有部件）

| 部件 | 现在 | 改成 | 依据 |
| --- | --- | --- | --- |
| 顶栏 `HomeConversationTopBar` / `ThemeConversationHeader` | 四套主题四种；模型选择在输入框旁 | 「‹」+ 居中标题 17 半粗 + 下一行模型名 12（点开选模型面板）+「…」（新对话、查找、导出、分享、设置） | `toolbars.md` |
| 输入区 `AgentChatInputBar` / `ChatComposerSurface` | 输入胶囊里放模型、上下文圆环、工具 | 左「+」玻璃圆钮（附件、相机、技能、命令）；中间玻璃胶囊输入框；右主色实心圆形发送钮（空时变语音）；上下文圆环挪到顶栏模型名旁 | `liquid-glass.md`「color the background」 |
| 「+」菜单 | Miuix 普通弹出列表（20 号文 T10） | 统一玻璃菜单 | `context-menus.md` |
| 排队条 `AgentChatQueueStrip` | 输入栏上方胶囊 | 保留；样子跟顶部小胶囊一致 | — |
| 等首字 `PendingReplyIndicator` | 一行提示 | 保留；用活动指示器 + 「正在连接 / 排队 / 读上下文」 | `progress-indicators.md`「display a description that provides additional context」 |
| 工作过程 `AgentWorkProcess` / `TurnProcessFold` | 折叠一行摘要，展开时间线 | 保留结构；摘要行用「▸ 想了 3 次 · 5 步」+ 展开三角；运行中的那一步用活动指示器；失败步红色图标 + 文字 | `disclosure-controls.md`、`generative-ai.md`「Factor processing time into your design」 |
| 工具条目 `AgentToolActivity` | 时间线节点 | 保留；36dp 可点区补到 44 | `accessibility.md` |
| 任务完成卡 `TaskCompletionCard` | 卡片 + 文字按钮（主要的主色） | 保留卡片（它是结果）；按钮改成一个主按钮 + 一个普通按钮 | `buttons.md` |
| 来源 `MessageSourcesSheet` | 胶囊 → 居中小框 | 胶囊 → 底部面板（半屏） | `sheets.md` |
| 统计小字 `ChatStatsPopover` | 11sp 等宽，最淡色（经典浅 2.77:1），点开小窗 | 颜色换 `textTertiary`（≥ 4.98）；字号进令牌 | `accessibility.md › Vision` |
| 子代理 `SubagentActivitySheet` | 行 → 面板 | 行 → 底部面板，可拉全屏 | `sheets.md` |
| 工作流卡 `WorkflowRunCard` | 卡片 | 保留，状态用图标 + 文字，不只靠颜色 | `color.md`「Avoid relying solely on color」 |
| 长按消息 | 菜单 | 菜单 + 消息浮起作为预览 | `context-menus.md`「Prefer a graphical preview」 |
| 查找 `ChatFindDialog` | 居中小框 | 顶栏变成搜索框，键盘上方「上一个 / 下一个」（判断：iOS 网页查找的样子） | `search-fields.md` |
| 选择多条 `ConversationSelectionControls` | 自有样式 | iOS 编辑模式：左侧圆圈，底部工具栏放操作 | `lists-and-tables.md`「Let people edit a table」 |
| 回答操作 | 复制、重答、换模型重答 | 不变；复制后按钮原地变「✓」 | `generative-ai.md`「Make it easy for people to refine or revert」 |

## 8. 逐页

表里「弹 / 提 / 框」= 该区域弹窗 / 提示条 / 输入框数量。没写的都按第 4–7 节的通用规则改（字号、分组列表、顶栏、弹层分工、图标）。

### 8.1 底栏页

| 页 | 现在 | 改成 |
| --- | --- | --- |
| 对话首页·经典 | 输入卡 + 对话列表 | 大标题「对话」+ 语音、新对话两个钮；输入卡；按日期分组的列表（白卡）；左滑删除 / 归档、右滑置顶 |
| 对话首页·留白 | 一句提问 + 输入框 + 3 条最近 | 结构不变；导航、顶栏统一 |
| 对话首页·看板 | 刊头 + 两栏 + 最近 5 条 | 结构不变；44 号数字进令牌；两栏在 200% 字号时变一栏 |
| 对话首页·手记 | 日期 + 一周 + 当天对话 | 结构不变；纯文字导航改成统一底栏 |
| 全部对话 `ConversationPanePanel` | 搜索、分组、多选、归档 | 顶上常驻搜索框；分组列表；编辑模式多选；删除走「最近删除」+ 撤销，不弹框 |
| 任务 `TasksScreen` | 进行中、常用任务卡（弹 4 提 2） | 分段控件「进行中 / 常用 / 已完成」；常用任务保留卡片（有图标、能放桌面）；长按菜单的操作在卡片「…」里也有 |
| 电脑 `DesktopSessionsScreen` | 最近 + 按工作区分组（可收起） | 分组列表；分组可收起用展开三角；连接状态条放顶栏标题下 |
| 定时 `ScheduledTasksScreen` | 权限条 + 列表 + 行尾开关（弹 4 提 7） | 分组列表；行尾开关保留；权限条改成列表顶上的「需要你处理」行（带红点） |
| 终端 `ConsoleScreen` / `UserTerminalScreen` | 控制台 + 块式；键条；工具条 36dp | 保持深色等宽（内容层）；工具条按钮补到 44；会话列表改底部面板 |
| 角色 `CharacterLibraryScreen` | 2:3 竖版卡片 | 保留卡片网格（图片为主）；导入走底部面板 |
| 技能 `AgentSkillsScreen` | 列表 + 开关（弹 5 提 3） | 分组列表；导入预览改底部面板；分享改系统分享 |
| 记忆 `AgentMemoryScreen` | 顶部开关预算 + 文档；阅读 / 编辑切换 | 分段控件「阅读 / 编辑」放顶栏下；编辑时顶栏右侧「完成」主按钮 |
| 图片 `ImageGenGalleryScreen` | 三列方格；长按删；右上清空 | 保留三列；删除给撤销；清空用警告框 |
| 我 `MeHubTab` | 刊头 → 模型 → 能力格 → 任务 / 底栏 / 用量 / 引导 → 九组设置 | 大标题「我」+ 刊头；能力格保留（图标块网格）；九组设置挪到「设置」一个入口里（第 12 节），「我」只放常用的 |

### 8.2 设置与外观

| 页 | 现在（弹 / 提 / 框） | 改成 |
| --- | --- | --- |
| 设置 `SettingsScreen` | 9 组 56 行（弹 5、提 10） | iPhone「设置」样式：顶上搜索框、每行左侧彩色图标块、右侧当前值 + ›；分组重排（第 12 节） |
| 设置搜索 `SettingsSearch` | 独立页 | 合进设置页顶上的搜索框（获得焦点时整页变搜索结果） |
| 外观 `AppearanceSettingsScreen` | 约 20 项 | 约 8 项（第 12.2 节） |
| 配色 `AppearanceColorSection` | 焦糖、壁纸、8 预设、自定义 | 保留；色块网格选中打勾 |
| 主题 `ThemePresetPreference` | 四套 | 保留；每套给一张缩略图 |
| 摄像头光圈 `CameraRingSettingsScreen` | 对着开孔调位置大小 | 看第 16 节第 11 条：去掉则整页删 |
| 悬浮助手 `AssistantOverlaySettingsScreen` | 设置 | 分组列表 |
| 上下文压缩、对话标题、模型预设 | 各自页面 | 分组列表；模型预设左滑删除 |
| 触感、语言、助手扩展、关于 | 行 | 分组列表；「关于」里放诊断导出、渲染诊断、版本 |

### 8.3 模型与服务商

| 页 | 现在 | 改成 |
| --- | --- | --- |
| 服务商列表 `ModelProviderListScreen` | 列表（弹 7、框 12，四个服务商页合计） | 分组列表：「已启用 / 未启用」；行左侧服务商图标块 |
| 服务商详情 `ModelProviderDetailScreen` | 页内标签 + 左右滑 | 顶部分段「连接 / 模型」；连接表单改分组行内输入框；网址框用网址键盘、密钥框用密码键盘 |
| 新建服务商 | 页面 | 整页表单，右上「保存」主按钮，未填必填项时灰 |
| 远程导入模型 `RemoteModelImportSheet` | 小框 | 底部面板全屏，编辑模式多选 |
| 社区目录 `CommunityCatalogScreens` | 列表 | 分组列表 + 搜索 |
| 账号登录 `ProviderAccountControls` | 按钮 | 一个主按钮「登录」，登录中按钮里转圈 |

### 8.4 工具、扩展、系统

| 页 | 改成 |
| --- | --- |
| 工具 `AgentToolsScreen` / `ToolCard` | 卡片改分组列表；每行开关 |
| 网页工具 `WebToolsSettingsScreen` | 分组列表 |
| MCP `McpServersScreen`（弹 4、框 4） | 名字改「外部工具（MCP）」；新建改整页表单；删除用警告框，正文去掉「此操作无法撤销」套话 |
| 子代理 `SubagentSettingsScreen`（框 4、胶囊 2） | 名字改「分身」或「子助手」（第 11 节）；胶囊换分段；删除框去掉文件路径 |
| 系统增强 `SystemEnhanceScreen` | 分组列表 |
| 权限 `PermissionHealthScreen` | 每个权限一行：状态（✓ / 需要开启）+ 一个「去开启」按钮；按钮明确说会打开系统设置 |
| 操作安全 `ActionSafetyScreen` | 应用列表 + 搜索；选中打勾 |
| 操作记录 `ActionTimelineScreen` | 按时间分组列表；清除用警告框 |
| 任务证据 `TaskEvidenceStorageScreen` | 分组列表 |
| 本地诊断 `LocalDiagnosticsScreen` | 挪进「关于 → 诊断」 |
| 本地小模型 `FastLayerScreen` | 分组列表；下载用进度条（有百分比）；报告用表格行 |
| 用量 `UsageScreen` | 图表保持简单常见的柱状；加「以表格查看」给读屏 |
| 备份 `DataBackupScreen` | 分组列表；导出导入用系统文件选择；进度条 |

### 8.5 语音

| 页 | 改成 |
| --- | --- |
| 语音设置 `SpeechSettingsScreen` 及识别、播报、OSS 子页（下拉 11、提 5） | 分组列表；下拉统一成弹出按钮；服务商字段改行内输入框 |
| 语音控制 `SpeechControls` | 5 处 36dp 按钮补到 44；录音中有波形 + 「停止」，录音状态用读屏实时播报 |
| 试听 | 播放中按钮变「停止」（已是），用系统音量 |

### 8.6 电脑会话（DSH，仅自用）

| 页 | 现在（弹 20、提 10、胶囊 12、框 14） | 改成 |
| --- | --- | --- |
| 电脑对话 `DesktopChatScreen` | 复用聊天组件 | 跟第 7 节同步 |
| 工作台面板 `DesktopDeskSheets` | 团队看板、上下文、耗时 | 底部面板，分段切换三块 |
| 会话控制 `DesktopSessionControls` | 权限预设等胶囊 | 胶囊换分段或弹出按钮 |
| 提问 `DesktopQuestionSheet` | 面板 | 底部面板；选项是打勾行 |
| 文件 `DesktopFilesSheet` | 预览 | 底部面板全屏；图片、PDF 用全屏查看 |
| 定时 `DesktopSchedulesScreen` | 列表 + 胶囊 5 | 分组列表；周期用弹出按钮 |
| 连接设置 `DesktopBridgeSettingsScreen` | 分区 | 分组列表；常驻通知三档用分段 |

### 8.7 终端与 Linux

| 页 | 改成 |
| --- | --- |
| Linux 环境 `LinuxEnvironmentScreen` | 安装用进度条（有阶段文字）；失败说原因 + 「重试」 |
| 文件 `LinuxFilesScreen` | iOS「文件」式列表：图标 + 名字 + 大小日期 |
| 共享文件夹 `SharedFoldersScreen` | 分组列表；左滑移除 |
| 工作区 `WorkspaceScreen` | 导入导出结果原地显示（已区分成败） |
| 守护任务、会话列表 | 小框 → 底部面板 |

### 8.8 角色与生图

| 页 | 改成 |
| --- | --- |
| 角色详情 `CharacterDetailScreen` / `CharacterHero` | 主视觉保留（模糊头像底是内容层，合规）；按钮补到 44 |
| 角色编辑 `CharacterEditorScreen`（框 26） | 整页表单，分组行内输入；长文本字段推入单独编辑页 |
| 世界书、人设、记忆 | 分组列表；左滑删除 |
| 角色阅读 `CharacterReaderDialog` | 小框 → 全屏面板 |
| 导入、二维码、分享 | 底部面板；分享走系统 |
| 生图设置 `ImageGenSettingsScreen`（下拉 7、框 10） | 分组列表；下拉换弹出按钮 |
| 生图卡片 `GeneratedImageMessageCard` | 10 处写死字号进令牌；长按菜单：保存、分享、删除 |

### 8.9 其他

| 页 | 改成 |
| --- | --- |
| 浏览器 `AgentBrowserScreen` | 地址栏放底部（iOS Safari 的位置）；前进后退在底栏 |
| 引导 `OnboardingScreen` | 五步保留；每步一行：图标块 + 标题 + 说明 + 按钮；当前步高亮；完成打勾 |
| 首页空状态 `HomeEmptyState` | 建议胶囊保留 |

## 9. 系统层面

| 项 | 现在 | 改成 | 依据 |
| --- | --- | --- | --- |
| 启动 | 系统启动画面，等外观配置读完才出首帧（`StartupSplash.kt`） | 不变；启动画面只放图标，不放字、不做品牌展示；重开时回到上次的对话 | `launching.md`「Downplay the launch experience」「Restore the previous state」 |
| 引导 | 新装自动弹一次，五步可跳过 | 不变；另加「情境小提示」：第一次进电脑会话、第一次开定时任务时各一条一次性提示，代替在引导里讲 | `onboarding.md`「Consider providing a collection of context-specific tips」 |
| 权限说明 | 引导和权限页里各有说明 | 每个权限的说明写清「用它做什么」；页面上只放一个按钮，并写明会跳到系统设置；不在系统弹窗前加误导性的自制弹窗 | `privacy.md`「Include only one button and make it clear that it opens the system alert」 |
| 通知 | 运行中实况（进度、停止、允许 / 拒绝）、定时、电脑提醒、后台命令、朗读 | 方向对；内容精简到一眼能看懂：标题是任务名、正文是「第 3 / 8 步 · 打开微信」；完成后显示结果几秒再收起；需要你处理的才响铃 | `live-activities.md`「Focus on important information that people need to see at a glance」；`managing-notifications.md`「accurately representing the urgency」 |
| 通知里的隐私 | — | 锁屏时不显示消息正文、验证码等敏感内容 | `notifications.md`「Avoid including sensitive … information」 |
| 桌面小组件 `ChatWidget` | 「写消息」+ 进行中任务数 / 步数；一种尺寸 | 加小、中两种尺寸：小 = 进行中任务的进度；中 = 进度 + 最近 2 个对话；跟系统深浅色和动态取色 | `widgets.md`「Prefer dynamic information」「Offer widgets in multiple sizes」 |
| 长按图标快捷方式 | 新对话、语音 + 最近对话 | 不变；每个快捷方式配图标；最近对话那几条不要频繁变（判断：按置顶优先） | `home-screen-quick-actions.md`「Avoid making unpredictable changes」 |
| 屏幕边缘流光 | 运行时亮，三档 + 亮度 | **招牌**，保留；减成开 / 关；跟「关闭动画」时改成静态描边。2026121102 起只在 AI 操作你眼前的屏幕时亮，后台干活交给流体云（见 27 号） | `motion.md` |
| 顶栏标记、摄像头光圈 | 两种额外的光 | 建议去掉（第 16 节） | `live-activities.md`「Don't add elements … that draw attention to the Dynamic Island」 |
| 悬浮胶囊、接管小窗 | 悬浮窗 | 玻璃胶囊，和顶部小胶囊同一样子；最小 44 | `liquid-glass.md` |
| 语音浮层 | 浮层 | 玻璃面板；识别中的文字实时显示 | — |
| 折叠屏 | 只按宽度 600 / 840 断点 | 读折痕（`WindowInfoTracker` / `FoldingFeature`）：半折时上半屏看对话、下半屏放输入；不把按钮放在折痕上 | `designing-for-iphone-duo.md`「Adapt your layout when the device folds」「Account for asymmetry」 |
| 实体键盘 | 只有终端处理按键 | 对话页：回车发送、Shift+回车换行；Ctrl+F 查找、Ctrl+N 新对话、Ctrl+K 搜索；按住 Ctrl 显示快捷键表（Android 自带） | `keyboards.md` |

## 10. 无障碍清单（每期验收都要过）

1. 8 套配色所有文字 ≥ 4.5:1（大字 ≥ 3:1），用脚本算，写进测试。
2. 所有可点元素 ≥ 44dp（现约 20 处不够）。
3. 页面标题、分组小标题标成读屏标题；图标按钮都有说明；装饰图标不进读屏。
4. 200% 字号：不截断重要文字，横排变竖排，四套主题截图。
5. 「关闭动画」：全部动画变淡入淡出或直接变。
6. 高对比度：描边 ≥ 3:1、玻璃不透明。
7. 不只靠颜色：状态都有图标或文字。
8. 图表有表格视图。
9. 读屏顺序：对话页 顶栏 → 消息 → 输入；底栏可用自定义操作切换（已有）。
10. 内容变化要读出来：运行状态、排队数、错误（现在只有 3 处 `liveRegion`）。

## 11. 文案

1. **术语表**（主界面讲人话，高级页可括注英文）：

| 现在 | 主界面里改成（建议） | 高级页 |
| --- | --- | --- |
| Agent | 胖小胖 | 不变 |
| Subagent | 分身 | 分身（Subagent） |
| MCP | 外部工具 | 外部工具（MCP） |
| Token / token | 用量 | token |
| API 密钥 | 密钥 | API 密钥 |
| Root | 不变（用户都这么叫，判断） | — |
| SSE、JSON、OSS、Base64 | 只出现在高级页 | — |

2. **按钮说会发生什么**：
   - 「删除对话」，不写「确定」；
   - 同一个动作全流程同一个词：「归档」→「已归档」。
3. **警告框**：
   - 标题直接问「删除"XX"？」；
   - 正文只写有用的后果（「角色图片和剧情记忆会一起删除，已有对话保留」）；
   - 删掉「此操作无法撤销」套话——有「最近删除」的东西本来就能恢复；
   - 不写文件路径。
4. **错误**：
   - 说哪里出错、怎么办，不道歉；
   - 按钮写「重试」「去设置」。
5. **英文版**：按钮、菜单、标题统一用 Title Case。

## 12. 设置重排

### 12.1 设置目录（9 组 56 行）

| 现在 | 改成 |
| --- | --- |
| 模型 / 对话与记忆 / 扩展 / 工具 / 后台执行 / 通用 / 系统助手 / 权限与增强 / 关于 | 顶部：账号（服务商）一行 → **常用**：模型、对话与记忆、外观、语音 → **能力**：工具、外部工具、技能、分身、系统助手 → **后台**：后台执行、定时、权限与增强 → **通用**：触感、语言、数据与备份 → **关于**（版本、诊断、证据存储、渲染诊断） |

依据：`settings.md`「Put general, infrequently changed settings in your custom settings area」「prefer letting people modify task-specific options without going to your settings area」。

和任务相关的选项挪到用的地方，例如「对话标题生成」挪到对话页「…」菜单的「对话设置」。

### 12.2 外观页（约 20 → 约 8 项）

| 设置项 | 处理 | 理由 |
| --- | --- | --- |
| 界面主题（四套） | 留 | App 个性 |
| 配色 | 留 | 品牌色 |
| 深色 / 浅色 / 跟随系统 | 留，默认跟随，放最下（第 16 节） | HIG 反对，Android 用户需要 |
| 纯黑 | 删 | 深色改纯黑后多余 |
| 9 种调色风格 | 删 | Material 概念 |
| 玻璃 4 档 | 改成「更清透 — 默认 — 更着色」3 档滑杆；不支持模糊、省电、高对比时自动不透明 | iOS 26.1 起有「清透 / 着色」，据报道 iOS 27 改滑杆 |
| 模糊样式 | 删（固定渐进） | 一种够了 |
| 运行发光 3 档 + 亮度 + 标记 2 处 | 合成「运行流光：开 / 关」 | 招牌只留一个 |
| 界面缩放 | 删 | 跟系统「显示大小」 |
| 高刷新率 | 删 | 跟系统 |
| 预测返回 | 删 | 跟系统 |
| 横移返回 | 留，默认开 | iOS 26 也有 |
| 统计、折叠过程、任务完成提醒 | 留，挪进「对话与记忆」 | 不是外观 |
| 渲染诊断 | 挪进「关于 → 诊断」 | 开发用 |

## 13. 四套主题（改 19 号文第 2 节）

| 19 号文第 2 节的行 | 改成 |
| --- | --- |
| 导航样式 | 删：统一玻璃底栏，只换颜色 |
| 首页 | 保留差异（内容层） |
| 对话页顶栏 | 删：统一 |
| 你发的消息 | 保留差异（内容层） |
| 间距、宽度、圆角 | 页边距统一 16；只留消息、卡片内部的圆角和最宽差异 |
| 「我」刊头 | 保留差异（内容层） |
| 新增：分组背景浅灰 | 每套一个带色相的浅灰（判断：经典 `#F2F2F7`，留白偏青、看板偏蓝、手记偏粉，各自验对比度） |

## 14. 涉及的文件（粗估）

| 部分 | 主要文件 | 规模 |
| --- | --- | --- |
| 令牌 | `ui/theme/*` | 小，影响全 App |
| 图标 | 约 600 处 import | 大，机械替换 |
| 控件 | `EtaButton`、`EtaControls`、`EtaSelectionPreferences`、`EtaDropdownPreference`、`EtaChoiceChip`、`EtaSegmented`、`EtaSearchField`、`EtaListGroup`、`EtaPreferenceRow`、`ListEmptyState`、`EtaPullRefresh` | 中 |
| 弹层 | `EtaSheet`（42）+ 其他小框约 60、`EtaToast`（103）、`coui/EtaCouiOverlays`、`EtaOverlay`、`EtaContextMenu` | 大 |
| 导航与顶栏 | `MainHub`、`ThemedHub`、`GlobalSearch`、`AdaptiveTopAppBar`、`GlassPageTopBar`、`TopBarBackdrop`、`coui/EtaCouiPage`、`navigation/*` | 中 |
| 对话页 | `AgentChatBody`、`ChatMessageItem`、`AgentChatInputBar`、`ChatComposerSurface`、`HomeConversationTopBar`、`ChatStatsPopover`、`MessageSourcesSheet`、`ChatFindDialog`、`ConversationSelectionControls` | 中 |
| 各页 | 第 8 节约 70 个页面文件 | 大 |
| 系统层面 | `ChatWidget`、`AgentExecutionService`（通知文案）、`AgentAmbientGlow`、`CameraRingSettingsScreen`、`LauncherChatShortcuts` | 中 |
| 字符串 | 三种语言：术语、按钮、警告框、删掉的设置项 | 中 |
| 测试 | `FontAuditTest`、`MainHubScreensTest`、`ThemeBrowseFlowsTest`、`AppearanceColorsScreensTest`、真机模式截图；新增对比度测试、44dp 测试 | 中 |

## 15. 分期

按技能的顺序：无障碍 → 惯例 → 手艺 → 打磨。每期一到两个版本，每期装给你看。

| 期 | 内容 | 验收 |
| --- | --- | --- |
| 1 · 无障碍与令牌 | 字号表、64 处写死字号、颜色修正（`textQuiet`、`danger`、主色）、深色三层、高对比度、读屏标题、44dp、角标 11 | 对比度测试、44dp 测试、200% 截图 |
| 2 · 控件 | 按钮、开关、弹出按钮、分段、打勾行、日期、输入框键盘、搜索框、空状态按钮、换图标库 | 控件截图逐个对 |
| 3 · 导航外壳 | 统一底栏 + 搜索钮 + 收起；大标题顶栏；滚动边缘；转场；宽屏侧边栏；折叠屏 | 四套主题截图 |
| 4 · 弹层 | 警告框 / 菜单 / 底部面板 / 整页分工，约 100 处归类；提示条 103 处改原地反馈或顶部胶囊；删除对话改「最近删除」+ 撤销 | 逐处清单打勾 |
| 5 · 对话页 | 顶栏、输入区、工作过程、来源、统计、查找、多选、长按预览、键盘快捷键 | 真机录屏 |
| 6 · 各页与设置 | 第 8 节逐页；设置重排；外观精简 | 逐页截图 |
| 7 · 系统层面与文案 | 通知文案、小组件两尺寸、光晕收口、情境提示、术语表、警告框文案、英文大小写 | 通知截图、三语核对 |

## 16. 需要你拍板的（括号里是建议）

| # | 问题 | 选项 |
| --- | --- | --- |
| 1 | 浅色背景（现行：纯白） | A 全部纯白 / **B 对话页纯白，设置 / 我 / 列表页浅灰分组底** |
| 2 | 弹窗（现行：全部居中小框） | A 全部居中小框 / **B 按 5.3 节分工：确认和报错用小框，选择和编辑用 iOS 26 浮动底部面板（四边留缝，不贴底），长表单用整页** |
| 3 | 深色底 | A 保留暖炭灰 / **B 经典用 iOS 纯黑三层，其他三套保留色相** |
| 4 | 四套主题的底栏、对话页顶栏 | **A 统一** / B 各自保留 |
| 5 | App 内深浅色开关 | A 删 / **B 留，默认跟随系统** |
| 6 | 菜单字号（现行 15） | **A 17** / B 15 |
| 7 | 正文字号 | **A 17** / B 16 |
| 8 | 搜索位置 | **A 底栏右端** / B 首页顶行 |
| 9 | 主按钮颜色（现行黑底，「与 Claude 一致」） | **A 主色铺底** / B 保留黑底 |
| 10 | 删除对话 | **A 不弹框，给撤销 +「最近删除」保留 30 天** / B 保留确认框 |
| 11 | 摄像头开孔光圈、顶栏发光标记 | **A 去掉，只留屏幕边缘流光** / B 保留 |
| 12 | 术语（11 节的表） | **A 主界面讲人话，高级页括注英文** / B 不改 |
| 13 | 外观设置精简（12.2 节） | 逐行同意 / 不同意 |
| 14 | 设置目录重排（12.1 节） | **A 按表** / B 不动 |
| 15 | 提示条 | **A 能原地反馈的改原地，其余顶部小胶囊** / B 保持底部提示条 |
| 16 | 图标库 | **A Material Symbols Rounded** / B 保留现有 |
| 17 | 消息文字选择 | **A 先查当初为什么自定义，能换系统的就换** / B 不动 |
| 18 | 开关颜色（5.4 节第 13 条） | **A iOS 绿**（已定） / B 主色 |

回我编号 + 选项就行（比如「1B 2B 3A …」），没选的按建议做。第 1、2、6、9 条会推翻你以前定的规矩，请特别看。拍板后我先做第 1 期。

## 17. 风险

1. **「不像安卓」**：底部面板、灰底设置、纯黑深色都是 iOS 的样子。
2. **性能**：
   - 底栏收起、面板玻璃会多几块要录制的背景；
   - 中低端机沿用「不支持就不透明」的退路；
   - 20 号文 F3 先量。
3. **字号变大**：一屏内容少约 6%；看板两栏、手记一周日历在小屏要变一栏。
4. **工作量**：弹层（约 100 + 103 处）和图标（约 600 处）是全 App 替换，分期做，每期能单独回退。
5. **测试**：截图全部重做；新增对比度和 44dp 测试。

## 18. 出处

- Apple Design Skill：https://github.com/dickwu/apple-design-skill （文中 `xxx.md` 都在它的 `references/hig/` 下，是苹果官网原文的副本）
- 苹果 HIG 标签栏：https://developer.apple.com/design/human-interface-guidelines/tab-bars
- 苹果「采用液态玻璃」：https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass
- iOS 27 评测（标签栏、玻璃设置）：https://www.macstories.net/stories/ios-and-ipados-27-review/2/
- iOS 27 设计爆料：https://9to5mac.com/2026/05/13/ios-27s-new-design-leak-sounds-a-lot-like-what-ive-been-wanting-most/
- 同类技能（仅比较）：https://github.com/ehmo/platform-design-skills 、https://github.com/justinwetch/HIGAgentSkills
- 对比度：按 WCAG 公式从 `EtaColors.kt`、`EtaPresetColors.kt` 的十六进制色值算出（脚本：遍历 8 套配色 × 8 种文字色 × 4 种底色）。

## 19. 定稿值（实现以本节为准，覆盖前文所有「判断」）

### 19.1 字号令牌（`EtaTypography.kt`，单位 sp，系统字体）

| 令牌 | 字号 / 行高 | 字重 | 用在 |
| --- | --- | --- | --- |
| `largeTitle`（新） | 34 / 41 | Bold | 一级、二级页大标题 |
| `title1` | 28 / 34 | Bold | 角色名等主视觉标题 |
| `title2` | 22 / 28 | Bold | 区块标题、`markdownH1` |
| `title3`（新） | 20 / 25 | SemiBold | `markdownH2`、卡片大标题 |
| `display` | 44 / 50 | Bold | 手记日期、看板数字（替掉写死的 44） |
| `headline` / `topBarTitle` / `dialogTitle` | 17 / 22 | SemiBold | 收起后的顶栏标题、弹窗标题、`markdownH3` |
| `body` | 17 / 26 | Regular | 回答、你发的消息 |
| `rowTitle` | 17 / 22 | Regular | 列表行标题 |
| `menuItem` | 17 / 22 | Regular | 菜单条目 |
| `callout`（新） | 16 / 21 | Regular | 按钮文字 |
| `subhead` | 15 / 20 | Regular | 次要说明 |
| `footnote` | 13 / 18 | Regular | 行下说明、分组小标题、分组脚注、`menuSummary` |
| `caption` | 12 / 16 | Regular | 时间、标签 |
| `micro` | 11 / 13 | Regular | 统计小字、角标数字、底栏文字（底栏用 Medium） |
| `mono` | 13 / 20 | Regular | 代码、终端 |

### 19.2 颜色（`EtaColors.kt`、`EtaPresetColors.kt`）

新增令牌 `groupedCanvas`（分组页底）、`switchOn`（开关开）；`groupedPageBackground` 改成读 `groupedCanvas`。

| 令牌 | 经典 浅 | 经典 深 | 留白 浅 | 看板 浅 | 手记 浅 | 其他三套 深 |
| --- | --- | --- | --- | --- | --- | --- |
| `canvas`（对话、首页底） | `#FFFFFF` | **`#000000`** | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` | 不变 |
| `groupedCanvas`（新） | **`#F2F2F7`** | `#000000` | **`#EEF4F0`** | **`#EEF2F8`** | **`#F5EEF3`** | = 各自 `canvas` |
| `surface`（分组里的白卡） | `#FFFFFF` | **`#1C1C1E`** | 不变 | 不变 | 不变 | 不变 |
| `surfaceRaised`（浮层） | `#FFFFFF` | **`#2C2C2E`** | 不变 | 不变 | 不变 | 不变 |
| `surfaceSunken`（输入框、搜索框底） | **`#F2F2F7`** | **`#2C2C2E`** | 不变 | 不变 | 不变 | 不变 |
| `outline`（分隔线） | 不变 | **`#38383A`** | 不变 | 不变 | 不变 | 不变 |
| `outlineStrong` | 不变 | **`#48484A`** | 不变 | 不变 | 不变 | 不变 |
| `accent` | **`#AD4F2C`** | 不变 | 不变 | 不变 | 不变 | 不变 |
| `danger` | **`#C62F2F`**（四套浅色都改） | 不变 | `#C62F2F` | `#C62F2F` | `#C62F2F` | 不变 |
| `switchOn`（新） | **`#34C759`** | **`#30D158`** | 同经典 | 同经典 | 同经典 | `#30D158` |

已算过的对比度：

- 分组底上：三级文字 4.90 / 5.64 / 5.36 / 5.66，主色 4.79 / 6.21 / 6.48 / 6.50，危险色 4.78–4.89（顺序：经典 / 留白 / 看板 / 手记）。
- 经典深色：三级文字在 `#1C1C1E` 上 6.36、在 `#2C2C2E` 上 5.21；主色 6.73；危险色 5.52。
- 开关绿在白底只有 2.22，但开 / 关同时看圆钮位置，不只靠颜色，iOS 也是这样，可以接受。

其他颜色规则：

- `textQuiet` 只给禁用态；`ChatStatsPopover` 等文字改 `textTertiary`。
- 品牌色底上不放字。
- 提示条底、8 种图标块颜色、状态文字的十六进制全部收进令牌，深浅各一份；图标块颜色不变。
- 「纯黑」开关删掉后，`AppearanceSettings` 里的旧字段保留读取但不再生效（不做数据迁移）。

### 19.3 尺寸

| 项 | 值 |
| --- | --- |
| 页边距 | 16dp；宽屏 ≥ 600dp 时 24dp |
| 分组卡片 | 圆角 20dp；组间距 24dp；组上方小标题 `footnote` 次级色，下边距 6dp；组下方脚注 `footnote`，上边距 6dp |
| 列表行 | 最小高 48dp；左图标块 30dp、圆角 7dp、离文字 12dp；分隔线从文字起点开始（有图标时 16 + 30 + 12 = 58dp，没有时 16dp） |
| 可点区 | 最小 44dp（图标可以小，点击区补足） |
| 按钮 | 胶囊形；常规高 44dp；页面底部的主操作 50dp；小号 34dp（点击区仍 44）；一屏最多 1–2 个主按钮 |
| 开关 | 52 × 32dp |
| 分段控件 | 高 32dp，胶囊形（`GlassSegmentedTabRow`） |
| 步进器 | 100 × 36dp，两半各 50，点击区 44 |
| 底栏 | Miuix `GlassNavigationBar` 默认高度；右端搜索圆钮用 `trailingAction`；离屏幕底边、左右各 16dp；圆角按同心规则 |
| 顶栏 | 大标题区 52dp + 小标题栏 44dp；玻璃圆钮 44dp |
| 底部面板 | 半屏档 = 屏幕高 50%；全屏档 = 状态栏下 10dp；半屏时四边留 8dp、四角圆角 = 屏幕圆角 − 8（读不到时 32dp）；全屏时只有上两角圆 |
| 顶部小胶囊 | 状态栏下 8dp；高 44dp；自动消失 2 秒，带按钮的 4 秒 |
| 角标 | 高 18dp 红底白字，`micro` 加粗，最少 18dp 宽 |

### 19.4 图标

- 用 **Material Symbols Rounded**（Apache 2.0）的 SVG，**只转 App 里实际用到的图标**，生成 Compose `ImageVector`，放 `ui/components/EtaSymbols.kt`。
  - 来源：google/material-design-icons 仓库的 `symbols/` 目录；参数：粗细 400、尺寸 24、线框和实心两份。
  - 生成脚本：放 `etax/tools/`，许可证说明放在生成文件开头。
- 不用字体文件（太大），不引用 SF Symbols 或任何苹果素材。
- 选中的底栏项、开着的状态用实心；其余线框。
- 替换表：`MoreVert`/`MoreHoriz` → `more_horiz`（放在圆钮里）；`ArrowBack` → `chevron_left`；展开 `ExpandMore` → 弹出按钮用 `unfold_more`、折叠用 `chevron_right` 旋转 90°。
- 换完后删 `material-icons-extended` 依赖和 Miuix 图标的引用（Miuix 组件内部自带的除外）。

### 19.5 动效（`EtaMotion` 令牌）

| 场景 | 值 |
| --- | --- |
| 推入 / 返回 | 350ms 或等效弹簧（阻尼 1.0）；上一页左移 30%，盖一层 10% 黑；跟手返回 |
| 底部面板 | 弹簧阻尼 0.86，约 450ms；下滑超过 25% 高度或速度够快就关 |
| 警告框 | 250ms，1.1 → 1 + 淡入；关时 150ms 淡出 |
| 菜单 | 从锚点 0.9 → 1 + 淡入，200ms |
| 顶部小胶囊 | 从上滑入 300ms，滑出 200ms |
| 底栏收起 | 250ms |
| 关闭动画时 | 以上全部换成 150ms 淡入淡出；没有缩放和位移 |

### 19.6 实现中的几条定规（原来标「判断」的）

- **消息「选择文字」**（`TurnTextSelection`）：保留。它和 iOS「信息」的「选择文本」是同一种做法——长按菜单 → 打开整轮全文自由选择。只把打开方式改成全屏底部面板，选择用系统的选择手柄和编辑菜单。
- **查找**（`ChatFindDialog`）：顶栏变成搜索框，键盘上方一条「↑ ↓ 第 2 / 7 个 完成」。
- **长按图标快捷方式**：最近对话按「置顶优先、再按最近」排，最多 3 条。
- **术语**：按第 11 节的表；Root 不改。
- **底部面板里放长表单**：不放。超过 4 个输入框的改整页推入。
- **左右滑翻页**：只保留看图和角色主视觉。
- **单选、复选、胶囊**：按 5.4 节逐条换，不留旧控件。

## 20. 实现记录（Codex 填）

| 期 | versionCode | 提交 | 做了什么 | 和方案不一样的地方、原因 |
| --- | --- | --- | --- | --- |
| 1 | 2026120901 | [`78fc448`](https://github.com/Lmin2419/eta-background/commit/78fc448) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48148310768) | 正文改为 17sp，大标题改为 34sp；设置按主题使用分组底色，读屏能按标题跳转，小按钮的触控区域补到 44dp。 | 第 1 期先停用摄像头光圈预览动画，整页移除属第 7 期。 |
| 2 | 2026120902 | [`1fbd2ec`](https://github.com/Lmin2419/eta-background/commit/1fbd2ec) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48168667214) | 开关改为绿色；单选、列表选择和日期选取都有统一控件，搜索框可直接取消。图标改用按需生成的 Material Symbols Rounded。 | 保留 Android 输入法的回车语义；本地 Windows 的平台差异另记于版本说明。 |
| 3 | 2026120903 | [`102c3ac`](https://github.com/Lmin2419/eta-background/commit/102c3ac809de19ef7fa8c4930cd795015738b4fc) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48174091011) | 手机底栏右侧可直接搜索；向下滚动收起底栏。宽屏使用侧栏，对话支持半折布局和列表滑动操作。 | 保留 Android 系统返回手势；玻璃不可用时使用实色控件。 |
| 4 | 2026120904 | [`1cf89ed`](https://github.com/Lmin2419/eta-background/commit/1cf89edba5b6866dc688ca9bd30268e36b078076) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48185590801) | 选择和短编辑使用可拉伸面板，长表单整页编辑。删除的对话可撤销，也可在 30 天内从「全部对话 → 最近删除」恢复。 | 打开或保存时清理过期记录；不为清理单独启动后台服务。 |
| 5 | 2026120905 | [`616db00`](https://github.com/Lmin2419/eta-background/commit/616db00c9527de962e26436a98c4c913b89c8ba6) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48194719298) | 对话顶栏显示模型和上下文用量，查找可跳到上一处或下一处；实体键盘回车发送，Shift + 回车换行。手机和电脑对话沿用各自原有操作。 | 输入法正在组字时保留回车；文字选择使用系统手柄和编辑菜单。 |
| 6 | 2026120906 | [`256b264`](https://github.com/Lmin2419/eta-background/commit/256b2648f6c858edd32fff4a0fb5a973b250b985) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48214723933) | 设置首页可直接搜索；「我」收拢为常用入口。外观保留主题、配色、玻璃和流光等选项，角色长文单独编辑，浏览器地址栏移到底部。对话菜单可分享 Markdown，电脑会话的团队、上下文和耗时在同一面板内切换。 | 旧偏好仍可读取；删去的界面选项不再覆盖系统设置。 |
| 7 | 2026120907 | [`a7a6bdf`](https://github.com/Lmin2419/eta-background/commit/a7a6bdf) · [CI](https://github.com/Lmin2419/eta-background/actions/runs/48221777689) | 运行流光只留屏幕边光，摄像头光圈、顶部光条和设置页删除；后台通知正文缩短、锁屏用公开版本；小组件列最近两条对话；三语文案按术语表统一。 | 流光亮度固定「柔和」，只留开 / 关（第 16 节第 11 条）。首次 CI 一项语音入口测试超时，重跑通过。 |
| 二轮 | 2026120908 | Claude 接手（Codex 暂停），见 24 号第 7 节 | 底部面板头部改成「标题 + 取消 / 完成」或右上 ✕，去掉底部关闭和可见的展开钮（读屏有展开 / 收起操作）；设置首页每行补齐图标并加测试；引导页、底栏编辑、用量上限的黑底胶囊换成主色按钮、弹出菜单和打勾行；底栏文字封顶 1.3 倍；过期文案和注释修正；英文说明改回句子写法、设置首页标题统一 Title Case；200% 字号色板名不再截断；语音入口测试分段等待。 | 底栏没做「长按放大查看器」：长按已用于打开底栏编辑，改为字号封顶 1.3 倍、单行显示。 |
| 二轮补修 | 2026120909 | Claude，见 24 号「交付记录」 | 用户真机反馈电脑会话「新会话」选工作模式、模型拉不到底：`EtaSheet` 由固定半屏高改为跟内容走、最高到状态栏下，向上拖铺满；普通一列的内容传 `scrollContent = true` 在面板里滚动（20 处），自带列表的不传；工作模式列表去掉 420dp 上限。整页表单 `EtaFormPage` 不再把按钮交给下面面板的头部。删掉的外观开关（刷新率、预测返回、语音光晕强度）不再读旧值。「最近删除」补单条和全部彻底删除（先确认）。真机触摸事件测试 `EtaSheetGestureTest`、`RecentlyDeletedSheetTest`。 | 第 4 期把面板定为半屏高，内容长的面板没有滚动，属于实现遗漏，不是方案要求。 |
| 第三轮 | 2026120910 | Claude，见 24 号「交付记录」 | 补 57 个页面的逐页点击巡检 `PageCrawlTest`（每个控件点一遍、长按一遍、进二级面板再点，开关和下拉重开页面看是否保存），CI 单独一个 job「页面巡检」。查出并修了：角色收藏后星标仍是空心（第 2 期换图标时两种状态都写成 `Star`）；技能、定时任务、世界书条目、工具卡的行尾开关读屏只念「开关」，`EtaSwitch` 加 `label`；子代理设置「自定义分身」分组标题写死英文；技能行「更多操作」用的 Miuix 下拉（读屏念成单选按钮）换成 `EtaContextMenu`，删除标红。 | 无。 |
| 真机反馈 | 2026120911 | Claude，见 24 号「交付记录」 | 电脑会话页搜索框：第 3 期把顶栏图标统一成 `EtaToolbarActions`（最多两个，多的收进「⋯」），搜索钮因此进了菜单，手机上看起来是没了；改为搜索框常驻列表顶上，顶栏只留新建、设置。已完成的对话弹键盘时输入框压住最后的回答：列表底部留白变大时只在生成中跟底，空闲时改为按留白增量上推。引擎后台触摸 `INPUT_REJECTED` 自愈（e54，与界面改版无关）。 | 无。 |
| 真机反馈 | 2026121001 | Claude，见 24 号「交付记录」 | 输入框单行文字上下居中：对话输入胶囊（手机对话、电脑会话共用）和悬浮窗补充说明框由顶对齐改为居中（原来偏上约 3dp）；设置页搜索框底色和分组底同色看不见，改半透明灰。新增量具 `FieldAlignmentProbe`，页面巡检每一屏、每个弹层都量输入框，单行框偏差超过 1.5dp 判失败。图标扁平化（桌面图标、爪印、字标头像、侧栏方块），见 [25 号方案](25-flat-icons.md)。 | 无。 |
| 第二轮核对 | 2026121101 | Claude，见 [26 号](26-hig-audit-round2.md) | 用户要求按苹果设计再核一遍：新增量具 `HigProbe`（字号、对比度、截断、贴边、可点区；巡检每屏量，`HigSweepTest` 六种外观各量一遍），量出来的和截图看出来的逐条改。大标题从 26 挪到 16 和卡片边对齐，分组标题、页首说明挪到 32；下拉值按标题宽度分配；三级字 `#63615E`；空状态去掉看不见的圆底；新增 `controlFill` 给分段控件和搜索框；用量页卡片压大标题（锚点滚动）修掉；分身页英文标题、提供商表单提示、工作区浮行等；四套深色三级字提亮（面板搜索框占位字过 4.5）、底部面板头部跟随页面主题、菜单最宽 320（长选项不截断） | 灰底按钮不换 `controlFill`（经典浅色珊瑚字 4.14 不到 4.5）；大标题对齐靠放宽顶栏内容层实现，Miuix 不开放标题内缩参数 |
| 运行提示 | 2026121102 | Claude，见 [27 号](27-running-indicator.md) | 用户反馈顶部流光去掉后不知道任务在跑。四周流光只在 AI 拿着屏幕操作权时亮（接管时开场流光、交还时亮一下），后台干活不亮、交给流体云，状态栏短字有计划时显示「3/7」；Android 16 上关了实况通知时状态栏下小胶囊兜底 | 不恢复顶部光条和摄像头光圈（第 16 节第 11 条 A 不变） |

### 第 4 期 · 弹层调用清单

对照第 3 期源码和第 4 期源码。行号固定在对应版本；一条操作按最终宿主归类。最近删除取代删除对话的警告框。

| 文件 / 函数 | 原调用（第 3 期） | 第 4 期归类 |
| --- | --- | --- |
| `ui/AppearanceSettingsScreen.kt` · `commitScale` | EtaWindowDialog L416 | 警告框 · EtaWindowDialog L416 |
| `ui/LocalDiagnosticsScreen.kt` · `LocalDiagnosticsContent` | EtaWindowDialog L51 | 警告框 · EtaWindowDialog L51 |
| `ui/NativeAssistantPreference.kt` · `NativeAssistantPreference` | EtaWindowDialog L57 | 底部面板 · EtaSheet L57 |
| `ui/SettingsScreen.kt` · `onServiceStateChanged` | EtaWindowDialog L1191 | 警告框 · EtaWindowDialog L1191 |
| `ui/TaskEvidenceStorageScreen.kt` · `StorageCleanupContent` | EtaWindowDialog L89 | 警告框 · EtaWindowDialog L89 |
| `ui/app/AgentAppRoot.kt` · `RoutedShell` | EtaWindowDialog L1651 | 警告框 · EtaWindowDialog L1654 |
| `ui/app/AgentAppRoot.kt` · `RoutedShell` | EtaCouiInputDialog L1664 | 底部面板 · EtaCouiInputDialog L1667 |
| `ui/app/AgentAppRoot.kt` · `RoutedShell` | EtaWindowDialog L1681 | 移除旧调用（改由页面、行内反馈或公共弹层处理） |
| `ui/app/AgentAppRoot.kt` · `RoutedShell` | EtaWindowDialog L1703 | 警告框 · EtaWindowDialog L1684 |
| `ui/app/AgentAppRoot.kt` · `RoutedShell` | EtaWindowDialog L1730 | 警告框 · EtaWindowDialog L1711 |
| `ui/app/ChatDeleteSelection.kt` · `chatDeleteSelectionAction` | EtaWindowDialog L35 | 警告框 · EtaWindowDialog L35 |
| `ui/app/ChatDeleteSelection.kt` · `chatDeleteSelectionAction` | EtaWindowDialog L37 | 警告框 · EtaWindowDialog L37 |
| `ui/app/LocalNetworkPermissionUi.kt` · `rememberLocalNetworkPermissionRequest` | EtaWindowDialog L51 | 警告框 · EtaWindowDialog L51 |
| `ui/app/hub/HubBarEditor.kt` · `HubBarEditorDialog` | EtaCouiDialog L62 | 底部面板 · EtaSheet L62 |
| `ui/components/AgentChatFileAttachments.kt` · `AgentAttachmentPickerButton` | EtaContextMenu L139 | 操作菜单 · EtaContextMenu L139 |
| `ui/components/AgentChatFileAttachments.kt` · `AgentAttachmentPickerButton` | EtaCouiInputDialog L182 | 底部面板 · EtaCouiInputDialog L182 |
| `ui/components/AgentChatInputBar.kt` · `ThinkingEffortChip` | EtaContextMenu L656 | 操作菜单 · EtaContextMenu L656 |
| `ui/components/ChatFindDialog.kt` · `ChatFindDialog` | EtaWindowDialog L50 | 警告框 · EtaWindowDialog L50 |
| `ui/components/ChatMessageItem.kt` · `AgentMessageBlock` | EtaSheet L842 | 底部面板 · EtaSheet L842 |
| `ui/components/ChatMessageItem.kt` · `AgentMessageBlock` | EtaContextMenu L854 | 操作菜单 · EtaContextMenu L854 |
| `ui/components/ChatMessageItem.kt` · `UserMessageBubble` | EtaContextMenu L479 | 操作菜单 · EtaContextMenu L479 |
| `ui/components/ChatStatsPopover.kt` · `ChatStatsPopoverPopup` | EtaSheet L337 | 底部面板 · EtaSheet L337 |
| `ui/components/ConversationGroupDialogs.kt` · `ConversationGroupDialogs` | EtaSheet L30 | 底部面板 · EtaSheet L30 |
| `ui/components/ConversationGroupDialogs.kt` · `ConversationGroupDialogs` | EtaSheet L47 | 底部面板 · EtaSheet L47 |
| `ui/components/ConversationGroupDialogs.kt` · `ConversationGroupDialogs` | EtaCouiInputDialog L64 | 底部面板 · EtaCouiInputDialog L64 |
| `ui/components/ConversationGroupDialogs.kt` · `ConversationGroupDialogs` | EtaWindowDialog L80 | 警告框 · EtaWindowDialog L80 |
| `ui/components/ConversationPanePanel.kt` · `ConversationPanePanel` | EtaSheet L321 | 底部面板 · EtaSheet L334 |
| `ui/components/ConversationPanePanel.kt` · `ConversationPanePanel` | EtaWindowDialog L347 | 底部面板 · EtaSheet L360 |
| `ui/components/ConversationPanePanel.kt` · `PaneTileRow` | EtaSheet L596 | 底部面板 · EtaSheet L613 |
| `ui/components/ConversationRowMenu.kt` · `ConversationRowMenu` | EtaContextMenu L26 | 操作菜单 · EtaContextMenu L26 |
| `ui/components/DesktopToolDetail.kt` · `DesktopFullResultLink` | EtaWindowDialog L288 | 底部面板 · EtaSheet L288 |
| `ui/components/DesktopToolDetail.kt` · `act` | EtaWindowDialog L619 | 警告框 · EtaWindowDialog L619 |
| `ui/components/EtaContextMenu.kt` · `EtaContextMenu` | EtaCouiMenu L115 | 操作菜单 · EtaCouiMenu L115 |
| `ui/components/EtaControls.kt` · `EtaOverlayDialog` | EtaCouiDialog L64 | 警告框 · EtaCouiDialog L64 |
| `ui/components/EtaControls.kt` · `EtaWindowDialog` | EtaCouiDialog L41 | 警告框 · EtaCouiDialog L41 |
| `ui/components/EtaDropdownPreference.kt` · `EtaDropdownPreference` | EtaContextMenu L90 | 操作菜单 · EtaContextMenu L90 |
| `ui/components/EtaSheet.kt` · `EtaSheet` | EtaCouiDialog L28 | 底部面板 · GlassBottomSheet L62 |
| `ui/components/EtaToolbarActions.kt` · `EtaToolbarActions` | EtaContextMenu L31 | 操作菜单 · EtaContextMenu L31 |
| `ui/components/HomeBackgroundTasks.kt` · `HomeTaskCapsule` | EtaPopover L139 | 操作菜单 · EtaPopover L139 |
| `ui/components/HomeConversationTopBar.kt` · `HomeConversationTopBar` | EtaCouiInputDialog L150 | 底部面板 · EtaCouiInputDialog L150 |
| `ui/components/HomeConversationTopBar.kt` · `ModelPopover` | EtaContextMenu L258 | 操作菜单 · EtaContextMenu L258 |
| `ui/components/HomeConversationTopBar.kt` · `ModelPopover` | EtaSheet L287 | 底部面板 · EtaSheet L287 |
| `ui/components/ItemDescriptionDialog.kt` · `ItemDescriptionDialog` | EtaWindowDialog L23 | 底部面板 · EtaSheet L23 |
| `ui/components/MessageSourcesSheet.kt` · `MessageSourcesPill` | EtaSheet L95 | 底部面板 · EtaSheet L95 |
| `ui/components/RegenerateWithModel.kt` · `RegenerateModelChooser` | EtaContextMenu L61 | 操作菜单 · EtaContextMenu L61 |
| `ui/components/RegenerateWithModel.kt` · `RegenerateModelChooser` | EtaSheet L73 | 底部面板 · EtaSheet L73 |
| `ui/components/SubagentActivitySheet.kt` · `SubagentActivityRow` | EtaSheet L158 | 底部面板 · EtaSheet L158 |
| `ui/components/TaskCompletionCard.kt` · `TaskCompletionCard` | EtaContextMenu L111 | 操作菜单 · EtaContextMenu L111 |
| `ui/components/TaskEvidenceContent.kt` · `open` | EtaWindowDialog L178 | 整页 · EtaFormPage L178 |
| `ui/components/TaskEvidenceContent.kt` · `open` | EtaWindowDialog L192 | 整页 · EtaFormPage L192 |
| `ui/components/coui/EtaCouiOverlays.kt` · `EtaCouiInputDialog` | 新增 | 底部面板 · EtaSheet L588 |
| `ui/pages/providers/ModelProviderDetailScreen.kt` · `ProviderConfigTab` | EtaOverlayDialog L466 | 警告框 · EtaOverlayDialog L466 |
| `ui/pages/providers/ModelProviderDetailScreen.kt` · `ProviderConfigTab` | EtaOverlayDialog L504 | 警告框 · EtaOverlayDialog L504 |
| `ui/pages/providers/ModelProviderListScreen.kt` · `ModelProviderListScreen` | EtaOverlayDialog L168 | 警告框 · EtaOverlayDialog L168 |
| `ui/pages/providers/ProviderModelsTab.kt` · `ProviderModelsTab` | EtaOverlayDialog L542 | 警告框 · EtaOverlayDialog L542 |
| `ui/pages/providers/ProviderModelsTab.kt` · `ProviderModelsTab` | EtaOverlayDialog L580 | 警告框 · EtaOverlayDialog L580 |
| `ui/pages/providers/ProviderModelsTab.kt` · `updated` | EtaOverlayDialog L974 | 整页 · EtaFormPage L974 |
| `ui/pages/providers/RemoteModelImportSheet.kt` · `RemoteModelImportSheet` | EtaSheet L61 | 底部面板 · EtaSheet L61 |
| `ui/screens/backup/DataBackupScreen.kt` · `BackupDialog` | EtaWindowDialog L266 | 底部面板 · EtaSheet L266 |
| `ui/screens/browser/AgentBrowserScreen.kt` · `navigate` | EtaWindowDialog L151 | 警告框 · EtaWindowDialog L151 |
| `ui/screens/browser/BrowserAddressBar.kt` · `BrowserOverflowMenu` | EtaContextMenu L253 | 操作菜单 · EtaContextMenu L253 |
| `ui/screens/characters/CharacterDetailScreen.kt` · `CharacterDetailScreen` | EtaWindowDialog L192 | 警告框 · EtaWindowDialog L192 |
| `ui/screens/characters/CharacterImportDialog.kt` · `CharacterImportDialog` | EtaCouiDialog L49 | 底部面板 · EtaSheet L49 |
| `ui/screens/characters/CharacterLibraryScreen.kt` · `CharacterLibraryScreen` | EtaCouiInputDialog L73 | 底部面板 · EtaCouiInputDialog L73 |
| `ui/screens/characters/CharacterQrPreference.kt` · `CharacterQrPreference` | EtaWindowDialog L70 | 底部面板 · EtaSheet L70 |
| `ui/screens/characters/CharacterReaderDialog.kt` · `CharacterReaderDialog` | EtaWindowDialog L34 | 整页 · EtaFormPage L32 |
| `ui/screens/characters/CharacterSharePreference.kt` · `CharacterSharePreference` | EtaWindowDialog L54 | 底部面板 · EtaSheet L54 |
| `ui/screens/desktop/DesktopDeskSheets.kt` · `DesktopContextSheet` | EtaSheet L184 | 底部面板 · EtaSheet L184 |
| `ui/screens/desktop/DesktopDeskSheets.kt` · `DesktopTeamSheet` | EtaSheet L110 | 底部面板 · EtaSheet L110 |
| `ui/screens/desktop/DesktopDeskSheets.kt` · `load` | EtaSheet L292 | 底部面板 · EtaSheet L292 |
| `ui/screens/desktop/DesktopFileReferenceDialog.kt` · `DesktopFileReferenceDialog` | EtaWindowDialog L42 | 底部面板 · EtaSheet L42 |
| `ui/screens/desktop/DesktopFilesSheet.kt` · `DesktopFilesSheet` | EtaSheet L98 | 底部面板 · EtaSheet L98 |
| `ui/screens/desktop/DesktopQuestionSheet.kt` · `submit` | EtaSheet L100 | 底部面板 · EtaSheet L100 |
| `ui/screens/desktop/DesktopSchedulesScreen.kt` · `act` | EtaWindowDialog L260 | 底部面板 · EtaSheet L260 |
| `ui/screens/desktop/DesktopSchedulesScreen.kt` · `act` | EtaWindowDialog L310 | 警告框 · EtaWindowDialog L310 |
| `ui/screens/desktop/DesktopSchedulesScreen.kt` · `load` | EtaWindowDialog L359 | 底部面板 · EtaSheet L359 |
| `ui/screens/desktop/DesktopSchedulesScreen.kt` · `save` | EtaWindowDialog L439 | 整页 · EtaFormPage L439 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `DesktopJobsSheet` | EtaSheet L367 | 底部面板 · EtaSheet L367 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `DesktopPermissionDialog` | EtaWindowDialog L223 | 底部面板 · EtaSheet L223 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `DesktopPermissionDialog` | EtaWindowDialog L250 | 警告框 · EtaWindowDialog L250 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `DesktopPresetDialog` | EtaWindowDialog L480 | 底部面板 · EtaSheet L480 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `act` | EtaWindowDialog L297 | 底部面板 · EtaSheet L297 |
| `ui/screens/desktop/DesktopSessionControls.kt` · `act` | EtaWindowDialog L350 | 警告框 · EtaWindowDialog L350 |
| `ui/screens/desktop/DesktopSessionSheets.kt` · `DesktopSessionSheet` | EtaSheet L207 | 底部面板 · EtaSheet L207 |
| `ui/screens/desktop/DesktopSessionSheets.kt` · `DesktopSubagentSheet` | EtaSheet L438 | 底部面板 · EtaSheet L438 |
| `ui/screens/desktop/DesktopSessionsScreen.kt` · `DesktopRenameSheet` | EtaSheet L730 | 底部面板 · EtaSheet L730 |
| `ui/screens/desktop/DesktopSessionsScreen.kt` · `DesktopSessionMenu` | EtaSheet L680 | 底部面板 · EtaSheet L680 |
| `ui/screens/fastlane/FastLayerScreen.kt` · `title` | EtaCouiDialog L217 | 警告框 · EtaCouiDialog L217 |
| `ui/screens/fastlane/FastLayerScreen.kt` · `title` | EtaCouiDialog L227 | 底部面板 · EtaSheet L227 |
| `ui/screens/fastlane/FastLayerScreen.kt` · `title` | EtaCouiDialog L273 | 警告框 · EtaCouiDialog L273 |
| `ui/screens/imagegen/ImageGenGalleryScreen.kt` · `reload` | EtaWindowDialog L108 | 警告框 · EtaWindowDialog L108 |
| `ui/screens/imagegen/ImageGenGalleryScreen.kt` · `reload` | EtaWindowDialog L141 | 警告框 · EtaWindowDialog L141 |
| `ui/screens/mcp/McpServersScreen.kt` · `McpServerDetailScreen` | EtaWindowDialog L376 | 警告框 · EtaWindowDialog L376 |
| `ui/screens/mcp/McpServersScreen.kt` · `McpServerDetailScreen` | EtaWindowDialog L396 | 底部面板 · EtaSheet L396 |
| `ui/screens/mcp/McpServersScreen.kt` · `McpServerDetailScreen` | EtaWindowDialog L437 | 警告框 · EtaWindowDialog L437 |
| `ui/screens/mcp/McpServersScreen.kt` · `McpServersScreen` | EtaWindowDialog L122 | 整页 · EtaFormPage L122 |
| `ui/screens/memory/AgentMemoryScreen.kt` · `AgentMemoryScreen` | EtaWindowDialog L158 | 警告框 · EtaWindowDialog L158 |
| `ui/screens/memory/AgentMemoryScreen.kt` · `AgentMemoryScreen` | EtaWindowDialog L178 | 警告框 · EtaWindowDialog L178 |
| `ui/screens/permissions/EngineSmokeReportPreference.kt` · `EngineSmokeReportPreference` | EtaWindowDialog L46 | 警告框 · EtaWindowDialog L46 |
| `ui/screens/safety/ActionSafetyScreen.kt` · `ActionSafetyScreen` | EtaCouiDialog L122 | 警告框 · EtaCouiDialog L122 |
| `ui/screens/safety/ActionSafetyScreen.kt` · `AppPickerDialog` | EtaCouiDialog L156 | 底部面板 · EtaSheet L156 |
| `ui/screens/safety/ActionTimelineScreen.kt` · `ActionTimelineScreen` | EtaCouiDialog L120 | 警告框 · EtaCouiDialog L120 |
| `ui/screens/scheduled/ScheduledTaskDetailScreen.kt` · `ScheduledTaskDetailScreen` | EtaWindowDialog L133 | 警告框 · EtaWindowDialog L133 |
| `ui/screens/scheduled/ScheduledTaskDetailScreen.kt` · `ScheduledTaskDetailScreen` | EtaWindowDialog L154 | 警告框 · EtaWindowDialog L154 |
| `ui/screens/scheduled/ScheduledTaskEditorScreen.kt` · `granted` | EtaSheet L402 | 底部面板 · EtaSheet L402 |
| `ui/screens/settings/AppearanceColorSection.kt` · `setHsl` | EtaWindowDialog L293 | 底部面板 · EtaSheet L293 |
| `ui/screens/settings/AssistantOverlaySettingsScreen.kt` · `AssistantOverlaySettingsScreen` | EtaSheet L137 | 底部面板 · EtaSheet L137 |
| `ui/screens/settings/ContextCompactionSettingsScreen.kt` · `save` | EtaSheet L93 | 底部面板 · EtaSheet L93 |
| `ui/screens/settings/ConversationTitleSettingsScreen.kt` · `ConversationTitleSettingsScreen` | EtaSheet L146 | 底部面板 · EtaSheet L146 |
| `ui/screens/settings/ModelPresetsScreen.kt` · `ModelPresetsScreen` | EtaCouiInputDialog L48 | 底部面板 · EtaCouiInputDialog L48 |
| `ui/screens/settings/ModelPresetsScreen.kt` · `PresetRow` | EtaContextMenu L104 | 操作菜单 · EtaContextMenu L104 |
| `ui/screens/settings/ThemePresetPreference.kt` · `ThemePresetPreference` | EtaWindowDialog L62 | 底部面板 · EtaSheet L62 |
| `ui/screens/skills/AgentSkillsScreen.kt` · `AgentSkillsScreen` | EtaCouiInputDialog L62 | 底部面板 · EtaCouiInputDialog L62 |
| `ui/screens/skills/AgentSkillsScreen.kt` · `AgentSkillsScreen` | EtaWindowDialog L241 | 警告框 · EtaWindowDialog L241 |
| `ui/screens/skills/AgentSkillsScreen.kt` · `AgentSkillsScreen` | EtaWindowDialog L257 | 警告框 · EtaWindowDialog L257 |
| `ui/screens/skills/AgentSkillsScreen.kt` · `AgentSkillsScreen` | EtaWindowDialog L277 | 警告框 · EtaWindowDialog L277 |
| `ui/screens/skills/SkillImportPreview.kt` · `SkillImportPreview` | EtaWindowDialog L56 | 底部面板 · EtaSheet L56 |
| `ui/screens/skills/SkillShareDialog.kt` · `send` | EtaWindowDialog L109 | 底部面板 · EtaSheet L109 |
| `ui/screens/subagent/SubagentSettingsScreen.kt` · `reloadCustomProfiles` | EtaSheet L199 | 底部面板 · EtaSheet L199 |
| `ui/screens/subagent/SubagentSettingsScreen.kt` · `reloadCustomProfiles` | EtaSheet L240 | 底部面板 · EtaSheet L240 |
| `ui/screens/subagent/SubagentSettingsScreen.kt` · `reloadCustomProfiles` | EtaWindowDialog L311 | 警告框 · EtaWindowDialog L311 |
| `ui/screens/subagent/SubagentSettingsScreen.kt` · `reloadCustomProfiles` | EtaWindowDialog L336 | 底部面板 · EtaSheet L336 |
| `ui/screens/tasks/CommonTasksScreen.kt` · `CommonTaskMenu` | EtaContextMenu L248 | 操作菜单 · EtaContextMenu L248 |
| `ui/screens/tasks/CommonTasksScreen.kt` · `edit` | EtaSheet L198 | 底部面板 · EtaSheet L198 |
| `ui/screens/tasks/CommonTasksScreen.kt` · `edit` | EtaWindowDialog L234 | 警告框 · EtaWindowDialog L234 |
| `ui/screens/tasks/TaskParameterDialog.kt` · `TaskParameterDialog` | EtaWindowDialog L31 | 底部面板 · EtaSheet L31 |
| `ui/screens/tasks/TasksScreen.kt` · `ActiveTaskCard` | EtaWindowDialog L187 | 警告框 · EtaWindowDialog L187 |
| `ui/screens/terminal/DaemonTasksDialog.kt` · `DaemonTasksDialog` | EtaWindowDialog L47 | 底部面板 · EtaSheet L47 |
| `ui/screens/terminal/SessionListDialog.kt` · `SessionListDialog` | EtaWindowDialog L55 | 底部面板 · EtaSheet L55 |
| `ui/screens/terminal/SharedFoldersScreen.kt` · `navigateTo` | EtaWindowDialog L358 | 底部面板 · EtaSheet L358 |
| `ui/screens/terminal/SharedFoldersScreen.kt` · `refreshSources` | EtaWindowDialog L246 | 警告框 · EtaWindowDialog L246 |
| `ui/screens/terminal/UserTerminalScreen.kt` · `BlockMenu` | EtaContextMenu L344 | 操作菜单 · EtaContextMenu L344 |
| `ui/screens/usage/UsageScreen.kt` · `LimitDialog` | EtaCouiDialog L203 | 底部面板 · EtaSheet L203 |
| `ui/voice/SpeechRecognitionScreen.kt` · `SystemSpeechProbeDialog` | EtaWindowDialog L331 | 底部面板 · EtaSheet L331 |
