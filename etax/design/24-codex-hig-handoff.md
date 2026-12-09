# 24 · 交给 Codex：按苹果设计规范重做界面（2026-12-08）

这份是任务书。**方案和所有定稿值在 [`23-apple-hig-redesign.md`](23-apple-hig-redesign.md)**，本文只讲怎么做、按什么顺序、怎么验收、做完怎么交。

用户的意思：这一轮的大头全部由你（Codex）做完，做完后用户会让 Claude 审核和收尾。**不要停下来问问题**：方案没写到的地方，按第 5 节的规则自己定，记下来，接着做。

---

## 0. 先读（按顺序）

1. `AGENTS.md`（仓库根）。
2. `etax/design/18-codex-handoff.md`：
   - **第 0.1 节（安全与隐私）全部照旧，违反要回滚**；
   - 第 0.3 节（流程）；
   - 第 1 节（构建命令、CI、测试踩过的坑、版本说明格式）。
   - 第 0.2 节的界面规矩已被 23 号方案取代，以 23 号为准。
3. `etax/design/23-apple-hig-redesign.md` 全文。重点：
   - 第 4–7 节：改什么；
   - 第 8 节：逐页；
   - 第 9 节：系统层面；
   - **第 19 节：定稿值，和前文有出入时以第 19 节为准**；
   - 第 15 节：分期；
   - 第 16 节：18 个决定已全部定了，按加粗的选项做。
