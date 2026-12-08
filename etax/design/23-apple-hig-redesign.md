# 23 · 按苹果设计规范重做界面（方案，未动手）

2026-12-08。用户的要求：「把这个 App 按照苹果官方的设计规范重新设计一遍，告诉我会变哪些东西，出个方案先看，先别动手。」
并指定参考 GitHub 上的 Apple Design Skill。本文只是方案，**没有改任何代码**。等你逐条拍板第 8 节的问题后再动。

## 0. 先说清楚的四件事

1. **用的参考**：[dickwu/apple-design-skill](https://github.com/dickwu/apple-design-skill)（MIT 协议，7k 星，非苹果官方）。
   它把苹果官网的 123 页人机界面指南（HIG）原文拉成 Markdown（2026 年 6 月、9 月、10 月的更新都在里面）。
   它审界面按五个镜头、按这个先后：**无障碍 → 平台惯例 → 视觉与手艺 → 交互 → 文案**。下面每一条都标了出处，
   写法是 `页面 › 小节`，例如 `tab-bars.md › Best practices`。没有出处的地方写明「判断」。
2. **这个技能自己划了界线**：只在 Android 上跑的 App，HIG 的**原则和基础**（无障碍、颜色、字体、布局、文案）全用；
   **iOS 专有的平台惯例**（比如只有左边缘能滑返回）要看会不会和 Android 打架，打架的地方由你选。第 8 节列了这些冲突。
3. **版权限制**：苹果的 SF Pro 字体、SF Symbols 图标只许用在苹果平台上，不能打进 Android 安装包。
   所以字体还是手机系统字体，图标换成开源的同类图标库（第 4.7 节）。「液态玻璃」本来就是我们用 Miuix 自己画的，继续用。
4. **不变的东西**：功能、入口、数据、权限流程都不变；不加苹果独有的东西（灵动岛、小组件样式等）；Miuix 作为底层组件库保留。
   改的是外观、尺寸、层级、弹层分工、动效、设置项数量。

## 1. 体检结果：现在已经合规的

先说好的，这些是重做时**要保住的**：

| 项 | 现状 | 依据 |
| --- | --- | --- |
| 玻璃只用在浮层 | 全 App 用 `etaGlass` 的 10 处：底栏、输入区、回到底部按钮、下拉刷新、提示条、弹出菜单、居中小框、浮动按钮。**内容区（列表、卡片、消息）没有玻璃** | `liquid-glass.md › Review checklist` 第 1 条「Glass appears only on floating controls and navigation」 |
| 触控尺寸 | 最小 48dp，比苹果 44pt 还大 | `accessibility.md › Mobility` |
| 字体 | 系统无衬线字体，一种字体 | `typography.md › Conveying hierarchy`「Minimize the number of typefaces」 |
| 跟随系统字号 | 全用 `sp`；底部导航字号封顶 1.3 倍，跟 HIG 说的「标签文字不必跟着变大」一致；`FontAuditTest` 查 200% 字号 | `typography.md › Conveying hierarchy`「they don't expect the tab titles to increase in size」 |
| 主要文字对比度 | 浅色 `textSecondary` 7.67:1、`textTertiary` 5.47:1，**比 iOS 自己的次级文字（约 3.4:1）还清楚** | `accessibility.md › Vision`（正文 4.5:1） |
| 主色 | 珊瑚色 `#B4532F` 白底 4.98:1；内容大多是黑白，用品牌色当主色正是 HIG 允许的 | `liquid-glass.md › Color on glass`「An app whose content is mostly monochrome can use its brand color as the accent」 |
| 减少动态 | 10 个组件已跟随系统「关闭动画」 | `motion.md › Best practices`「Make motion optional」 |
| 触感 | 有，且设置里能关 | `playing-haptics.md › Best practices`「Make haptics optional」 |

## 2. 体检结果：要改的（按技能的严重度）

没有「严重」级（无障碍硬伤）问题。按技能的打分规则，现在是 **Needs work（需要改进）**：高级问题有几处，主要集中在平台惯例。

| 级别 | 问题 | 依据 |
| --- | --- | --- |
| 高 | **字号整体比 iOS 小一号**：正文 16（iOS 17）、列表行 16 中粗（iOS 17 常规）、一级标题 24（iOS 大标题 34） | `typography.md › Ensuring legibility`（iOS 默认 17pt）、`Specifications › Large (default)` |
| 高 | **弹层只有一种**：`EtaSheet` 实际是居中小框（42 处），选择、编辑、确认、报错全用它。iOS 分三种：警告框（居中小框，只用于确认和严重错误）、菜单（从按钮弹出）、底部面板（带拖动条、能下滑关、有半屏和全屏两档） | `alerts.md › Best practices`「Use alerts sparingly」；`sheets.md › Mobile`「consider supporting the medium detent」「Include a grabber」「Support swiping to dismiss」 |
| 高 | **四套主题的导航长得不一样**：玻璃胶囊 / 平底栏 / 铺色块 / 只有文字加下划线。手记的纯文字导航不符合「图标 + 单个词标签」；同一个控件四种样子 | `tab-bars.md › Best practices`「Include tab labels」「Prefer filled symbols」；`SKILL.md › Lens 3`「a restyled one keeps familiar sizing, placement, and behavior (branding.md)」 |
| 高 | **外观设置项太多，而且很多是系统已经有的**：深浅色、纯黑、界面缩放、高刷新率、预测返回、9 种调色风格、2 种模糊样式、4 档玻璃、3 档发光 + 2 处发光标记…… | `dark-mode.md › Best practices`「Avoid offering an app-specific appearance setting」；`settings.md › Best practices`「Minimize the number of settings」「avoid including redundant versions of them」 |
| 中 | **提示条用得多**：`EtaToastCenter` 103 处。iOS 没有提示条，反馈应放在界面里（按钮变「已复制」、行内状态） | `feedback.md › Best practices`「Consider integrating status feedback into your interface」 |
| 中 | **图标是三套混用**：Material 线框（约 510 处引用）、Material 圆角/实心（约 24 处）、Miuix 图标（约 68 处）。底栏选中项不是实心 | `tab-bars.md`「Prefer filled symbols」；`SKILL.md › Lens 3`「Icons share one visual language and match the weight of adjacent text」 |
| 中 | **顶栏不是「大标题 → 滚动收成小标题」的统一做法**：一级页 24 粗、二级页 Miuix 顶栏 24 → 17；顶栏按钮各自散放 | `toolbars.md › Best practices`「Group toolbar items logically」「Minimize the number of groups」 |
| 中 | **搜索入口在首页顶行**；iOS 26 把全局搜索放在底栏右端单独一个圆钮 | `tab-bars.md › Phone (iOS)`「A tab bar can include a dedicated search tab at the trailing end」；`search-fields.md › Phone`「Place search at the bottom if there's room」 |
| 中 | 写死的颜色：提示条底色、8 种图标块颜色、状态文字颜色直接写十六进制 | `color.md › System colors`「Avoid hard-coding system color values」 |
| 低 | 列表行没有左滑操作（只有侧边对话栏有） | `designing-for-ios.md › Best practices`「let people swipe to … initiate actions in a list row」 |
| 低 | `textQuiet`（浅色 `#9E9B96`，白底 2.77:1）除了禁用态，还用在 `ChatStatsPopover.kt:104` 的正常文字上 | `accessibility.md › Vision`「Strive to meet color contrast minimum standards」 |
| 低 | 长按菜单里的条目，主界面上不一定都有入口 | `context-menus.md`「Always make context menu items available in the main interface, too」 |

## 3. 方案的总体思路（一句话 + 记忆点）

**一句话**：导航、顶栏、弹层、列表全部换成 iOS 26 的样子和尺寸；颜色、气泡、首页内容留给四套主题；整个 App 只留一个「招牌」——
运行时的光晕（现在的「运行发光」），其余都安静。

依据：技能的「手艺」镜头要求「Is the boldness spent in one place? One signature element, everything around it quiet」，
并且「familiar components carry navigation and controls … identity lives in color, type, imagery, tone of voice」。
光晕是这个 App 独有的东西（代理在替你操作手机时才亮），适合当记忆点；爪印图标留在启动和「我」的刊头。

```
手机（宽 < 600dp）                         宽屏（≥ 840dp）
┌────────────────────────────┐            ┌──────────┬──────────────────────┐
│ 对话                  🎙 ✎ │ ← 大标题34  │ 侧边栏   │ 大标题                │
│ ┌────────────────────────┐ │            │ ・对话   │                      │
│ │ 输入卡（内容层，不透明） │ │            │ ・任务   │   内容                │
│ └────────────────────────┘ │            │ ・电脑   │                      │
│ 今天                       │ ← 分组小标题 │ ・我     │                      │
│ ┌────────────────────────┐ │            │ 🔍 搜索  │                      │
│ │ 对话行            ›    │ │            └──────────┴──────────────────────┘
│ └────────────────────────┘ │
│ ░░░░░░ 滚动边缘：模糊渐隐 ░░ │
│ ( 💬对话  ⌘任务  👤我 )  (🔍) │ ← 玻璃底栏 + 右端搜索圆钮
└────────────────────────────┘
```

## 4. 逐项改动：现在 → 改成

### 4.1 字号（`ui/theme/EtaTypography.kt`）

iOS 默认字号表（`typography.md › Specifications › Large (default)`）对照现在的令牌。字号单位仍是 `sp`，跟随系统字号。

| 用途 | 现在 | iOS 文字样式 | 改成 |
| --- | --- | --- | --- |
| 一级页大标题（对话、我、工作台…） | `title1` 24/32 粗 | Large Title 34/41 | **34/41 粗**，滚动后收成 17 半粗居中 |
| 二级页大标题（设置、外观…） | Miuix 24 → 17 | Large Title 34 → 17 | **34 粗 → 17 半粗**（和一级页同一套） |
| 区块标题 | `title2` 20/28 | Title 2 22/28 / Title 3 20/25 | 22/28 粗；新增 `title3` 20/25 半粗 |
| 弹窗标题 | `dialogTitle` 18 | Headline 17 半粗 | 17 半粗 |
| 顶栏标题、强调行 | `headline` 17 半粗 | Headline 17 半粗 | 不变 |
| 正文（回答、你发的消息） | `body` 16/26 | Body 17/22 | **17/26**（中文行距保留宽一点，判断） |
| 列表行标题 | `rowTitle` 16 中粗 | Body 17 常规 | **17 常规** |
| 菜单条目 | `menuItem` 15 | Body 17 | **17**（会推翻 2026120401「菜单比行小一号」，见第 8 节） |
| 次要说明 | `subhead` 14 | Subheadline 15/20 | 15/20 |
| 按钮小字、标注 | — | Callout 16/21 | 新增 `callout` 16/21 |
| 行下说明、预览 | `footnote` 13 | Footnote 13/18 | 不变 |
| 分组小标题 | `caption` 12 中粗 | Footnote 13（iOS 分组标题） | **13 常规、次级颜色** |
| 时间戳、角标 | `micro` 11 | Caption 2 11/13 | 不变（11 是 HIG 最小字号） |
| 底部导航文字 | 12 | 系统标签栏约 10，HIG 最小 11 | **11 中粗**（判断：不低于最小字号） |
| 等宽 | `mono` 13 | — | 不变 |

影响：一屏能看的消息行变少约 6%；`FontAuditTest` 的表（19 号文第 4 节）整张重写。

另加一条 HIG 要求：**字号很大时把横排改竖排**（行尾的时间、数字挪到标题下面），不截断
（`typography.md › Supporting Dynamic Type`「Consider adjusting your layout at large font sizes」）。这一条要在 200% 字号截图里逐页查。

### 4.2 颜色（`EtaColors.kt`、`EtaPresetColors.kt`）

iOS 用两套背景：普通（白）和分组（浅灰 `#F2F2F7` 底 + 白色卡片）（`color.md › Mobile (iOS, iPadOS)`）。

| 项 | 现在 | 改成 | 对比度 |
| --- | --- | --- | --- |
| 对话页、首页底 | 纯白 | 纯白（不变，= iOS `systemBackground`） | — |
| 设置、我、列表类页面底 | 纯白 + 白卡片（靠细边分） | **浅灰 `#F2F2F7` 底 + 白卡片**（= iOS 分组背景）——和「浅色页面底保持纯白」冲突，见第 8 节 | 白卡对灰底 1.12:1（iOS 本来就靠这点差分组） |
| 主要文字 | `#1A1A1A` | 不变（iOS 是纯黑，但 17.4:1 已足够，判断） | 17.4:1 |
| 次级、三级文字 | `#55534F`、`#6B6966` | **不变**，不换成 iOS 的半透明灰（iOS 次级文字只有约 3.4:1） | 灰底上 6.88 / 4.90 |
| 主色 | `#B4532F` | **`#AD4F2C`**（深一点点）：白底 5.34、灰底 4.79。原色在灰底上只有 4.46，不到 4.5 | 见左 |
| 主色用在哪 | 发送、选中、排队状态、上下文圆环等 | 只留给：主按钮底色、选中的底栏图标、链接、未读角标 | `branding.md`「Apply your app's accent color judiciously」 |
| 危险色 | `#D33636`（4.83） | 不变。iOS 的系统红 `#FF3B30` 白底只有 3.55，不照搬 | — |
| 成功色文字 | `#157A40` | 不变。iOS 系统绿 `#34C759` 白底 2.22，只能做图形不能做字 | — |
| 深色底 | 暖炭灰 `#161616` / 卡片 `#1F1F1F` / 浮层 `#262626` | **iOS 三层：纯黑 `#000000` / 卡片 `#1C1C1E` / 浮层 `#2C2C2E`**（见第 8 节）。浮层越靠前越亮，是 iOS 深色的规则 | 深色正文 18.27:1；三级文字在卡片上 6.36:1 |
| 「纯黑」开关 | 有 | 深色改成纯黑底后**删掉** | — |
| 写死的颜色 | 提示条、8 种图标块、状态文字 | 全部改成语义令牌（`tileBlue` → `symbolBlue` 一类），深浅色各一份 | `color.md`「Avoid hard-coding system color values」 |
| 高对比度 | 无 | 读 Android 14 的系统对比度（`UiModeManager.getContrast()`）：开了就加粗边框、玻璃改不透明 | `liquid-glass.md › Review checklist` 第 5 条 |

### 4.3 液态玻璃

现在用得已经很克制，改的是**统一和细节**：

1. **滚动边缘效果**：顶栏、底栏和内容接触的地方，统一一条「模糊 + 渐隐」带，栏本身不铺底色。现在 `TopBarBackdrop` 在关模糊时退回实色顶栏，保留这个退路
   （`layout.md › Visual hierarchy`「Instead of applying a solid or semi-opaque background color beneath controls, use a scroll edge effect」；`scroll-views.md`「Apply one scroll edge effect per view」）。
2. **玻璃上的字和图标一律单色**（浅色内容上深色、深色内容上浅色），只有一个主按钮（发送、完成）用主色**铺底**，不是给图标上色
   （`liquid-glass.md › Color on glass`「To emphasize a primary action, color the background rather than the symbol」）。
3. **顶栏按钮成组**：右上角的几个按钮放进同一个玻璃胶囊（iOS 26 做法）；返回是单独的玻璃圆钮「‹」
   （`toolbars.md`「Group navigation controls and critical actions … in dedicated, familiar, and visually distinct sections」）。
4. **玻璃档位改成苹果的说法**：现在 4 档（清透 / 标准 / 磨砂 / 关）。iOS 26.1 起系统里有「清透 / 着色」两档，
   据报道 iOS 27 改成「更清透 — 默认 — 更着色」滑杆。改成**同样三档的滑杆**，加上：设备不支持模糊、省电模式、高对比度时自动不透明。
5. 玻璃不再出现在：下拉刷新的圆钮（它在内容层里）——改成普通转圈（`materials.md`「Don't use Liquid Glass in the content layer」）。

### 4.4 导航（`MainHub.kt`、`ThemedHub.kt`、`HubBarEditor.kt`）

| 项 | 现在 | 改成 | 依据 |
| --- | --- | --- | --- |
| 底栏 | 经典：玻璃胶囊；留白：平底栏；看板：铺色块；手记：纯文字 + 下划线 | **四套主题同一个浮动玻璃胶囊**：图标 + 单字标签，选中项实心图标 + 主色；主题只换颜色 | `tab-bars.md › Best practices`、`Phone (iOS)`「A tab bar floats above content」 |
| 底栏数量 | 对话 + 可选 0–2 个 + 我 | 不变（2–4 个，HIG 建议不超过 5 个）。某个标签暂时没内容时照常显示、页面里说明原因，不隐藏不变灰 | `tab-bars.md`「Don't disable or hide tab bar buttons」 |
| 搜索 | 首页顶行的放大镜 → 全部对话页 | **底栏右端单独一个玻璃圆钮**，点开直接聚焦搜索框（对话 + 设置一起搜，就是现在的 `GlobalSearch`） | `tab-bars.md › Phone`「dedicated search tab at the trailing end」；`search-fields.md`「consider immediately focusing the field」 |
| 首页顶行 | 搜索 → 语音 → 新对话 | 语音 → 新对话（搜索挪到底栏） | 同上 |
| 往下滚 | 底栏不动 | 对话列表往下滚时底栏**收成小胶囊**（只剩当前图标），往上滚或点它恢复 | `tab-bars.md › Phone`「minimize the tab bar … when a person scrolls down」 |
| 宽屏 ≥ 840dp | 左侧竖栏 | iPad 式侧边栏：图标 + 文字，顶上搜索框 | `tab-bars.md › Tablet`、`sidebars.md` |
| 返回 | 系统返回手势 + 左上角返回 | **不变**：Android 两边都能滑返回，不改成 iOS 只有左边缘；返回动画改成 iOS 的「上一页从左侧露出、变暗」 | 技能的范围规则（第 0 节第 2 条）；20 号文 T6 已有跟手返回 |
| 首页 → 对话 | 瞬间换（20 号文 T1） | 横向推入，和二级页同一条曲线（20 号文已计划） | `motion.md`「realistic feedback motion」 |

### 4.5 顶栏（`AdaptiveTopAppBar.kt`、`GlassPageTopBar.kt`、`coui/EtaCouiPage.kt`、`ThemeConversationHeader.kt`）

- **列表类页面**（首页、我、设置、二级页）：左边大标题 34 粗，往上滚收成居中 17 半粗小标题，顶栏玻璃 + 滚动边缘效果。
- **对话页**：iOS「信息」式。左上玻璃圆钮「‹」；中间标题 17 半粗、下面一行模型名 12（点它换模型）；右上一个玻璃圆钮「…」，
  里面是新对话、查找、导出、分享等（`toolbars.md`「Add a More menu to contain additional actions」）。新对话太常用的话单独留一个钮，最多两个。
- 四套主题的对话页顶栏（居中胶囊 / 左对齐 / 抬高底色 / 大标题）**统一成上面这一种**。

### 4.6 弹层：分成三种（`EtaSheet.kt`、`coui/EtaCouiOverlays.kt`、`EtaOverlay.kt`、`EtaContextMenu.kt`、`EtaToast.kt`）

| 种类 | 用在 | 样子 | 现在 |
| --- | --- | --- | --- |
| **警告框** | 删除确认、清空、退出未保存、严重错误 | 居中小框，标题一句话说情况，2 个按钮；危险按钮红字并且一定有「取消」；不用「确定」当默认按钮 | 已经是居中小框 ✓；全 App 只有 1 处「确定」，改成具体动词 |
| **菜单** | 长按对话、消息「…」、输入框「+」、下拉选择 | 从按钮/手指位置弹出的玻璃菜单，17 号字，危险项红色放最后，一级子菜单 | 已有 `EtaContextMenu`（24 处）；字号 15 → 17 |
| **底部面板** | 选模型、来源、子代理进度、附件、技能详情、二维码、各种「编辑」 | **iOS 26 浮动面板**：半屏时四边留缝、四角圆、玻璃底；拉上去变全屏；顶上拖动条；下滑关闭；左上「取消」右上「完成」 | 现在全是居中小框（2026111635 试过贴底面板，2026111642 按你的反馈换回）——见第 8 节 |

提示条（`EtaToastCenter`，103 处）：

- 能在原地反馈的改成原地反馈：「复制」按钮变成 ✓「已复制」1.5 秒、保存按钮显示转圈再变「已保存」
  （`feedback.md`「Consider integrating status feedback into your interface」；`buttons.md › Mobile`「display an activity indicator」）。
- 后台完成、跨页面的结果（任务完成、下载好了）保留，但改成**顶部一个小玻璃胶囊**，不从底部弹出（判断：iOS 26 的「已复制」类提示就在顶部）。
- 预计 103 处里大约一半能改成原地反馈（估计，要逐处看）。

### 4.7 图标（全 App 约 600 处图标引用）

- 不能用 SF Symbols。改用 **Material Symbols Rounded**（Apache 2.0，可变字体）：笔画圆头、可调粗细，最接近 SF Symbols 的观感（判断）。
- 规则：图标粗细跟旁边文字一致（17 号常规字配 400，15 号以下配 500）；**底栏和选中态用实心**，其余线框；
  Miuix 玻璃图标、Material 线框/圆角三套合成一套（`tab-bars.md`「Prefer filled symbols」；`SKILL.md › Lens 3`）。
- 设置页每行左边的彩色圆角方块图标（iOS「设置」的样子），现在已有 `EtaIconTile` 和 8 种块颜色，直接用。
- 启动图标不动（Android 自适应图标，苹果的分层图标规则不适用）。

### 4.8 列表与设置（`EtaListGroup.kt`、`EtaPreferenceRow.kt`、`SettingsScreen.kt`、`AppearanceSettingsScreen.kt`、`MeHubTab.kt`）

- **分组列表**：灰底上白色圆角卡片，左右 16dp；组上方 13 号次级色小标题，组下方 13 号说明；行高至少 48dp；
  分隔线从文字起点开始、不贯穿；右侧「值 + ›」，值用次级色。圆角用现有 20dp 档（判断：iOS 26 设置页的分组比旧版更圆，对着真机截图再定）。
- **对话列表加左滑**：左滑「删除」（红）和「归档」，右滑「置顶」。长按菜单里也保留同样的操作（`context-menus.md`「Always make … available in the main interface」）。
- **设置精简**（`settings.md`「Minimize the number of settings」「Respect people's systemwide settings」）。外观页拟定：

| 设置项 | 处理 | 理由 |
| --- | --- | --- |
| 界面主题（四套） | 留 | 这是 App 的个性 |
| 主色（配色色块） | 留 | `branding.md` 允许品牌色 |
| 深色 / 浅色 / 跟随系统 | 留，默认跟随系统，挪到外观页最下面（见第 8 节） | HIG 反对，但很多 Android 用户习惯 |
| 纯黑 | 删 | 深色底改成纯黑后多余 |
| 9 种调色风格（Material You 的色调方案） | 删 | 这是 Material 的概念，iOS 没有；主题 + 主色已经够 |
| 玻璃 4 档 | 改成 3 档滑杆 | 第 4.3 节 |
| 模糊样式（高斯 / 渐进） | 删，固定渐进（滚动边缘效果本来就是渐进） | 一种就够 |
| 运行发光 3 档 + 亮度 + 发光标记 2 处 | 合成「运行光晕：开 / 关」一项 | 它是招牌，默认开；细调没人会动（判断） |
| 界面缩放 | 删，跟系统「显示大小」 | 系统已有 |
| 高刷新率 | 删，跟系统 | 系统已有 |
| 预测返回 | 删，跟系统 | 系统已有 |
| 横移返回手势（页面任意位置横滑返回） | 留，默认开 | iOS 26 起也能在页面任意位置横滑返回 |
| 统计、折叠过程、任务完成提醒、渲染诊断 | 留；渲染诊断挪进「关于 → 诊断」 | 是功能，不是外观 |

外观页从约 20 项减到约 8 项。

### 4.9 对话页（`AgentChatBody.kt`、`ChatMessageItem.kt`、`AgentChatInputBar.kt`、`ChatComposerSurface.kt`）

- **输入区**：iOS「信息」式。左边玻璃圆钮「+」（附件、相机、技能），中间玻璃胶囊输入框，右边**主色实心圆形**发送钮（没字时变语音钮）。
  模型、上下文圆环挪到顶栏标题下面那行（4.5 节），输入区只管输入。
- **消息**：你发的消息、回答的样式仍由主题决定（气泡颜色、引文竖线、简报块都在内容层，品牌可以放这里：`branding.md`「consider moving it into the content layer」）。
  统一的只是字号（17）、左右边距（16）、最宽 720dp。
- **长按消息**：玻璃菜单 + 消息本身浮起放大一点作为预览（`context-menus.md › Mobile`「Prefer a graphical preview」）。
- **生成式 AI 的规矩**（`generative-ai.md`）：代理要做不可撤销的操作（发消息、付款、删除）先确认——现在已有；
  回答下方保留「重答 / 换模型重答」（「Make it easy for people to refine or revert」）。这部分基本合规，不动。

### 4.10 动效与触感（`EtaMotion.kt`、`EtaTransitions.kt`）

| 场景 | 改成 |
| --- | --- |
| 二级页推入 / 返回 | iOS 式：新页从右推入，上一页左移约 1/3 并变暗 |
| 底部面板 | 从下滑上，下滑跟手关闭 |
| 警告框 | 放大 1.1 → 1 + 淡入 |
| 菜单 | 从按钮位置放大展开 |
| 底栏切换 | 只淡入新页（20 号文 F2） |
| 系统「关闭动画」 | 全部改成淡入淡出，统一走一个开关（现在 10 个组件各自判断） |

触感按 iOS 的三类意思用（`playing-haptics.md`「Use system-provided haptic patterns according to their documented meanings」）：

| iOS 类别 | 用在 | Android 常量 |
| --- | --- | --- |
| 选择（selection） | 切底栏、滑杆刻度、分段切换 | `SEGMENT_TICK` / `CLOCK_TICK` |
| 撞击（impact） | 长按弹出菜单、面板拉到顶 | `LONG_PRESS` / `GESTURE_END` |
| 通知（notification） | 任务完成（成功）、需要你处理（警告）、失败（错误） | `CONFIRM` / `REJECT` |

现在的触感调用里 `LongPress` 最多（13 处），有些用在了「选择」场景，要逐处对。

### 4.11 文案

- 按钮写「会发生什么」：「删除对话」不写「确定」，「保存更改」不写「提交」；同一个动作全流程同一个词（「归档」→「已归档」）（`SKILL.md › Lens 5`）。
- 警告框标题说清楚情况，正文只在有用时写（`alerts.md`「Include informative text only if it adds value」）。
- 苹果的「标题式大小写」只影响英文版：英文按钮、菜单、标题改成 Title Case（`SKILL.md › Lens 5`）。中文不受影响。

### 4.12 四套主题（改 19 号文第 2 节的表）

| 19 号文第 2 节的行 | 改成 |
| --- | --- |
| 导航样式 | **删掉这一行**：四套同一个玻璃底栏，只换颜色 |
| 对话页顶栏 | **删掉这一行**：四套同一个顶栏 |
| 首页 | 保留差异（内容层） |
| 你发的消息 | 保留差异（内容层） |
| 间距、宽度、圆角 | 只保留消息和卡片的圆角差异；页面边距统一 16 |
| 「我」刊头 | 保留差异（内容层） |

## 5. 涉及的文件（粗估）

| 部分 | 主要文件 | 规模 |
| --- | --- | --- |
| 令牌 | `EtaTypography`、`EtaColors`、`EtaPresetColors`、`EtaSpacing`、`EtaShapes`、`EtaMotion` | 小，但影响全 App |
| 导航 | `MainHub`、`ThemedHub`、`HubBarEditor`、`GlobalSearch`、`ChatHubTab`、`FocusHome`、`JournalHome`、`TaskBoardHome` | 中 |
| 顶栏 | `AdaptiveTopAppBar`、`GlassPageTopBar`、`TopBarBackdrop`、`coui/EtaCouiPage`、`ThemeConversationHeader`、`HomeConversationTopBar` | 中 |
| 弹层 | `EtaSheet`（42 处调用）、`coui/EtaCouiOverlays`、`EtaOverlay`、`EtaContextMenu`、`EtaToast`（103 处调用） | 大 |
| 图标 | 约 600 处图标 import | 大，但多是机械替换 |
| 列表与设置 | `EtaListGroup`、`EtaPreferenceRow`、`EtaPreferenceGroupItem`、`SettingsScreen`、`AppearanceSettingsScreen`、`MeHubTab`、`ConversationPanePanel` | 中 |
| 对话页 | `AgentChatBody`、`ChatMessageItem`、`AgentChatInputBar`、`ChatComposerSurface`、`AgentChatModelControls` | 中 |
| 测试 | `FontAuditTest`、`MainHubScreensTest`、`ThemeBrowseFlowsTest`、`AppearanceColorsScreensTest`；截图全部重做 | 中 |
| 三种语言字符串 | 删掉的设置项、改名的按钮 | 小 |

## 6. 分期（按技能的顺序：无障碍 → 惯例 → 手艺 → 打磨）

每期一到两个版本，每期结束给你装一次看。

| 期 | 内容 | 看得见的变化 |
| --- | --- | --- |
| 1 · 令牌 | 字号表、颜色（主色微调、深色三层、语义色、`textQuiet` 修正）、高对比度、统一减少动态开关 | 字变大一号；深色变纯黑；布局不变 |
| 2 · 导航外壳 | 统一玻璃底栏 + 右端搜索钮 + 滚动收起；大标题顶栏；滚动边缘效果；iOS 式推入返回 | 四套主题的底栏、顶栏变成一样 |
| 3 · 弹层 | 警告框 / 菜单 / 底部面板分工；提示条改原地反馈和顶部胶囊 | 选择、编辑类弹窗从下面出来 |
| 4 · 列表与设置 | 灰底分组列表、彩色图标块、左滑操作、外观设置精简 | 设置页像 iPhone「设置」 |
| 5 · 对话页与图标 | 输入区、对话顶栏、长按预览；换图标库；触感对照表 | 对话页像「信息」 |
| 6 · 收口 | 19 号文改表、文案巡检、200% 字号 / TalkBack / 关闭动画 / 高对比 验收 | — |

## 7. 风险

1. **Android 用户的习惯**：底部面板、纯黑深色、灰底设置页都是 iOS 的样子，用 Android 的人可能觉得「不像安卓」。这正是第 8 节要你选的。
2. **性能**：底栏收起、面板玻璃会多几块要录制的背景。中低端机上沿用现有的「不支持就不透明」退路，20 号文 F3 先量。
3. **字号变大**：一屏内容变少；手记主题的一周日历、看板两栏在小屏可能挤，要在 200% 字号截图里看。
4. **工作量**：弹层和图标两块都是全 App 范围的替换，分期做，每期能单独回退。

## 8. 需要你拍板的（每条我写了建议）

| # | 问题 | 选项 | 建议 |
| --- | --- | --- | --- |
| 1 | 浅色背景（19 号文定的「纯白」） | A 全部纯白　B 对话页纯白、设置/我/列表页 iOS 浅灰分组底 | **B**：这是 iOS 最有辨识度的地方；对话页仍是纯白 |
| 2 | 弹窗（2026111642 你选了居中小框） | A 全部居中小框　B 确认/报错用居中小框，选择/编辑用 iOS 26 浮动底部面板 | **B**：iOS 26 的半屏面板四边留缝、不贴底，和当时那版贴底面板不一样；先拿「选模型」一个面板试 |
| 3 | 深色底 | A 保留暖炭灰 `#161616`　B iOS 纯黑 `#000` + 卡片 `#1C1C1E` | **B**，同时删「纯黑」开关 |
| 4 | 四套主题的导航和对话页顶栏 | A 统一成一个（主题只换颜色和内容区）　B 保留各自样子 | **A** |
| 5 | App 里的深浅色开关 | A 删掉，只跟随系统（HIG 原文）　B 保留，默认跟随系统 | **B**：Android 上有人需要，这是有意偏离 |
| 6 | 菜单字号（2026120401 定为 15） | A 改成 iOS 的 17　B 保留 15 | **A**，和行标题同大 |
| 7 | 正文字号 | A 17（iOS 默认）　B 保留 16 | **A** |
| 8 | 搜索位置 | A 底栏右端圆钮（iOS 26）　B 留在首页顶行 | **A** |
| 9 | 外观设置精简（4.8 节的表） | 逐行同意 / 不同意 | 按表 |
| 10 | 提示条 | A 能原地反馈的都改，剩下的挪到顶部小胶囊　B 保持底部提示条 | **A** |

你回我编号和选项就行（比如「1B 2A 3B …」），没选的按建议做。拍板后我先做第 1 期。

## 9. 出处

- Apple Design Skill：https://github.com/dickwu/apple-design-skill （本文引用的 `xxx.md` 都在它的 `references/hig/` 下，是苹果官网原文）
- 苹果 HIG 标签栏：https://developer.apple.com/design/human-interface-guidelines/tab-bars
- 苹果「采用液态玻璃」：https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass
- iOS 27 评测（标签栏、玻璃设置）：https://www.macstories.net/stories/ios-and-ipados-27-review/2/
- iOS 27 设计爆料：https://9to5mac.com/2026/05/13/ios-27s-new-design-leak-sounds-a-lot-like-what-ive-been-wanting-most/
- 其他同类技能（没采用，仅比较）：https://github.com/ehmo/platform-design-skills 、https://github.com/justinwetch/HIGAgentSkills
- 对比度：本文的比值按 WCAG 公式从十六进制色值算出。