4. 参考技能（可选，但建议装）：[dickwu/apple-design-skill](https://github.com/dickwu/apple-design-skill)。仓库里有 `.codex-plugin/` 和 `AGENTS.md`，可以直接给 Codex 用。23 号文里的 `xxx.md › 小节` 引用就是它 `references/hig/` 下的文件，拿不准时翻原文。

## 1. 分支与提交

- **从 `claude/deepseek-mobile-sync-j54ub0` 的最新提交拉新分支 `etax-hig-redesign`**。
  - `main` 比它落后 102 个提交，**不要从 `main` 开始**。
  - `etax-*` 分支推送后 CI 会自动签名出 APK（只出 artifact，不发 Release）。
- 只在 `etax-hig-redesign` 上提交、推送：
  - 不开 PR、不合 `main`、不发 Release、不 force-push；
  - 不往 `claude/deepseek-mobile-sync-j54ub0` 推。
- **每一期一个版本**：
  - `app/build.gradle.kts` 的 `versionCode` 用「当天日期 + 两位序号」，只能递增，必须大于已用的 `2026120802`：2026-12-08 当天接着用 `2026120803`，之后的日期从 `01` 起（例如 `2026120901`）。
  - 写更新说明：`etax/README.md` 顶部加一条，带 `<a id="release-<versionCode>"></a>`；`README.md`、`README_EN.md` 的「最新测试版本」。
  - 在 23 号文第 20 节的进度表里填一行。
- 提交信息写清是第几期、做了什么。一期可以拆成多个提交，但一期结束时必须是绿的（CI 通过）。
- CI 同一分支会取消正在跑的旧 run：推送后等这次的 run 跑完，再推下一批，别连着推把 APK 构建取消掉。

## 2. 硬规矩（本轮特有，加在 18 号第 0.1 节之上）

1. **不碰业务逻辑**：
   - 运行时（`agent/`）、引擎（`etax/engine/`）、电脑桥（`dsh-bridge/`）、数据存储格式都不动；
   - 唯一例外是第 9 节要改的通知文案和小组件布局。
   - 改界面不许改功能：每个入口、每个操作改完都还在，只是位置、样子变了。23 号第 8 节说「挪到某处」的，原入口删掉，新入口必须能用。
2. **不用任何苹果素材**：不打包 SF Pro、SF Symbols、苹果的图片或图标；图标按 23 号第 19.4 节，用 Material Symbols Rounded（Apache 2.0）。
3. **只用 Miuix 0.9.5**（`gradle/libs.versions.toml` 里的版本）。不加回 COUI，不引入 Material3 组件库做界面。
   - Miuix 有的直接用（23 号 5.4 节列了 10 个）；
   - 没有的自己写，放 `ui/components/`，名字用 `Eta` 前缀。
4. **三语**：新文案三种语言（`values/`、`values-b+zh+Hans/`、`values-b+zh+Hant/`），用 `etax/tools/addstr.py`；删掉的设置项把三语字符串一起删，CI 的「未引用文案」检查会报。
5. **不关、不跳过测试**：
   - 改了界面导致旧测试断言失败，就按新设计改断言，并在提交信息里说明；
   - 不许 `@Ignore`，不许删测试凑绿。
   - 已知偶发：`Stage9SubagentSettingsTest` 第 127 行（等 DataStore 写盘超时，CI 慢时会挂）。挂了先重跑；同一期里挂两次以上，就把它的等待改稳（看界面状态，不在主线程等存储，见 18 号 1.4 节），不要删。
6. **不降性能**：玻璃、模糊沿用现有的按需录制（`EtaDemandSceneBackdrop`、`demandPageRecording`），新的玻璃元素要用 `trackRenderSource` 登记。
7. **APK 大小**：图标只转用到的，不加字体文件。每期 APK 比上一期大超过 1 MB 要在说明里写原因。

## 3. 任务包（按顺序做，一期一个版本）

分期就是 23 号第 15 节的 7 期。每期写了：做什么、看哪节、验收。验收里的测试都要在 CI 上过。

### 第 1 期 · 无障碍与令牌

- **做**：
  - 字号令牌（23 号 19.1）；64 处写死 `.sp` 换成令牌；
  - 颜色（19.2）：`groupedCanvas`、`switchOn`、经典深色三层、主色、危险色、`textQuiet` 只给禁用态；写死的十六进制收进令牌；
  - 高对比度（`UiModeManager.getContrast()` > 0 时描边 ≥ 3:1、玻璃不透明、次级文字用主文字色）；
  - 读屏标题（`EtaPreferenceGroupTitle`、页面大标题、弹窗标题加 `heading()`）；
  - 约 20 处小于 44dp 的可点元素补到 44；
  - 角标 11；
  - 32 处写死时长的动画收进 `EtaMotion` 并听 `reduceMotion`。
- **看**：23 号 2.1、4.1、4.2、4.4、10、19.1、19.2、19.5。
- **验收**：
  - **扩展 `EtaContrastTest`**：遍历四套主题 × 深浅色共 8 套（`AppearanceThemePreset.colors(dark)`）；底色加上 `groupedCanvas`；文字色加上 `accent`、`dangerText`；全部 ≥ 4.5。注意：纯 JVM 测试不能碰 `android.graphics`（18 号 1.4 节）。
  - **新增 `TouchTargetAuditTest`**：用现有截图测试的页面（首页、对话、设置、外观、任务、电脑会话），遍历所有可点的语义节点，宽高都 ≥ 44dp。
  - **`FontAuditTest`**：按 19.1 改表；加一条「`ui/` 源码里除了 `ui/theme/` 不许出现 `数字.sp`」（Markdown 数学公式那处 `1.sp` 可以列白名单）。
  - 新增读屏标题检查：设置页、外观页的分组小标题节点带 `Heading`。
  - 四套主题浅 / 深 / 200% 字号截图（CI 的 `device-mode-screens`）没有截断、重叠。

### 第 2 期 · 控件

- **做**：23 号 5.2 节控件表 + 5.4 节替换表的第 1–7、10–14、17、18 条。
  - 按钮四种；开关 iOS 绿；弹出按钮行（替掉三种下拉）；分段控件；打勾行（替掉单选）；复选按用途换；行内日期时间（替掉 `DatePickerDialog` 和小窗滚轮）；步进器；
  - 表单行内输入 `EtaFormField`；91 个输入框全部指定键盘类型和回车键；搜索框带「取消」；
  - 32 个空状态都给下一步按钮；能算进度的转圈改进度条；按压效果统一（去掉 `Sink`、ripple）；
  - 换图标库（19.4）；角标。
- **看**：23 号 5.1–5.2、5.4、19.3、19.4。
- **验收**：
  - **新增 `LegacyControlAuditTest`**（扫源码文本）：`app/src/main` 里不许再出现以下引用：
    - 旧封装 `EtaChoiceChip`、`EtaRadioButtonPreference`、`EtaCheckboxPreference`、`EtaWindowSpinnerPreference`；
    - 安卓控件 `DatePickerDialog`、`RadioButton(`；
    - 安卓图标：`import androidx.compose.material.icons`（Material 图标库）、`PressFeedbackType.Sink`。
  - 每个新控件一张浅 / 深截图（放 `ui-component-previews`）。
  - `material-icons-extended` 依赖删掉后能编译。

### 第 3 期 · 导航外壳

- **做**：
  - 统一玻璃底栏（`GlassNavigationBar`），右端搜索圆钮（`trailingAction`）直接打开全局搜索并聚焦；
  - 下滚收成小胶囊（自己加）；
  - 首页顶行去掉搜索；
  - 大标题顶栏：34 → 收起 17，按钮进同一个玻璃胶囊，「‹」返回圆钮，超过两个收进「…」；
  - 滚动边缘效果（顶、底各一条模糊 + 渐隐）；
  - iOS 式推入返回（19.5），首页 ↔ 对话也走这个；
  - 宽屏 ≥ 840dp 侧边栏；
  - 折叠屏：加 `androidx.window` 依赖，读 `FoldingFeature`，半折时上看下输，按钮不放在折痕上；
  - 列表左滑（对话列表、模型预设、记忆、世界书、共享文件夹）。
  - 删掉四套主题各自的底栏样式（19 号第 2 节「导航样式」「对话页顶栏」两行作废）。
- **看**：23 号 6、9（折叠屏一行）、13、19.3、19.5。
- **验收**：
  - `MainHubScreensTest`、`ThemeBrowseFlowsTest` 按新设计改；四套主题首页、对话页截图底栏和顶栏一样，只有颜色不同；
  - 读屏能用自定义操作切底栏（已有，别弄丢）。

### 第 4 期 · 弹层

- **做**：
  - 约 100 处弹窗按 23 号 5.3 节归成四类：警告框 / 操作菜单 / 底部面板 / 整页。底部面板用 `GlassBottomSheet`，自己补半屏 / 全屏两档和半屏时四角圆（19.3）。超过 4 个输入框的改整页。
  - `EtaSheet` 的调用逐个归类，不要整体换皮。
  - 提示条 103 处：能原地反馈的改原地（按钮变「✓ 已复制」等），其余改顶部玻璃小胶囊（19.3、19.5）；界面里剩下的系统 `Toast` 也换掉（后台服务里看不到界面时的保留）。
  - 删除对话改「最近删除」：不弹框，顶部小胶囊带「撤销」；「全部对话」里加「最近删除」入口，保留 30 天，到期自动清。这是唯一要动数据的地方：用软删除标记，不改已有表结构的含义，写迁移测试。
  - 长按菜单加预览（被按的东西浮起）。
  - 警告框文案按 23 号第 11 节第 3 条改。
- **看**：23 号 5.3、5.4 第 8、9、20 条、11。
- **验收**：
  - `CouiOverlaysDeviceModeTest` 改成覆盖四类各一个；
  - 在 23 号第 20 节附一张清单：每个弹窗原来在哪、归到哪类；
  - 「最近删除」恢复后消息、附件都在（加测试）。

### 第 5 期 · 对话页

- **做**：23 号第 7 节整张表：
  - 顶栏（标题 + 模型名一行 +「…」）；
  - 输入区（「+」圆钮、玻璃胶囊、主色圆形发送 / 语音）；上下文圆环挪到顶栏模型名旁；
  - 工作过程摘要行；来源、子代理改底部面板；统计小字换颜色；
  - 查找（19.6）；多选编辑模式；长按预览；「选择文字」改全屏面板（19.6）；
  - 实体键盘快捷键（23 号第 9 节最后一行）；
  - 电脑会话页（`DesktopChatScreen`）跟着一起改。
- **看**：23 号 7、9、19.6。
- **验收**：对话页四套主题浅 / 深 / 200% 截图；键盘快捷键测试（回车发送、Shift + 回车换行）。

### 第 6 期 · 各页与设置

- **做**：
  - 23 号第 8 节逐页（约 70 个页面文件）；
  - 设置目录重排（12.1）；外观页精简到约 8 项（12.2，删掉的设置项连同三语字符串一起删，旧存储字段保留读取不生效）；
  - 设置搜索合进设置页顶上的搜索框；
  - 「我」页按 8.1 改；
  - 「对话标题生成」等任务相关选项挪到用的地方。
- **看**：23 号 8、12。
- **验收**：
  - `AppearanceColorsScreensTest` 按新外观页改；
  - 设置搜索仍能搜到每一项（含挪走的）；
  - 第 8 节每页一张截图拼成长图放 artifact。

### 第 7 期 · 系统层面与文案

- **做**：
  - 通知文案精简（23 号第 9 节，锁屏不显示敏感内容）；
  - 小组件加小、中两种尺寸；
  - 光晕收成「运行流光：开 / 关」，**删掉摄像头开孔光圈和顶栏发光标记**（`CameraRingSettingsScreen` 整页删，相关存储字段保留读取不生效）；
  - 两条情境小提示（第一次进电脑会话、第一次开定时任务）；
  - 术语表（11）三语替换；
  - 英文按钮、菜单、标题统一 Title Case；
  - 全 App「确定」类按钮改成具体动词。
- **看**：23 号 9、11。
- **验收**：
  - `check_translations.py` 通过；
  - 通知截图（运行中、需要处理、完成）；
  - 小组件两种尺寸截图。

## 4. 每期结束前的自检

```bash
bash etax/check_hooks.sh
bash etax/embed_engine.sh
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest      # 全量
./gradlew :app:lintDebug
python3 etax/tools/check_translations.py
```

然后推送，等 CI 绿、APK artifact 出来，再写更新说明、填进度表。

## 5. 方案没写到的情况怎么定

按顺序套：

1. 23 号第 19 节有值的用第 19 节；
2. 23 号其他节写了的照做；
3. 都没写：iOS 26 系统自带的 App（设置、信息、提醒事项、文件）里同类界面怎么做就怎么做；
4. 和 Android 系统行为冲突的（返回手势、权限、分享、通知、输入法），保留 Android 的。

定了以后在 23 号第 20 节「和方案不一样的地方」那列写一句，接着做，**不要停下来等回复**。

## 6. 全部做完后交什么

1. 23 号第 20 节进度表填满 7 行。
2. 在本文末尾「交付记录」写：
   - 每期的 versionCode、最后一个提交、APK 的 CI run 链接；
   - 没做完的项和原因；
   - 和方案不一样的地方（汇总）；
   - 已知问题、需要用户在真机上看的地方。
3. 给用户一段话：最新 APK 在哪个 run 下载、这一轮改了什么（5 行以内）。

## 7. 第二轮修补（2026-12-09 Claude 核查第 1–7 期后；Codex 暂停，由 Claude 完成）

核查范围：`5b2d148..a7a6bdf` 共 17 个提交、293 个文件；对照 23 号第 19 节逐项查令牌、守护测试、越界改动、三语、密钥和 TLS，并看了第 7 期 CI 的 347 张截图。

**已经对上的（不用动）**：字号表、配色（含 `groupedCanvas`、`switchOn`、经典主色 #AD4F2C、危险色 #C62F2F、纯黑三层）逐值一致；8 套配色 × 深浅 × 5 种底色的对比度测试；旧控件禁用清单在主代码里全部为 0，`material-icons-extended` 已删；`heading()` 从 6 处到 21 处；写死的字号从 78 处降到 16 处；最近删除走软删除 + 34→35 迁移 + 迁移测试；agent/ 下只动了通知文案和流光收拢，引擎、dsh-bridge、数据格式未动；没有配对码、令牌、TLS 改动；三份语言的键数和改版前一样对齐。

下面按顺序做，**一个版本**（versionCode 取当天下一个序号），做完补第 20 节一行、交付记录和三处更新说明。

### 7.1 先把第 7 期收尾

1. **CI 红**：run 48221777689 的 `HubVoiceEntryTest.enabledMicRequestsPermissionOnlyAfterTheHomeButtonIsTapped` 失败（`HubVoiceEntryTest.kt:64`，点到了语音按钮，但 10 秒内没有发起录音权限请求；耗时 10.159 秒，正好撞到截止时间）。第 7 期没有改这条路径（点按 → `createConversation()` → `hubDictationPending` → 进对话页再请求权限），属于按墙钟计时的等待在 CI 负载下不够。按第 2 节规矩：不跳过，改成确定性等待——按帧推进到对话页出现、听写待办被消费为止，再断言权限请求；不要再用墙钟 10 秒当唯一条件。
2. 第 20 节补第 7 期一行；本文「交付记录」填写；`etax/README.md`、`README.md`、`README_EN.md` 补 2026120907（或本轮版本）的更新说明——现在三处都停在 2026120906。

### 7.2 和方案不一致、要改回的

3. **底部面板的头部**（`ui/components/EtaSheet.kt`，58 处调用）。23 号第 5.3 节写的是「左上『取消』右上『完成』」，现在是：标题画在内容区、头部只有一个可见的「展开 / 半屏」按钮（`EtaSymbols.UnfoldMore`）、底部一个整宽「关闭」按钮。改成：
   - 标题放进头部那一行，和拖动条同区，居中 17 半粗；
   - 编辑类（有保存动作）：左上「取消」右上「完成」，「完成」用主色字，表单无效时置灰；
   - 选择类（点一行就选中并关闭）：只在右上放圆形 ✕ 关闭；
   - 删掉底部「关闭」大按钮和可见的展开按钮；半屏 / 全屏靠拖动条切换，另给读屏加自定义操作「展开」「收起」（`customActions`），保证不靠手势也能切；
   - `closeText` 参数随之删除或改义，调用方逐个改；`EtaDialogButtons` 那套「内容里登记按钮」的机制改为登记到头部。
   - 验收：`overlay-sheet-*` 三张截图头部是「标题 + 取消 / 完成」或「标题 + ✕」，底部没有按钮；读屏能执行「展开」。
4. **设置分组里图标混排**（`ui/SettingsScreen.kt` 约 491 行起「常用」等组）。同一组里有的行带图标块、有的没有，文字左边缘一会儿 16 一会儿 58，分隔线缩进也乱。规则：**同一组要么全有图标，要么全没有**。给 `appearance_turn_stats`、`appearance_fold_process` 等缺图标的行补图标（Material Symbols Rounded，经 `etax/tools/generate_symbols.py` 生成），或整组去掉图标。加一条测试：遍历设置首页每个分组，图标有无必须一致。
5. **漏网的自绘黑底胶囊**（第 16 节第 9 条定的是主色铺底，黑底已作废）：
   - `ui/app/hub/OnboardingScreen.kt:129` 步骤按钮 → `EtaButton`，未完成用 `Primary` + `Small`，已完成用 `Tonal`；
   - `ui/app/hub/HubBarEditor.kt:119` `Chip` → 分段控件或打勾行（这就是被禁的 `EtaChoiceChip` 换了个名字）；
   - `ui/screens/usage/UsageScreen.kt:223` 上限选择 → 打勾行列表；
   - 三处现在高度约 32dp，改完要 ≥ 44dp。`LegacyControlAuditTest` 加一条：禁止用不透明的 `textPrimary` 做 `.background(...)` 填充（带 alpha 的按压底色除外）；`TouchTargetAuditTest` 增加引导页、用量页、底栏编辑三处。
6. **200% 字号下的底栏**：`hub-chat-font200` 截图里底栏文字放得很大，角标「1」压住「Computer」，右端搜索圆钮被挤小。iOS 的做法是底栏文字不随字号放大，长按显示放大标签（大内容查看器）。改为：底栏标签字号封顶 1.0 倍，长按某个标签时在上方显示放大的图标 + 文字；角标不压字；搜索圆钮保持 44dp。验收看 `hub-chat-font200`、`hub-me-font200`。
   - **实际做法（二轮）**：长按底栏已经用来打开「底栏编辑」，放大查看器和它冲突，所以只做字号封顶，上限定为 1.3 倍（1.0 倍对大字号用户太小）；`MainHubScreensTest.barLabelsStopGrowingAtLargeFonts` 检查标签放大不超过 1.3 倍、搜索钮不小于 44dp。
7. **文案与注释过期**：
   - `appearance_glow_palette_summary` 三份语言还写着「摄像头光圈、顶部光条」，第 7 期已经删了，改成只说屏幕边光和运行中圆环；
   - `ui/components/EtaToast.kt` 第 66 行左右的注释还写「显示在底部」，实际在顶部；
   - `DeviceModeScreensTest.toastFollowsPage` 把提示条摆在 `BottomCenter`，和实际位置不符，改成顶部，截图才有参考价值。

### 7.3 次要（有余力再做）

8. **英文大小写统一**：第 7 期把一部分英文改成了首字母大写，结果混用，例如 "Model providers" / "Model Presets"、"New chat" / "Default Model"、"Start using" / "Try It"。按 Apple 的写法：页面标题、按钮、菜单项、分组标题用 Title Case；说明、副标题、提示句用 sentence case。只改 `values/`，中文不动；改完同步测试里写死的英文。顺手把 "Computer Today" 这类不通的统计标签改成通顺的说法。
9. **200% 字号的色板名**被截成 "Car…"、"Wa…"：大字号时每行少放几个，让名字完整显示。

### 7.4 用户在真机上看的

- 玻璃顶栏下滚动时标题是否清楚（`desktop-chat-light` 截图里标题和后面的正文叠在一起，Robolectric 不画模糊，判断不了）；
- 长按菜单的阴影和边界；
- 对话列表下滑时底栏收成小胶囊、上滑恢复。

## 交付记录

Codex 完成第 1–7 期（`5b2d148..a7a6bdf`，每期 versionCode 和 CI 见 23 号第 20 节）；第二轮由 Claude 接手（2026-12-09，Codex 暂停）。

| 轮次 | versionCode | 最后提交 | APK |
| --- | --- | --- | --- |
| 第 1–6 期 | 2026120901–06 | 见 23 号第 20 节 | 各期 CI run |
| 第 7 期 | 2026120907 | `a7a6bdf` | [run 48221777689](https://github.com/Lmin2419/eta-background/actions/runs/48221777689)（第 2 次运行出包） |
| 第二轮 | 2026120908 | 分支 `claude/deepseek-mobile-sync-j54ub0` | 见 `etax/README.md` 的 2026120908 条 |

**第二轮做了**：第 7 节 1–9 条。
- 第 3 条：`EtaSheet` 头部一行由自己排版（两侧按钮对称留位，标题最多两行），确认类按钮主色粗体、危险操作红色；没有按钮时右上灰底 ✕；锁定不可关闭时不画 ✕。输入框面板 `EtaCouiInputDialog` 同样用头部「取消 / 完成」。
- 第 5 条：底栏编辑改成两行弹出菜单（第 2 格 / 第 3 格），用量上限改成打勾行，引导页改用 `EtaButton`。`LegacyControlAuditTest.noOpaqueTextColorFills` 防回退；`TouchTargetAuditTest` 加了引导页。
- 第 8 条：Codex 把一批说明、进度文字也改成了首字母大写（如 "Run Tasks on a Schedule"、"Thinking (Round 2)…"），已改回句子写法；修正 "Won'T" 这类大小写错误和连字符词（"To-Do"、"Auto-Send"）；设置首页的行标题和分组标题统一为 Title Case。其他页面的英文没有逐条过。

**和方案不一样的地方（汇总）**：
- 底栏不做长按放大查看器，改为字号封顶 1.3 倍（见第 7 节第 6 条）。
- 流光亮度固定「柔和」，设置只留开 / 关（23 号第 16 节第 11 条的落地方式）。
- 应用内提示仍用 `EtaToastCenter`，位置改为顶部小胶囊；原地反馈（按钮变「✓ 已复制」）只在消息复制等部分地方做了，诊断、快手层报告等的复制和报错类提示仍用胶囊。

**没做完的**：设置首页以外页面的英文大小写没有逐条核对；原地反馈只覆盖了部分复制操作。

**需要用户在真机上看**：玻璃顶栏下滚动时标题是否清楚；长按菜单的阴影和边界；对话列表下滑时底栏收起；底部面板头部的「取消 / 完成」和 ✕ 在玻璃底上的对比度。
